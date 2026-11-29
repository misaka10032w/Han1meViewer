package com.yenaly.han1meviewer.base

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.preference.PreferenceManager
import com.yenaly.han1meviewer.ui.navigation.settings.SettingsPreferenceKeys
import java.util.Locale

/**
 * 应用语言相关工具。
 */
object AppLocale {

    /**
     * 系统当前首选语言。
     */
    val preferredLanguage: Locale
        get() = LocaleList.getDefault()[0]

    /**
     * 设置项里的语言 key 转成 Locale；"system" 返回 null。
     */
    fun localeFor(language: String): Locale? = when (language) {
        "zh-rCN" -> Locale.SIMPLIFIED_CHINESE
        "zh" -> Locale.TRADITIONAL_CHINESE
        "en" -> Locale.ENGLISH
        "ja" -> Locale.JAPANESE
        else -> null
    }

    /**
     * 按设置包装 [context]：应用语言、字体缩放上限、「显示大小」兼容密度。
     *
     * 字体与密度都要写进 [Configuration]，否则 Dialog 等独立窗口会各自按自身 context 解析。
     */
    fun wrap(context: Context): Context {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val lang = prefs.getString(SettingsPreferenceKeys.APP_LANGUAGE, "system") ?: "system"

        val newLocale = localeFor(lang) ?: systemLocale()

        Locale.setDefault(newLocale)

        val config = Configuration(context.resources.configuration)
        config.setLocale(newLocale)

        // 系统字体缩放限幅
        val fontScalePref = AppFontScale.fromKey(
            prefs.getString(SettingsPreferenceKeys.APP_FONT_SCALE, AppFontScale.DEFAULT.key)
        )
        config.fontScale = AppFontScale.resolve(config.fontScale, fontScalePref)

        // 「显示大小」兼容：写进 Configuration 才能让独立窗口共用同一 density
        AppDisplayDensity.applyTo(
            config = config,
            metrics = context.resources.displayMetrics,
            displayWidthPx = displayRealWidthPx(),
            enabled = prefs.getBoolean(
                SettingsPreferenceKeys.IGNORE_SYSTEM_DISPLAY_SIZE,
                AppDisplayDensity.DEFAULT_ENABLED,
            ),
        )

        return context.createConfigurationContext(config)
    }

    /**
     * 运行时切换应用语言。
     *
     * MainActivity 声明了 `locale|layoutDirection` 后，AppCompat（API < 33）或框架
     * `LocaleManager`（API 33+）会原地更新 Activity 的 Resources，不再重建 Activity。
     * 设置回调在主线程执行。
     */
    fun applyAppLanguage(language: String) {
        AppCompatDelegate.setApplicationLocales(localesFor(language))
        Locale.setDefault(localeFor(language) ?: systemLocale())
    }

    /**
     * 把 SharedPreferences 里的语言同步给 AppCompat/框架。
     *
     * API < 33 时 [AppCompatDelegate.setApplicationLocales] 只保存静态状态，
     * 必须在 Activity 启动后调用一次，后续系统语言变化才不会把显式应用语言冲掉。
     */
    fun syncApplicationLocales(context: Context) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val language = prefs.getString(SettingsPreferenceKeys.APP_LANGUAGE, "system") ?: "system"
        val desired = localesFor(language)
        if (!AppCompatDelegate.getApplicationLocales().equals(desired)) {
            AppCompatDelegate.setApplicationLocales(desired)
        }
        Locale.setDefault(localeFor(language) ?: systemLocale())
    }

    /**
     * 配置变化后同步进程默认 Locale，供 [com.yenaly.han1meviewer.util.DisplayTextLocalizer]
     * 和日期/数字格式化使用；系统语言变化不重建 Activity 时尤其需要。
     */
    fun syncDefaultLocale(configuration: Configuration) {
        val requested = AppCompatDelegate.getApplicationLocales()
        val locale = when {
            !requested.isEmpty -> requested.get(0)
            !configuration.locales.isEmpty -> configuration.locales[0]
            else -> return
        } ?: return
        Locale.setDefault(locale)
    }

    private fun localesFor(language: String): LocaleListCompat {
        val locale = localeFor(language)
        return if (locale == null) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(locale.toLanguageTag())
        }
    }

    private fun systemLocale(): Locale {
        val locales = Resources.getSystem().configuration.locales
        return if (locales.isEmpty) Locale.getDefault() else locales[0]
    }
}
