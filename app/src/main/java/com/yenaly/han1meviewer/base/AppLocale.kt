package com.yenaly.han1meviewer.base

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.preference.PreferenceManager
import com.yenaly.han1meviewer.ui.navigation.settings.SettingsPreferenceKeys
import com.yenaly.han1meviewer.util.findActivityOrNull
import java.util.Locale
import kotlin.math.roundToInt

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
     * 保留窗口 Configuration，以系统字体和密度为基准套用当前的外观设置。
     * 供 LocalContext（主内容 stringResource）和 [applyRuntimeConfiguration]（独立窗口）共用。
     */
    fun wrapForRuntime(context: Context): Context {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val language = prefs.getString(SettingsPreferenceKeys.APP_LANGUAGE, "system") ?: "system"
        val fontScalePref = AppFontScale.fromKey(
            prefs.getString(SettingsPreferenceKeys.APP_FONT_SCALE, AppFontScale.DEFAULT.key)
        )
        val systemResources = Resources.getSystem()
        val systemConfig = systemResources.configuration
        // 保留当前窗口的方向、尺寸、screenLayout 和 AppCompat 夜间模式，
        // 不要用整台设备的 Configuration 覆盖分屏或小窗的配置。
        val config = Configuration(context.resources.configuration)
        restoreSystemDensity(config, systemResources.displayMetrics.densityDpi)
        config.setLocale(localeFor(language) ?: systemLocale())
        config.fontScale = AppFontScale.resolve(systemConfig.fontScale, fontScalePref)

        AppDisplayDensity.applyTo(
            config = config,
            metrics = systemResources.displayMetrics,
            displayWidthPx = displayRealWidthPx(),
            enabled = prefs.getBoolean(
                SettingsPreferenceKeys.IGNORE_SYSTEM_DISPLAY_SIZE,
                AppDisplayDensity.DEFAULT_ENABLED,
            ),
        )
        return context.createConfigurationContext(config)
    }

    /** 将已应用兼容密度的窗口 dp 尺寸还原到系统密度，避免重复缩放。 */
    private fun restoreSystemDensity(config: Configuration, systemDensityDpi: Int) {
        val currentDensityDpi = config.densityDpi
        if (systemDensityDpi <= 0 || currentDensityDpi == systemDensityDpi) return
        if (currentDensityDpi > 0) {
            val scale = currentDensityDpi.toFloat() / systemDensityDpi
            if (config.screenWidthDp != Configuration.SCREEN_WIDTH_DP_UNDEFINED) {
                config.screenWidthDp = (config.screenWidthDp * scale).roundToInt()
            }
            if (config.screenHeightDp != Configuration.SCREEN_HEIGHT_DP_UNDEFINED) {
                config.screenHeightDp = (config.screenHeightDp * scale).roundToInt()
            }
            if (config.smallestScreenWidthDp != Configuration.SMALLEST_SCREEN_WIDTH_DP_UNDEFINED) {
                config.smallestScreenWidthDp = (config.smallestScreenWidthDp * scale).roundToInt()
            }
        }
        config.densityDpi = systemDensityDpi
    }

    /**
     * 把 Activity 包一层，只替换 Resources/字符串解析，保留 Activity 的 Theme、
     * WindowManager、startActivity 等能力。findActivityOrNull 沿 ContextWrapper
     * 链仍能找到原 Activity。
     */
    fun configurationContext(base: Context, configurationContext: Context): Context =
        ConfigurationContextWrapper(base, configurationContext)

    /**
     * 把 [wrapForRuntime] 的结果写回 Activity 的 Resources。
     *
     * Dialog / Popup / BottomSheet / DropdownMenu 都用 `composeView.context` 建窗口，不走
     * LocalContext，只有写回 Activity Resources 才能覆盖到它们。
     *
     * 写入是临时的：系统每次配置变更都会把 Resources 重置回 attach 时的 override，
     * 所以 [BaseFragmentActivity.onConfigurationChanged] 里也要再调一次。非 Activity 直接跳过。
     */
    @Suppress("DEPRECATION")
    fun applyRuntimeConfiguration(context: Context) {
        val activity = context.findActivityOrNull<Activity>() ?: return
        val runtime = wrapForRuntime(activity)
        activity.resources.updateConfiguration(
            runtime.resources.configuration,
            runtime.resources.displayMetrics,
        )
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
        if (AppCompatDelegate.getApplicationLocales() != desired) {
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

    private class ConfigurationContextWrapper(
        base: Context,
        private val localized: Context,
    ) : ContextWrapper(base) {

        override fun getResources(): Resources = localized.resources

        override fun getAssets(): AssetManager = localized.assets
    }
}
