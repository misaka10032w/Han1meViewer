package com.yenaly.han1meviewer.ui.theme

import android.app.Activity
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import com.yenaly.han1meviewer.AppearancePreferences
import com.yenaly.han1meviewer.base.AppDisplayDensity
import com.yenaly.han1meviewer.base.AppFontScale
import com.yenaly.han1meviewer.base.displayRealWidthPx
import com.yenaly.han1meviewer.util.findActivityOrNull

@Composable
fun HanimeTheme(
    darkTheme: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val appearance by AppearancePreferences.state.collectAsState()
    val configuration = LocalConfiguration.current
    val isDark = darkTheme ?: when (appearance.darkMode) {
        "always_on" -> true
        "always_off" -> false
        // 取系统模式，而不是 Activity 当前被 AppCompat 覆盖过的 uiMode：
        // 从 always_on/off 切到 follow_system 时能立即拿到系统真实状态，
        // 不用等下一次 applyDarkModeFromPreferences 更新配置。
        else -> (Resources.getSystem().configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }
    val presetColorScheme = when (val preset = ThemeColorPreset.fromKey(appearance.themeColor)) {
        ThemeColorPreset.SYSTEM -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                dynamicColorScheme(isDark)
            } else {
                ThemeColorPreset.DEFAULT.colorScheme(isDark)
            }
        }

        else -> preset.colorScheme(isDark)
    }
    val colorScheme =
        if (isDark && appearance.pureBlack) presetColorScheme.toPureBlackColorScheme()
        else presetColorScheme

    // 取系统原始值，而不是 Activity 的 Configuration：AppLocale.wrap 会把旧的
    // 字体/密度覆盖写进 Activity，切换设置后不重建时那份值已经过期。
    val systemMetrics = Resources.getSystem().displayMetrics
    val fontScale = remember(configuration, appearance.fontScale) {
        AppFontScale.resolve(
            Resources.getSystem().configuration.fontScale,
            appearance.fontScale
        )
    }
    val compatEnabled = appearance.ignoreSystemDisplaySize && !LocalInspectionMode.current

    SyncSystemBars(isDark)

    // 密度同时兼容「显示大小」：以系统 density 为输入，而不是当前窗口已经
    // 被 AppLocale.wrap 调整过的 density，这样开/关设置时不会叠加。
    // 折叠 / 分屏等不重建 Activity 的窗口尺寸变化也在这里刷新。
    BoxWithConstraints {
        val resolvedDensity = if (compatEnabled) {
            val displayWidthPx = remember(LocalConfiguration.current) {
                displayRealWidthPx()
            }
            AppDisplayDensity.resolve(
                currentDensity = systemMetrics.density,
                windowWidthPx = constraints.maxWidth,
                displayWidthPx = displayWidthPx,
                enabled = true,
            )
        } else {
            systemMetrics.density
        }
        val appDensity = remember(resolvedDensity, fontScale) {
            Density(resolvedDensity, fontScale)
        }
        AppMaterialTheme(colorScheme = colorScheme, density = appDensity, content = content)
    }
}

/**
 * 用覆盖后的 [density] 提供 `LocalDensity`；对已覆盖的输入再算一次结果不变，嵌套调用安全。
 */
@Composable
private fun AppMaterialTheme(
    colorScheme: ColorScheme,
    density: Density,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalDensity provides density) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography(),
            shapes = Shapes(),
            content = content,
        )
    }
}

/**
 * 主题切换不再重建 Activity，`enableEdgeToEdge` 初始化时算好的系统栏图标颜色
 * 不会自动更新，这里按当前明暗同步一次。
 */
@Composable
private fun SyncSystemBars(darkTheme: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val activity = view.context.findActivityOrNull<Activity>() ?: return
    SideEffect {
        WindowCompat.getInsetsController(activity.window, view).apply {
            isAppearanceLightStatusBars = !darkTheme
            isAppearanceLightNavigationBars = !darkTheme
        }
    }
}

/**
 * 纯黑（OLED）模式：保留主题色的同时，将背景与表面色替换为纯黑，
 * 以在 OLED 屏幕上实现熄屏省电效果。
 */
private fun ColorScheme.toPureBlackColorScheme(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceBright = Color(0xFF232323),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0A0A0A),
    surfaceContainer = Color(0xFF111111),
    surfaceContainerHigh = Color(0xFF1B1B1B),
    surfaceContainerHighest = Color(0xFF242424),
)
