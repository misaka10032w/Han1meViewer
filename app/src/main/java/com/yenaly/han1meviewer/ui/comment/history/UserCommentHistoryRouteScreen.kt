package com.yenaly.han1meviewer.ui.comment.history

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.model.UserCommentHistoryFilter
import com.yenaly.han1meviewer.logic.model.UserCommentHistoryItem
import com.yenaly.han1meviewer.logic.model.UserCommentHistoryKind
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.canLoadMore
import com.yenaly.han1meviewer.logic.state.dataOrNull
import com.yenaly.han1meviewer.logic.state.isPullRefreshing
import com.yenaly.han1meviewer.ui.component.appbar.HanimeScaffold
import com.yenaly.han1meviewer.ui.component.feedback.UiEffectHost
import com.yenaly.han1meviewer.ui.component.layout.CollapsingHeaderBox
import com.yenaly.han1meviewer.ui.component.list.HanimePullToRefreshBox
import com.yenaly.han1meviewer.ui.component.list.LoadMoreFooter
import com.yenaly.han1meviewer.ui.component.list.PageContent
import com.yenaly.han1meviewer.ui.component.list.lazy.LazyColumn
import com.yenaly.han1meviewer.ui.component.preview.ComponentPreview
import com.yenaly.han1meviewer.ui.component.video.SelectableTag
import com.yenaly.han1meviewer.util.text.DisplayTextLocalizer
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@Composable
fun UserCommentHistoryRouteScreen(
    onBack: () -> Unit,
    onOpenComment: (videoCode: String, commentId: String?, replyId: String?) -> Unit,
    viewModel: UserCommentHistoryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val historyItems = state.dataOrNull?.items?.items.orEmpty()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val canLoadMore = state.canLoadMore
    var filterBarVisible by rememberSaveable { mutableStateOf(true) }

    UiEffectHost(effects = viewModel.effects)

    // 与在线历史、创作中心一致：滚动时收起筛选条，回滚时重新出现。
    LaunchedEffect(listState) {
        var previousIndex = listState.firstVisibleItemIndex
        var previousOffset = listState.firstVisibleItemScrollOffset
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.distinctUntilChanged().collect { [currentIndex, currentOffset] ->
            filterBarVisible = when {
                !listState.canScrollBackward -> true
                currentIndex < previousIndex -> true
                currentIndex > previousIndex -> false
                currentOffset < previousOffset -> true
                currentOffset > previousOffset -> false
                else -> filterBarVisible
            }
            previousIndex = currentIndex
            previousOffset = currentOffset
        }
    }

    // 与评论主列表一致：接近底部时自动请求下一页，条目数参与触发条件，
    // 新一页加入后仍然贴近底部时可以继续加载。
    LaunchedEffect(canLoadMore, listState, historyItems.size) {
        if (!canLoadMore) return@LaunchedEffect
        snapshotFlow {
            val layout = listState.layoutInfo
            val lastVisibleIndex = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            lastVisibleIndex to layout.totalItemsCount
        }.distinctUntilChanged().collect { [lastVisibleIndex, totalItemsCount] ->
            if (totalItemsCount > 0 && lastVisibleIndex >= totalItemsCount - 4) {
                viewModel.loadMore()
            }
        }
    }

    HanimeScaffold(
        title = stringResource(R.string.my_comments_and_replies),
        onBack = onBack,
    ) { paddingValues ->
        CollapsingHeaderBox(
            headerVisible = filterBarVisible,
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            header = {
                CommentHistoryFilterRow(
                    selected = filter,
                    onSelected = { targetFilter ->
                        if (targetFilter != filter) {
                            // 只有用户主动换筛选才回到顶部；返回本页时不能重置滚动位置。
                            filterBarVisible = true
                            viewModel.setFilter(targetFilter)
                            scope.launch { listState.scrollToItem(0) }
                        }
                    },
                )
            },
        ) { contentPaddingTop ->
            HanimePullToRefreshBox(
                isRefreshing = state.isPullRefreshing,
                onRefresh = viewModel::refresh,
                modifier = Modifier.fillMaxSize(),
                indicatorTopPadding = contentPaddingTop,
            ) {
                PageContent(
                    isLoading = state is PageState.Loading && historyItems.isEmpty(),
                    isError = state is PageState.Error && historyItems.isEmpty(),
                    isEmpty = historyItems.isEmpty() && state !is PageState.Loading && state !is PageState.Error,
                    errorMessage = (state as? PageState.Error)?.throwable?.message.orEmpty(),
                    onRetry = viewModel::refresh,
                    emptyHint = stringResource(R.string.no_comment_history),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = contentPaddingTop + 8.dp,
                            bottom = 8.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(historyItems, key = { it.stableKey }) { item ->
                            UserCommentHistoryCard(
                                item = item,
                                onClick = item.videoCode?.let { videoCode ->
                                    {
                                        onOpenComment(videoCode, item.commentId, item.replyId)
                                    }
                                },
                            )
                        }
                        item(key = "load_more_footer") {
                            LoadMoreFooter(
                                state = state,
                                onRetry = viewModel::loadMore,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentHistoryFilterRow(
    selected: UserCommentHistoryFilter,
    onSelected: (UserCommentHistoryFilter) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        UserCommentHistoryFilter.entries.forEach { filter ->
            val label = when (filter) {
                UserCommentHistoryFilter.ALL -> R.string.comment_filter_all
                UserCommentHistoryFilter.COMMENT -> R.string.comment_filter_comments
                UserCommentHistoryFilter.REPLY -> R.string.comment_filter_replies
            }
            SelectableTag(
                text = stringResource(label),
                selected = filter == selected,
                onClick = { onSelected(filter) },
            )
        }
    }
}

@Composable
private fun UserCommentHistoryCard(
    item: UserCommentHistoryItem,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme

    val cardColors = CardDefaults.elevatedCardColors(
        containerColor = colorScheme.surfaceContainerLow,
    )

    val cardElevation = CardDefaults.elevatedCardElevation(
        defaultElevation = 1.dp,
    )

    val cardShape = RoundedCornerShape(20.dp)

    if (onClick != null) {
        ElevatedCard(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = cardShape,
            colors = cardColors,
            elevation = cardElevation,
        ) {
            UserCommentHistoryCardContent(item)
        }
    } else {
        // 网站部分记录链接为 "#"，仅展示内容，不提供点击交互。
        ElevatedCard(
            modifier = modifier.fillMaxWidth(),
            shape = cardShape,
            colors = cardColors,
            elevation = cardElevation,
        ) {
            UserCommentHistoryCardContent(item)
        }
    }
}

@Composable
private fun UserCommentHistoryCardContent(
    item: UserCommentHistoryItem,
) {
    val colorScheme = MaterialTheme.colorScheme

    Column(
        modifier = Modifier.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            // 视频缩略图
            item.thumbnailUrl?.let { url ->
                AsyncImage(
                    model = url,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(108.dp)
                        .height(76.dp)
                        .clip(RoundedCornerShape(12.dp)),
                )
            }

            // 评论内容
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                // 类型标签及互动信息
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val isComment = item.kind == UserCommentHistoryKind.COMMENT

                    Surface(
                        color = colorScheme.secondaryContainer,
                        contentColor = colorScheme.onSecondaryContainer,
                        shape = CircleShape,
                    ) {
                        Text(
                            text = stringResource(
                                if (isComment) {
                                    R.string.comment
                                } else {
                                    R.string.reply
                                }
                            ),
                            modifier = Modifier.padding(
                                horizontal = 9.dp,
                                vertical = 4.dp,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    // 时间
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        if (item.date.isNotBlank()) {
                            Text(
                                text = DisplayTextLocalizer.localizeRelativeTime(
                                    item.date
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // 点赞数量
                    item.likeCount?.let { count ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ThumbUp,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = colorScheme.onSurfaceVariant,
                            )

                            Text(
                                text = count.toString(),
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // 评论正文
                Text(
                    text = item.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurface,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // 上下文 / 原评论
        item.context?.let { context ->
            Surface(
                color = colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(12.dp),
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = 10.dp,
                        vertical = 9.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    // 引用装饰线
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(36.dp)
                            .clip(CircleShape)
                            .background(colorScheme.outlineVariant),
                    )

                    Text(
                        text = context,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 420, heightDp = 700)
@Composable
private fun UserCommentHistoryCardPreview() {
    ComponentPreview {
        UserCommentHistoryCard(
            item = UserCommentHistoryItem(
                id = "1001",
                kind = UserCommentHistoryKind.REPLY,
                videoCode = "410028",
                thumbnailUrl = null,
                context = "评论 • 这是一条用于预览的父评论内容。",
                content = "这是一条用于预览的回复内容。",
                likeCount = 12,
                date = "2小时前",
                commentId = "900",
                replyId = "1001",
            ),
            onClick = {},
        )
    }
}
