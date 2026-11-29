package com.yenaly.han1meviewer

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import com.yenaly.han1meviewer.base.AppDisplayDensity
import com.yenaly.han1meviewer.base.AppFontScale
import com.yenaly.han1meviewer.ui.navigation.settings.SettingsPreferenceKeys
import com.yenaly.han1meviewer.ui.theme.ThemeColorPreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 影响全局外观的设置快照。
 *
 * 主题色、纯黑、字体缩放、显示大小都不属于系统 Configuration，单纯读取
 * [SharedPreferences] 不会触发 Compose 重组。这里集中监听这些 key，并以
 * [StateFlow] 的形式提供给 Compose 主题，避免为了刷新界面重建 Activity。
 */
data class AppearanceState(
    val darkMode: String,
    val themeColor: String,
    val pureBlack: Boolean,
    val language: String,
    val fontScale: AppFontScale,
    val ignoreSystemDisplaySize: Boolean,
) {
    companion object {
        val Default = AppearanceState(
            darkMode = "always_off",
            themeColor = ThemeColorPreset.DEFAULT.key,
            pureBlack = false,
            language = "system",
            fontScale = AppFontScale.DEFAULT,
            ignoreSystemDisplaySize = AppDisplayDensity.DEFAULT_ENABLED,
        )
    }
}

object AppearancePreferences {

    private val keys = setOf(
        SettingsPreferenceKeys.USE_DARK_MODE,
        SettingsPreferenceKeys.THEME_COLOR,
        SettingsPreferenceKeys.PURE_BLACK_DARK_MODE,
        SettingsPreferenceKeys.APP_LANGUAGE,
        SettingsPreferenceKeys.APP_FONT_SCALE,
        SettingsPreferenceKeys.IGNORE_SYSTEM_DISPLAY_SIZE,
    )

    private lateinit var prefs: SharedPreferences

    private val _state = MutableStateFlow(AppearanceState.Default)
    val state: StateFlow<AppearanceState> = _state.asStateFlow()

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key in keys) {
            _state.value = read(prefs)
        }
    }

    /**
     * 在主进程的 Application.onCreate 中调用一次。
     *
     * 监听器由本单例强引用，避免 SharedPreferences 只持有弱引用时被回收。
     */
    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
        _state.value = read(prefs)
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    private fun read(prefs: SharedPreferences): AppearanceState = AppearanceState(
        darkMode = prefs.getString(SettingsPreferenceKeys.USE_DARK_MODE, "always_off")
            ?: "always_off",
        themeColor = prefs.getString(
            SettingsPreferenceKeys.THEME_COLOR,
            ThemeColorPreset.DEFAULT.key
        ) ?: ThemeColorPreset.DEFAULT.key,
        pureBlack = prefs.getBoolean(SettingsPreferenceKeys.PURE_BLACK_DARK_MODE, false),
        language = prefs.getString(SettingsPreferenceKeys.APP_LANGUAGE, "system") ?: "system",
        fontScale = AppFontScale.fromKey(
            prefs.getString(SettingsPreferenceKeys.APP_FONT_SCALE, AppFontScale.DEFAULT.key)
        ),
        ignoreSystemDisplaySize = prefs.getBoolean(
            SettingsPreferenceKeys.IGNORE_SYSTEM_DISPLAY_SIZE,
            AppDisplayDensity.DEFAULT_ENABLED
        ),
    )
}
