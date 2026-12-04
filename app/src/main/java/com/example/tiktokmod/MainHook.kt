package com.example.tiktokmod

import android.app.Activity
import android.app.AlertDialog
import android.app.AndroidAppHelper
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.telephony.TelephonyManager
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

class MainHook : IXposedHookLoadPackage {

    companion object {
        private const val PREFS_NAME = "custom_tiktok_mod_prefs"
        private const val KEY_REGION = "region_code"
        private const val KEY_THEME = "theme_name"

        // Таблица регионов: Название -> (ISO код, MCC/MNC оператора, Имя оператора)
        private val REGIONS = linkedMapOf(
            "По умолчанию (не менять)" to Triple("", "", ""),
            "США (US)" to Triple("us", "310260", "T-Mobile"),
            "Германия (DE)" to Triple("de", "26201", "Telekom.de"),
            "Япония (JP)" to Triple("jp", "44010", "NTT DOCOMO"),
            "Великобритания (GB)" to Triple("gb", "23415", "Vodafone UK"),
            "Беларусь (BY)" to Triple("by", "25701", "A1 BY")
        )

        // Таблица тем: Название -> (Цвет фона, Цвет статус-бара)
        private val THEMES = linkedMapOf(
            "Стандартная" to Pair(null, null),
            "AMOLED Чёрная" to Pair("#000000", "#000000"),
            "Киберпанк (Тёмно-фиолетовая)" to Pair("#160B29", "#240F45"),
            "Тёмный океан" to Pair("#0A192F", "#112240"),
            "Изумрудная ночь" to Pair("#091E1A", "#0F2F28")
        )
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.zhiliaoapp.musically" &&
            lpparam.packageName != "com.ss.android.ugc.trill"
        ) {
            return
        }

        hookTelephonyManager()
        hookActivities()
    }

    // --- 1. ПОДМЕНА РЕГИОНА ---
    private fun hookTelephonyManager() {
        val tmClass = TelephonyManager::class.java

        val countryHook = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val region = getSelectedRegionData() ?: return
                if (region.first.isNotEmpty()) {
                    param.result = region.first
                }
            }
        }

        val operatorHook = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val region = getSelectedRegionData() ?: return
                if (region.second.isNotEmpty()) {
                    param.result = region.second
                }
            }
        }

        val operatorNameHook = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val region = getSelectedRegionData() ?: return
                if (region.third.isNotEmpty()) {
                    param.result = region.third
                }
            }
        }

        XposedHelpers.findAndHookMethod(tmClass, "getSimCountryIso", countryHook)
        XposedHelpers.findAndHookMethod(tmClass, "getNetworkCountryIso", countryHook)
        XposedHelpers.findAndHookMethod(tmClass, "getSimOperator", operatorHook)
        XposedHelpers.findAndHookMethod(tmClass, "getNetworkOperator", operatorHook)
        XposedHelpers.findAndHookMethod(tmClass, "getSimOperatorName", operatorNameHook)
        XposedHelpers.findAndHookMethod(tmClass, "getNetworkOperatorName", operatorNameHook)
    }

    // --- 2. КНОПКА «НАСТРОЙКИ МОДА» И ПРИМЕНЕНИЕ ТЕМЫ ---
    private fun hookActivities() {
        XposedHelpers.findAndHookMethod(
            Activity::class.java,
            "onCreate",
            Bundle::class.java,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val activity = param.thisObject as Activity
                    applyThemeToActivity(activity)

                    val className = activity.javaClass.name
                    if (className.contains("Setting", ignoreCase = true)) {
                        injectModSettingsButton(activity)
                    }
                }
            }
        )
    }

    private fun injectModSettingsButton(activity: Activity) {
        val rootView = activity.findViewById<FrameLayout>(android.R.id.content) ?: return
        if (rootView.findViewWithTag<View>("mod_settings_btn") != null) return

        val button = Button(activity).apply {
            tag = "mod_settings_btn"
            text = "⚙ Настройки мода"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#FE2C55"))
            setPadding(36, 20, 36, 20)
            setOnClickListener { showModSettingsDialog(activity) }
        }

        val params = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            setMargins(0, 0, 40, 100)
        }

        rootView.addView(button, params)
    }

    // --- 3. ОКНО «НАСТРОЙКИ МОДА» ---
    private fun showModSettingsDialog(activity: Activity) {
        val prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedRegion = prefs.getString(KEY_REGION, REGIONS.keys.first())
        val savedTheme = prefs.getString(KEY_THEME, THEMES.keys.first())

        val layout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 40, 50, 20)
        }

        val regionLabel = TextView(activity).apply {
            text = "Регион ленты:"
            textSize = 16f
        }
        val regionKeys = REGIONS.keys.toList()
        val regionSpinner = Spinner(activity).apply {
            adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, regionKeys)
            setSelection(regionKeys.indexOf(savedRegion).coerceAtLeast(0))
        }

        val themeLabel = TextView(activity).apply {
            text = "\nТема оформления:"
            textSize = 16f
        }
        val themeKeys = THEMES.keys.toList()
        val themeSpinner = Spinner(activity).apply {
            adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, themeKeys)
            setSelection(themeKeys.indexOf(savedTheme).coerceAtLeast(0))
        }

        layout.addView(regionLabel)
        layout.addView(regionSpinner)
        layout.addView(themeLabel)
        layout.addView(themeSpinner)

        AlertDialog.Builder(activity)
            .setTitle("Настройки мода")
            .setView(layout)
            .setPositiveButton("Сохранить") { _, _ ->
                val chosenRegion = regionSpinner.selectedItem as String
                val chosenTheme = themeSpinner.selectedItem as String

                prefs.edit()
                    .putString(KEY_REGION, chosenRegion)
                    .putString(KEY_THEME, chosenTheme)
                    .apply()

                applyThemeToActivity(activity)
                Toast.makeText(
                    activity,
                    "Сохранено! Перезапусти TikTok, чтобы сменился регион.",
                    Toast.LENGTH_LONG
                ).show()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun applyThemeToActivity(activity: Activity) {
        val prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val themeName = prefs.getString(KEY_THEME, "Стандартная") ?: "Стандартная"
        val colors = THEMES[themeName] ?: return

        colors.first?.let { bgHex ->
            activity.window.setBackgroundDrawable(ColorDrawable(Color.parseColor(bgHex)))
        }
        colors.second?.let { barHex ->
            val barColor = Color.parseColor(barHex)
            activity.window.statusBarColor = barColor
            activity.window.navigationBarColor = barColor
        }
    }

    private fun getSelectedRegionData(): Triple<String, String, String>? {
        val app = AndroidAppHelper.currentApplication() ?: return null
        val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val regionKey = prefs.getString(KEY_REGION, null) ?: return null
        return REGIONS[regionKey]
    }
}
