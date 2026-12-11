package com.yenaly.han1meviewer.ui.yearinreview.screen

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.ui.component.content.LoadingContent
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.component.feedback.UiEffectHost
import com.yenaly.han1meviewer.ui.yearinreview.component.IllustrationCard
import com.yenaly.han1meviewer.ui.yearinreview.component.LocalCoverLoadFailed
import com.yenaly.han1meviewer.ui.yearinreview.component.RevealState
import com.yenaly.han1meviewer.ui.yearinreview.component.YearInReviewBackground
import com.yenaly.han1meviewer.ui.yearinreview.component.reveal
import com.yenaly.han1meviewer.ui.yearinreview.component.rememberReveal
import com.yenaly.han1meviewer.ui.yearinreview.model.YearInReviewPage
import com.yenaly.han1meviewer.ui.yearinreview.model.YearInReviewReport
import com.yenaly.han1meviewer.ui.yearinreview.model.YearInReviewUiState
import com.yenaly.han1meviewer.ui.yearinreview.poster.PosterExportLayer
import com.yenaly.han1meviewer.ui.yearinreview.poster.PosterExportState
import com.yenaly.han1meviewer.ui.yearinreview.poster.YearInReviewPosterPreview
import com.yenaly.han1meviewer.ui.yearinreview.poster.YearInReviewPosterSaver
import com.yenaly.han1meviewer.ui.yearinreview.poster.rememberPosterCovers
import com.yenaly.han1meviewer.ui.yearinreview.viewmodel.YearInReviewViewModel
import kotlinx.coroutines.launch

/**
 * 年度总结页面：竖向翻页的沉浸式报告。
 *
 * 结构：最底层是一份被不透明背景盖住的全尺寸海报导出层，其上是背景、Pager 与顶部 chrome。
 */
@Composable
fun YearInReviewScreen(
    onBack: () -> Unit,
    onNavigateToVideo: (String) -> Unit,
    onGoHome: () -> Unit,
    userName: String?,
    viewModel: YearInReviewViewModel = hiltViewModel(),
) {
    UiEffectHost(effects = viewModel.effects)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val years by viewModel.availableYears.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val posterState = remember { PosterExportState() }
    var busy by remember { mutableStateOf(false) }
    var pendingSave by remember { mutableStateOf(false) }

    val ready = uiState as? YearInReviewUiState.Ready
    val report = ready?.report
    val posterCovers by rememberPosterCovers(
        covers = report?.watch?.covers.orEmpty(),
        onCoverFailed = viewModel::refreshCover,
    )

    val savedText = stringResource(R.string.yr_poster_saved)
    val saveFailedText = stringResource(R.string.yr_poster_save_failed)
    val shareFailedText = stringResource(R.string.yr_poster_share_failed)
    val shareTitle = stringResource(R.string.share)
    val eggToast = stringResource(R.string.yr_egg_toast)

    fun doSave() {
        val year = report?.year ?: return
        scope.launch {
            busy = true
            val bitmap = posterState.capture()
            val ok = bitmap != null && YearInReviewPosterSaver.saveToGallery(context, bitmap, year)
            GlobalToasts.show(
                if (ok) savedText else saveFailedText,
                level = if (ok) GlobalToasts.ToastLevel.SUCCESS else GlobalToasts.ToastLevel.ERROR,
            )
            if (ok) viewModel.logShared()
            busy = false
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pendingSave = true else GlobalToasts.show(saveFailedText, level = GlobalToasts.ToastLevel.WARNING)
    }
    LaunchedEffect(pendingSave) {
        if (pendingSave) {
            pendingSave = false
            doSave()
        }
    }

    fun requestSave() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            saveLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            doSave()
        }
    }

    fun doShare() {
        val year = report?.year ?: return
        scope.launch {
            busy = true
            val bitmap = posterState.capture()
            val uri = bitmap?.let { YearInReviewPosterSaver.writeToCache(context, it, year) }
            if (uri == null) {
                GlobalToasts.show(shareFailedText, level = GlobalToasts.ToastLevel.ERROR)
            } else {
                viewModel.logShared()
                runCatching { context.startActivity(YearInReviewPosterSaver.shareIntent(uri, shareTitle)) }
                    .onFailure { GlobalToasts.show(shareFailedText, level = GlobalToasts.ToastLevel.ERROR) }
            }
            busy = false
        }
    }

    // 封面加载失败（CDN 410 等）时由各封面组件回调到这里续链
    CompositionLocalProvider(LocalCoverLoadFailed provides viewModel::refreshCover) {
    Box(modifier = Modifier.fillMaxSize()) {
        if (report != null) {
            PosterExportLayer(state = posterState, report = report, covers = posterCovers, userName = userName)
        }
        YearInReviewBackground()
        when (val state = uiState) {
            YearInReviewUiState.Loading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LoadingContent()
            }

            is YearInReviewUiState.Empty -> YearInReviewEmptyScreen(
                year = state.year,
                years = years,
                onSwitchYear = viewModel::switchYear,
                onBack = onBack,
                onGoHome = onGoHome,
            )

            is YearInReviewUiState.Ready -> ReadyPager(
                state = state,
                years = years,
                posterCovers = posterCovers,
                busy = busy,
                onBack = onBack,
                onNavigateToVideo = onNavigateToVideo,
                onSwitchYear = viewModel::switchYear,
                onSave = ::requestSave,
                onShare = ::doShare,
                onEasterEgg = {
                    GlobalToasts.show(eggToast, level = GlobalToasts.ToastLevel.INFO)
                },
                userName = userName,
            )
        }
    }
    }
}

// ---------------------------------------------------------------- Pager

@Composable
private fun ReadyPager(
    state: YearInReviewUiState.Ready,
    years: List<Int>,
    posterCovers: List<ImageBitmap>,
    busy: Boolean,
    onBack: () -> Unit,
    onNavigateToVideo: (String) -> Unit,
    onSwitchYear: (Int) -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onEasterEgg: () -> Unit,
    userName: String?,
) {
    val pages = state.pages
    val report = state.report
    val pagerState = rememberPagerState(initialPage = 0) { pages.size }
    val scope = rememberCoroutineScope()

    BackHandler(enabled = pagerState.currentPage > 0) {
        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
    }

    val nextLabel = stringResource(R.string.yr_next_page)
    val prevLabel = stringResource(R.string.yr_prev_page)
    val pagerDescription = stringResource(R.string.yr_page_indicator_cd, pagerState.currentPage + 1, pages.size)

    Column(modifier = Modifier.fillMaxSize()) {
        YearInReviewChrome(
            current = pagerState.currentPage,
            total = pages.size,
            year = report.year,
            onClose = onBack,
            modifier = Modifier
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        )
        Box(modifier = Modifier.weight(1f).fillMaxWidth().navigationBarsPadding()) {
            VerticalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxSize()
                    .semantics {
                        contentDescription = pagerDescription
                        customActions = listOf(
                            CustomAccessibilityAction(nextLabel) {
                                if (pagerState.currentPage < pages.lastIndex) {
                                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                                }
                                true
                            },
                            CustomAccessibilityAction(prevLabel) {
                                if (pagerState.currentPage > 0) {
                                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                                }
                                true
                            },
                        )
                    },
                beyondViewportPageCount = 1,
                key = { index -> pages[index].name },
            ) { index ->
                val page = pages[index]
                val reveal = rememberReveal(isCurrent = pagerState.currentPage == index)
                when (page) {
                    YearInReviewPage.COVER -> CoverPage(
                        report = report,
                        availableYears = years,
                        reveal = reveal,
                        onYearSelected = onSwitchYear,
                        userName = userName,
                    )

                    YearInReviewPage.TOGETHER -> TogetherPage(report, reveal)
                    YearInReviewPage.WATCH_OVERVIEW -> WatchOverviewPage(report, reveal)
                    YearInReviewPage.MONTHLY -> MonthlyPage(report, reveal, java.time.LocalDate.now())
                    YearInReviewPage.CHRONO -> ChronoPage(report, reveal)
                    YearInReviewPage.TASTE -> TastePage(report, reveal, onNavigateToVideo)
                    YearInReviewPage.WALL -> WallPage(report, reveal, onNavigateToVideo)
                    YearInReviewPage.CHECK_IN -> CheckInPage(report, reveal)
                    YearInReviewPage.DISH -> DishPage(report, reveal, onNavigateToVideo)
                    YearInReviewPage.SEARCH -> SearchPage(report, reveal)
                    YearInReviewPage.DOWNLOAD -> DownloadPage(report, reveal, onNavigateToVideo)
                    YearInReviewPage.KEYFRAME -> KeyframePage(report, reveal)
                    YearInReviewPage.PERSONA -> PersonaPage(report, reveal, userName)
                    YearInReviewPage.FINALE -> FinalePage(
                        report = report,
                        reveal = reveal,
                        posterCovers = posterCovers,
                        busy = busy,
                        onSave = onSave,
                        onShare = onShare,
                        onReplay = { scope.launch { pagerState.animateScrollToPage(0) } },
                        onDone = onBack,
                        onEasterEgg = onEasterEgg,
                        userName = userName,
                    )
                }
            }
            if (pagerState.currentPage < pages.lastIndex) {
                SwipeUpHint(
                    // 封面页用「上滑开启」，其余页用「上滑继续」
                    text = stringResource(
                        if (pagerState.currentPage == 0) R.string.yr_swipe_up_hint else R.string.yr_swipe_next_hint,
                    ),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
                )
            }
        }
    }
}

/** 顶部 chrome：左侧标题 + 分段进度条，右侧关闭。 */
@Composable
private fun YearInReviewChrome(
    current: Int,
    total: Int,
    year: Int,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val appName = stringResource(R.string.app_launcher_name)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "$appName · $year",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                repeat(total) { index ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(
                                if (index <= current) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerHighest
                            ),
                    )
                }
            }
        }
        IconButton(onClick = onClose) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.close),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 底部「上滑继续」提示，箭头轻微上下浮动。 */
@Composable
private fun SwipeUpHint(text: String, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "swipe")
    val offset by transition.animateFloat(
        initialValue = 0f,
        targetValue = -6f,
        animationSpec = infiniteRepeatable(
            animation = tween(700),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "swipeOffset",
    )
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.width(2.dp))
            Icon(
                imageVector = Icons.Filled.KeyboardArrowUp,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .graphicsLayer { translationY = offset.dp.toPx() },
            )
        }
    }
}

// ---------------------------------------------------------------- 空状态

@Composable
private fun YearInReviewEmptyScreen(
    year: Int,
    years: List<Int>,
    onSwitchYear: (Int) -> Unit,
    onBack: () -> Unit,
    onGoHome: () -> Unit,
) {
    val appName = stringResource(R.string.app_launcher_name)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$appName · $year",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.close),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
        Image(
            painter = painterResource(R.drawable.yr_empty),
            contentDescription = null,
            modifier = Modifier
                .fillMaxWidth(0.56f)
                .aspectRatio(1f),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.yr_empty_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.yr_empty_desc),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val otherYears = years.filter { it != year }
        if (otherYears.isNotEmpty()) {
            Spacer(modifier = Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                otherYears.take(3).forEach { other ->
                    FilterChip(
                        selected = false,
                        onClick = { onSwitchYear(other) },
                        label = { Text(stringResource(R.string.yr_empty_other_year, other)) },
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
        Button(onClick = onGoHome) { Text(stringResource(R.string.yr_empty_go_home)) }
        Spacer(modifier = Modifier.height(8.dp))
        TextButton(onClick = onBack) { Text(stringResource(R.string.close)) }
        Spacer(modifier = Modifier.height(24.dp))
    }
}

// ---------------------------------------------------------------- 尾声 / 海报

@Composable
private fun FinalePage(
    report: YearInReviewReport,
    reveal: RevealState,
    posterCovers: List<ImageBitmap>,
    busy: Boolean,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onReplay: () -> Unit,
    onDone: () -> Unit,
    onEasterEgg: () -> Unit,
    userName: String?,
) {
    var taps by remember { mutableIntStateOf(0) }
    var posterVisible by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(taps) {
        if (taps >= 7) {
            taps = 0
            onEasterEgg()
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 结尾插画是这一页的主角，给它更大的空间
        IllustrationCard(
            resId = R.drawable.yr_outro,
            modifier = Modifier
                .fillMaxWidth(0.74f)
                .aspectRatio(4f / 5f)
                .clip(RoundedCornerShape(28.dp))
                .clickable { taps++ }
                .reveal(reveal.at(0), slide = 28.dp),
        )
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = if (userName.isNullOrBlank()) {
                stringResource(R.string.yr_outro_title, report.year + 1)
            } else {
                stringResource(R.string.yr_outro_title_named, report.year + 1, userName)
            },
            modifier = Modifier.reveal(reveal.at(1)),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.yr_outro_sub, stringResource(R.string.app_launcher_name)),
            modifier = Modifier.reveal(reveal.at(2)),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(28.dp))
        // 海报不再常驻页面，点「分享海报」才弹出
        Button(
            onClick = { posterVisible = true },
            modifier = Modifier
                .fillMaxWidth(0.66f)
                .reveal(reveal.at(3)),
        ) {
            Text(stringResource(R.string.yr_share_poster), style = MaterialTheme.typography.titleMedium)
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.yr_outro_hint),
            modifier = Modifier.reveal(reveal.at(4)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(18.dp))
        Row(modifier = Modifier.reveal(reveal.at(5))) {
            TextButton(onClick = onReplay) { Text(stringResource(R.string.yr_replay)) }
            TextButton(onClick = onDone) { Text(stringResource(R.string.yr_done)) }
        }
        Spacer(modifier = Modifier.height(48.dp))
    }

    if (posterVisible) {
        PosterDialog(
            report = report,
            covers = posterCovers,
            userName = userName,
            busy = busy,
            onSave = onSave,
            onShare = onShare,
            onDismiss = { posterVisible = false },
        )
    }
}

/**
 * 点击「分享海报」后弹出的海报预览：可保存到相册或直接分享。
 *
 * 海报按宽度定高（9:16）。系统「显示大小 / 字体」调大时，对话框内边距与按钮会跟着变高，
 * 按宽度铺满会让整个对话框超出窗口；这里先按可用高度扣掉按钮区（随字体缩放估算）反推海报宽度，
 * 再与可用宽度取小，保证任何缩放设置下都装得下，内容超出时仍可滚动兜底。
 */
@Composable
private fun PosterDialog(
    report: YearInReviewReport,
    covers: List<ImageBitmap>,
    userName: String?,
    busy: Boolean,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(modifier = Modifier.padding(horizontal = 20.dp)) {
            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val dialogPadding = 32.dp
            // 间距 14 + 按钮行 48 + 关闭 48，按字体缩放放大
            val chromeHeight = (14f + 96f * fontScale).dp
            val posterMaxHeight = (maxHeight - dialogPadding - chromeHeight)
                .coerceAtLeast(160.dp * fontScale)
            val posterWidth = minOf(maxWidth, posterMaxHeight * 9f / 16f)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(
                    modifier = Modifier
                        .padding(16.dp)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    YearInReviewPosterPreview(
                        report = report,
                        covers = covers,
                        modifier = Modifier
                            .width(posterWidth)
                            .clip(RoundedCornerShape(16.dp)),
                        userName = userName,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilledTonalButton(onClick = onSave, enabled = !busy) {
                            if (busy) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(stringResource(R.string.yr_save_image))
                        }
                        Button(onClick = onShare, enabled = !busy) {
                            Text(stringResource(R.string.share))
                        }
                    }
                    TextButton(onClick = onDismiss, enabled = !busy) {
                        Text(stringResource(R.string.close))
                    }
                }
            }
        }
    }
}
