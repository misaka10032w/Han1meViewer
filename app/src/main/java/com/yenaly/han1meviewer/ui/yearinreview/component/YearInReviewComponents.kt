package com.yenaly.han1meviewer.ui.yearinreview.component

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yenaly.han1meviewer.ui.yearinreview.model.TagCount
import com.yenaly.han1meviewer.util.text.TagLocalizer
import kotlin.math.roundToInt

// ---------------------------------------------------------------- 入场动画

/** 系统动画时长缩放为 0（关闭动画）时跳过入场动效。 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
}

/**
 * 一页的入场进度。页面成为当前页时从 0 走到 1（线性），各元素通过 [at] 取错开后的进度；
 * 只有真正读取进度的子组件会在动画期间重组。
 */
@Stable
class RevealState internal constructor(
    private val anim: Animatable<Float, AnimationVector1D>,
    private val reduced: Boolean,
) {
    /** 第 [index] 个元素（按 [step] 依次错开、每个持续 [span]）的入场进度 0..1。 */
    fun at(index: Int = 0, step: Float = 0.09f, span: Float = 0.45f): Float {
        if (reduced) return 1f
        val p = anim.value
        return ((p - index * step) / span).coerceIn(0f, 1f)
    }

    /** 线性进度，供图表生长等需要连续驱动的场景。 */
    fun linear(delay: Float = 0f, span: Float = 1f): Float {
        if (reduced) return 1f
        return ((anim.value - delay) / span).coerceIn(0f, 1f)
    }
}

@Composable
fun rememberReveal(isCurrent: Boolean, durationMillis: Int = 1500): RevealState {
    val anim = remember { Animatable(0f) }
    val reduced = rememberReducedMotion()
    LaunchedEffect(isCurrent, reduced, durationMillis) {
        if (isCurrent) {
            if (reduced) anim.snapTo(1f) else anim.animateTo(1f, tween(durationMillis, easing = LinearEasing))
        } else {
            anim.snapTo(0f)
        }
    }
    return remember(anim, reduced) { RevealState(anim, reduced) }
}

/** 缓动后的入场进度（快进慢出）。 */
fun eased(fraction: Float): Float = FastOutSlowInEasing.transform(fraction.coerceIn(0f, 1f))

/** 按进度淡入、从下方滑入并轻微放大。 */
fun Modifier.reveal(
    fraction: Float,
    slide: Dp = 20.dp,
    scaleFrom: Float = 0.96f,
): Modifier = graphicsLayer {
    val f = eased(fraction)
    alpha = f
    translationY = (1f - f) * slide.toPx()
    val s = scaleFrom + (1f - scaleFrom) * f
    scaleX = s
    scaleY = s
}

/** 数字随进度滚动到目标值。 */
@Composable
fun CountUpText(
    target: Int,
    fraction: Float,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.displayMedium,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    val shown = remember(target, fraction) { (target * eased(fraction)).roundToInt() }
    Text(
        text = shown.toString(),
        modifier = modifier,
        style = style,
        color = color,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        maxLines = 1,
    )
}

/** 大号数字 + 单位。 */
@Composable
fun BigNumber(
    value: Int,
    unit: String,
    fraction: Float,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.reveal(fraction),
        verticalAlignment = Alignment.Bottom,
    ) {
        CountUpText(target = value, fraction = fraction, style = MaterialTheme.typography.displayLarge)
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = unit,
            modifier = Modifier.padding(bottom = 14.dp),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---------------------------------------------------------------- 页面骨架

/**
 * 年度总结单页的统一骨架：可选插画 + kicker + 大标题 + 副标题 + 正文 + 脚注，
 * 所有元素按固定次序错开入场。正文可滚动，避免小屏 / 特大字号下被裁掉。
 */
@Composable
fun YearInReviewPageLayout(
    reveal: RevealState,
    title: String,
    modifier: Modifier = Modifier,
    kicker: String? = null,
    subtitle: String? = null,
    footnote: String? = null,
    illustration: (@Composable () -> Unit)? = null,
    titleStyle: TextStyle = MaterialTheme.typography.headlineMedium,
    contentStartIndex: Int = 3,
    content: @Composable ColumnScope.(startIndex: Int) -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (illustration != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .reveal(reveal.at(0), slide = 28.dp),
                contentAlignment = Alignment.Center,
            ) {
                illustration()
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
        var index = 1
        if (kicker != null) {
            Kicker(text = kicker, modifier = Modifier.reveal(reveal.at(index++)))
            Spacer(modifier = Modifier.height(8.dp))
        }
        Text(
            text = title,
            modifier = Modifier
                .fillMaxWidth()
                .reveal(reveal.at(index++)),
            style = titleStyle,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (subtitle != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = subtitle,
                modifier = Modifier
                    .fillMaxWidth()
                    .reveal(reveal.at(index++)),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.height(24.dp))
        content(contentStartIndex)
        if (footnote != null) {
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = footnote,
                modifier = Modifier
                    .fillMaxWidth()
                    .reveal(reveal.at(contentStartIndex + 6)),
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
            )
        }
    }
}

/** 页面顶部的小标签，例如「观影篇 · 总览」。 */
@Composable
fun Kicker(text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

// ---------------------------------------------------------------- H-chan

/** 圆角裁切的插画卡：素材是带场景背景的整图，用卡片呈现而不是抠图叠加。 */
@Composable
fun IllustrationCard(
    resId: Int,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    contentScale: ContentScale = ContentScale.Crop,
) {
    Image(
        painter = painterResource(resId),
        contentDescription = null,
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, shape),
        contentScale = contentScale,
    )
}

/** H-chan 头像 + 对话气泡。 */
@Composable
fun HChanBubble(
    text: String,
    resId: Int,
    modifier: Modifier = Modifier,
    avatarSize: Dp = 64.dp,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(resId),
            contentDescription = null,
            modifier = Modifier
                .size(avatarSize)
                .clip(CircleShape),
            contentScale = ContentScale.Crop,
        )
        Spacer(modifier = Modifier.width(10.dp))
        Surface(
            shape = RoundedCornerShape(topStart = 6.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = text,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

// ---------------------------------------------------------------- 数据块

/** 「标签 + 数值」小方块。 */
@Composable
fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** 一组等分一行的统计方块。 */
@Composable
fun StatTileRow(
    items: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items.forEach { [label, value] ->
            StatTile(label = label, value = value, modifier = Modifier.weight(1f))
        }
    }
}

/** 带次数角标的标签胶囊。[localize] 为 true 时把站点原文（搜索键）映射为当前语言的显示名。 */
@Composable
fun CountChip(
    item: TagCount,
    modifier: Modifier = Modifier,
    countText: String? = null,
    localize: Boolean = false,
) {
    val label = if (localize) TagLocalizer.localizeTag(item.name) else item.name
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.width(6.dp))
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f),
            ) {
                Text(
                    text = countText ?: item.count.toString(),
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

/** 自动换行的标签胶囊组。 */
@Composable
fun CountChipFlow(
    items: List<TagCount>,
    modifier: Modifier = Modifier,
    countText: ((TagCount) -> String)? = null,
    localize: Boolean = false,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEach { item ->
            CountChip(item = item, countText = countText?.invoke(item), localize = localize)
        }
    }
}

/** 分组小标题，例如「最爱的标签」。 */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.fillMaxWidth(),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        textAlign = TextAlign.Center,
    )
}

/** 带装饰引号的文本卡片，用于贤者语录。 */
@Composable
fun QuoteCard(
    quote: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Text(
            text = "“$quote”",
            modifier = Modifier.padding(18.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            lineHeight = 24.sp,
        )
    }
}

/** 全页背景：主题表面色 + 中段一抹主题色光晕，延伸到系统栏之下。 */
@Composable
fun YearInReviewBackground(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to scheme.surface,
                    0.45f to blend(scheme.surface, scheme.primaryContainer, 0.4f),
                    1f to scheme.surface,
                )
            ),
    )
}

private fun blend(from: Color, to: Color, ratio: Float): Color = Color(
    red = from.red + (to.red - from.red) * ratio,
    green = from.green + (to.green - from.green) * ratio,
    blue = from.blue + (to.blue - from.blue) * ratio,
    alpha = 1f,
)
