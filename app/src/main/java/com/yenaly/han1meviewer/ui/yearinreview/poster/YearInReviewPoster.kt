package com.yenaly.han1meviewer.ui.yearinreview.poster

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.ui.yearinreview.model.YearInReviewReport
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

/**
 * 海报的设计尺寸（dp）与导出密度：360×640 dp × 3 = 1080×1920 px。
 * 预览按可用宽度自适应缩放同一份内容，保证所见即所得。
 */
object YearInReviewPosterSpec {
    const val WIDTH_DP = 360
    const val HEIGHT_DP = 640
    const val EXPORT_DENSITY = 3f
}

// 海报使用固定的深夜配色，不跟随应用主题，保证导出效果稳定
private val PosterBgTop = Color(0xFF17153A)
private val PosterBgMid = Color(0xFF3B1F55)
private val PosterBgBottom = Color(0xFF6B2147)
private val PosterText = Color(0xFFF8FAFC)
private val PosterTextDim = Color(0xFFC4B5FD)
private val PosterAccent = Color(0xFFF472B6)
private val PosterGold = Color(0xFFFBBF24)

/** 一张海报上的一个统计格。 */
data class PosterStat(
    val label: String,
    val value: String,
    val unit: String,
)

@Composable
fun posterStats(report: YearInReviewReport): List<PosterStat> = listOf(
    PosterStat(
        label = stringResource(R.string.yr_poster_label_watch),
        value = report.watch.count.toString(),
        unit = stringResource(R.string.yr_poster_unit_videos),
    ),
    PosterStat(
        label = stringResource(R.string.yr_poster_label_watched),
        value = "${report.watch.watchedRate}%",
        unit = "",
    ),
    PosterStat(
        label = stringResource(R.string.yr_poster_label_checkin),
        value = report.checkIn.total.toString(),
        unit = stringResource(R.string.yr_poster_unit_times),
    ),
    PosterStat(
        label = stringResource(R.string.yr_poster_label_days),
        value = report.daysTogether.toString(),
        unit = stringResource(R.string.yr_poster_unit_days),
    ),
)

/**
 * 海报正文。按 [YearInReviewPosterSpec] 的设计尺寸布局，由外层决定渲染密度。
 *
 * @param covers 预加载好的封面位图（最多 6 张）；为空时显示占位块
 * @param userName 已登录时的用户名，出现在海报标题里；未登录为 null
 */
@Composable
fun YearInReviewPosterContent(
    report: YearInReviewReport,
    covers: List<ImageBitmap>,
    modifier: Modifier = Modifier,
    userName: String? = null,
) {
    val persona = report.personality.personality
    val stats = posterStats(report)
    val appName = stringResource(R.string.app_launcher_name)
    val title = if (userName.isNullOrBlank()) {
        stringResource(R.string.yr_poster_title, report.year)
    } else {
        stringResource(R.string.yr_poster_title_named, userName, report.year)
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to PosterBgTop,
                    0.55f to PosterBgMid,
                    1f to PosterBgBottom,
                )
            ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                color = Color.White.copy(alpha = 0.06f),
                radius = size.width * 0.55f,
                center = Offset(size.width * 1.05f, size.height * 0.10f),
            )
            drawCircle(
                color = PosterAccent.copy(alpha = 0.16f),
                radius = size.width * 0.30f,
                center = Offset(size.width * 0.08f, size.height * 0.60f),
            )
            drawCircle(
                color = PosterGold.copy(alpha = 0.12f),
                radius = size.width * 0.17f,
                center = Offset(size.width * 0.92f, size.height * 0.78f),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
        ) {
            Text(
                text = appName,
                style = TextStyle(
                    fontSize = 12.sp,
                    letterSpacing = 3.sp,
                    color = PosterTextDim,
                ),
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = title,
                fontSize = 30.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.Black,
                color = PosterText,
            )
            Spacer(modifier = Modifier.height(20.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = persona.emoji, fontSize = 40.sp)
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    // 标题字串自带 emoji，海报上已有大号 emoji，去掉避免重复
                    Text(
                        text = stringResource(persona.titleRes).removeTrailingEmoji(persona.emoji),
                        fontSize = 20.sp,
                        lineHeight = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = PosterText,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.yr_persona_kicker),
                        fontSize = 12.sp,
                        color = PosterTextDim,
                    )
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
            stats.chunked(2).forEach { rowStats ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    rowStats.forEach { stat ->
                        PosterStatCell(stat = stat, modifier = Modifier.weight(1f))
                    }
                    repeat(2 - rowStats.size) { Spacer(modifier = Modifier.weight(1f)) }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
            Spacer(modifier = Modifier.height(6.dp))
            val tiles = covers.take(6)
            val shown = tiles.ifEmpty { List(3) { null } }
            shown.chunked(3).forEach { rowCovers ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    rowCovers.forEach { cover ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.White.copy(alpha = 0.08f)),
                        ) {
                            if (cover != null) {
                                Image(
                                    bitmap = cover,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                )
                            }
                        }
                    }
                    repeat(3 - rowCovers.size) { Spacer(modifier = Modifier.weight(1f)) }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
            Spacer(modifier = Modifier.weight(1f))
            HorizontalDivider(color = Color.White.copy(alpha = 0.18f), thickness = 1.dp)
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.yr_poster_footer, appName),
                fontSize = 12.sp,
                color = PosterTextDim,
            )
        }
    }
}

@Composable
private fun PosterStatCell(stat: PosterStat, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(text = stat.label, fontSize = 12.sp, color = PosterTextDim)
        Spacer(modifier = Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = stat.value,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.Black,
                color = PosterText,
            )
            if (stat.unit.isNotEmpty()) {
                Spacer(modifier = Modifier.width(4.dp))
                Text(text = stat.unit, fontSize = 13.sp, color = PosterTextDim, modifier = Modifier.padding(bottom = 4.dp))
            }
        }
    }
}

// ---------------------------------------------------------------- 导出层

/** 海报导出状态：持有正在底层渲染的 [GraphicsLayer]，并等待它完成首帧绘制。 */
@Stable
class PosterExportState {
    internal var layer: GraphicsLayer? = null
    var isAttached by mutableStateOf(false)
        internal set

    /** 等待图层有尺寸后截取为软件位图；超时返回 null。 */
    suspend fun capture(): Bitmap? {
        val graphicsLayer = layer ?: return null
        val ready = withTimeoutOrNull(2_000L.milliseconds) {
            while (graphicsLayer.size.width <= 0 || graphicsLayer.size.height <= 0) {
                withFrameNanos { }
            }
            true
        } ?: return null
        if (!ready) return null
        return runCatching {
            // toImageBitmap 得到的是硬件位图，保存 / 分享前转成软件位图
            graphicsLayer.toImageBitmap().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        }.getOrNull()
    }
}

/**
 * 在界面底层渲染一份全尺寸海报（被上层不透明背景盖住，用户看不到），
 * 内容每帧记录进 [state] 的图层，供 [PosterExportState.capture] 导出。
 *
 * 尺寸换算：先按**外层**密度把 1080×1920 px 换算成 requiredSize，保证图层像素尺寸与设备无关；
 * 再把内容放在密度 [YearInReviewPosterSpec.EXPORT_DENSITY] 下布局，使 360×640 dp 正好铺满。
 */
@Composable
fun PosterExportLayer(
    state: PosterExportState,
    report: YearInReviewReport,
    covers: List<ImageBitmap>,
    modifier: Modifier = Modifier,
    userName: String? = null,
) {
    val layer = rememberGraphicsLayer()
    DisposableEffect(layer) {
        state.layer = layer
        state.isAttached = true
        onDispose {
            state.isAttached = false
            state.layer = null
        }
    }
    val [widthDp, heightDp] = posterSizeDp(YearInReviewPosterSpec.EXPORT_DENSITY)
    Box(
        // 被背景完全盖住、仅供导出：从语义树里移除，避免读屏软件读到一份「看不见的海报」
        modifier = modifier
            .requiredSize(widthDp, heightDp)
            .clearAndSetSemantics { }
            .drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            },
    ) {
        CompositionLocalProvider(
            LocalDensity provides Density(YearInReviewPosterSpec.EXPORT_DENSITY, fontScale = 1f),
        ) {
            YearInReviewPosterContent(report = report, covers = covers, userName = userName)
        }
    }
}

/**
 * 预览：同一份海报内容，按可用宽度自适应缩放（铺满父布局宽度，保持 9:16），
 * 内部密度 = 可用像素宽度 / 设计宽度，因此文字与间距等比缩小。
 */
@Composable
fun YearInReviewPosterPreview(
    report: YearInReviewReport,
    covers: List<ImageBitmap>,
    modifier: Modifier = Modifier,
    userName: String? = null,
) {
    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val widthPx = constraints.maxWidth.toFloat()
        if (widthPx > 0f && constraints.hasBoundedWidth) {
            val density = widthPx / YearInReviewPosterSpec.WIDTH_DP
            val heightPx = YearInReviewPosterSpec.HEIGHT_DP * density
            val outer = LocalDensity.current
            Box(
                modifier = Modifier
                    .width(with(outer) { widthPx.toDp() })
                    .height(with(outer) { heightPx.toDp() }),
            ) {
                CompositionLocalProvider(
                    LocalDensity provides Density(density, fontScale = 1f),
                ) {
                    YearInReviewPosterContent(report = report, covers = covers, userName = userName)
                }
            }
        }
    }
}

/** 把「设计 dp × 目标密度」的像素尺寸换算回当前（外层）密度下的 dp。 */
@Composable
private fun posterSizeDp(targetDensity: Float): Pair<Dp, Dp> {
    val outer = LocalDensity.current
    return with(outer) {
        (YearInReviewPosterSpec.WIDTH_DP * targetDensity).toDp() to
            (YearInReviewPosterSpec.HEIGHT_DP * targetDensity).toDp()
    }
}

private fun String.removeTrailingEmoji(emoji: String): String =
    if (endsWith(emoji)) removeSuffix(emoji).trimEnd() else this
