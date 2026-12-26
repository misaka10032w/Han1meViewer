package com.yenaly.han1meviewer.ui.notification

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.yenaly.han1meviewer.logic.model.HanimeNotification
import com.yenaly.han1meviewer.logic.model.HanimeNotificationDisplayType
import com.yenaly.han1meviewer.logic.model.HanimeNotificationFilter
import com.yenaly.han1meviewer.logic.model.HanimeNotificationTarget
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.canLoadMore
import com.yenaly.han1meviewer.logic.state.dataOrNull
import com.yenaly.han1meviewer.logic.state.isPullRefreshing
import com.yenaly.han1meviewer.ui.component.appbar.HanimeScaffold
import com.yenaly.han1meviewer.ui.component.dialog.ConfirmDialog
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
fun NotificationRouteScreen(
    onBack: () -> Unit,
    onOpenTarget: (HanimeNotificationTarget) -> Unit,
    viewModel: NotificationViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val notifications = state.dataOrNull?.items?.items.orEmpty()
    val unreadCount by viewModel.unreadCount.collectAsStateWithLifecycle()
    val isMarkingAllRead by viewModel.isMarkingAllRead.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val canLoadMore = state.canLoadMore
    var filterBarVisible by rememberSaveable { mutableStateOf(true) }
    var confirmMarkAllRead by rememberSaveable { mutableStateOf(false) }

    UiEffectHost(effects = viewModel.effects)

    // 与在线历史、创作中心一致：顶部筛选条随列表向下滚动收起，向上滚回时重新出现。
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

    LaunchedEffect(canLoadMore, listState, notifications.size) {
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

    ConfirmDialog(
        visible = confirmMarkAllRead,
        title = stringResource(R.string.mark_all_read_title),
        message = stringResource(R.string.mark_all_read_message),
        confirmText = stringResource(R.string.mark_all_read),
        dismissText = stringResource(R.string.cancel),
        onConfirm = {
            confirmMarkAllRead = false
            viewModel.markAllRead()
        },
        onDismiss = { confirmMarkAllRead = false },
    )

    HanimeScaffold(
        title = stringResource(R.string.notifications),
        onBack = onBack,
        actions = {
            TextButton(
                onClick = { confirmMarkAllRead = true },
                enabled = (unreadCount > 0 || notifications.any { it.isUnread }) && !isMarkingAllRead,
            ) {
                if (isMarkingAllRead) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.DoneAll,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.mark_all_read))
            }
        },
    ) { paddingValues ->
        CollapsingHeaderBox(
            headerVisible = filterBarVisible,
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            header = {
                NotificationFilterRow(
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
                    isLoading = state is PageState.Loading && notifications.isEmpty(),
                    isError = state is PageState.Error && notifications.isEmpty(),
                    isEmpty = notifications.isEmpty() &&
                            state !is PageState.Loading && state !is PageState.Error,
                    errorMessage = (state as? PageState.Error)?.throwable?.message.orEmpty(),
                    onRetry = viewModel::refresh,
                    emptyHint = stringResource(
                        if (filter == HanimeNotificationFilter.SYSTEM) {
                            R.string.no_system_notifications
                        } else {
                            R.string.no_notifications
                        }
                    ),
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
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(notifications, key = { it.stableKey }) { notification ->
                            NotificationCard(
                                notification = notification,
                                onClick = {
                                    viewModel.markRead(notification)
                                    notification.target?.let(onOpenTarget)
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
private fun NotificationFilterRow(
    selected: HanimeNotificationFilter,
    onSelected: (HanimeNotificationFilter) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HanimeNotificationFilter.entries.forEach { filter ->
            val label = when (filter) {
                HanimeNotificationFilter.ALL -> R.string.comment_filter_all
                HanimeNotificationFilter.UNREAD -> R.string.notification_filter_unread
                HanimeNotificationFilter.REPLIES -> R.string.notification_filter_replies
                HanimeNotificationFilter.LIKES -> R.string.notification_filter_likes
                HanimeNotificationFilter.SYSTEM -> R.string.notification_filter_system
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
private fun NotificationCard(
    notification: HanimeNotification,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val displayType = notification.displayType
    val colorScheme = MaterialTheme.colorScheme

    val accentContainer = when (displayType) {
        HanimeNotificationDisplayType.LIKE -> colorScheme.tertiaryContainer
        HanimeNotificationDisplayType.REPLY -> colorScheme.primaryContainer
        HanimeNotificationDisplayType.OTHER -> colorScheme.surfaceContainerHighest
    }

    val accentContent = when (displayType) {
        HanimeNotificationDisplayType.LIKE -> colorScheme.onTertiaryContainer
        HanimeNotificationDisplayType.REPLY -> colorScheme.onPrimaryContainer
        HanimeNotificationDisplayType.OTHER -> colorScheme.onSurfaceVariant
    }

    val cardColor = if (notification.isUnread) {
        colorScheme.surfaceContainer
    } else {
        colorScheme.surfaceContainerLow
    }

    ElevatedCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = cardColor,
        ),
        elevation = CardDefaults.elevatedCardElevation(
            defaultElevation = if (notification.isUnread) 2.dp else 1.dp,
        ),
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = 14.dp,
                vertical = 14.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            // 头像及未读标记
            Box {
                if (notification.avatarUrl != null) {
                    AsyncImage(
                        model = notification.avatarUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(accentContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = when (displayType) {
                                HanimeNotificationDisplayType.LIKE ->
                                    Icons.Filled.ThumbUp

                                HanimeNotificationDisplayType.REPLY ->
                                    Icons.Filled.Forum

                                HanimeNotificationDisplayType.OTHER ->
                                    Icons.Outlined.Notifications
                            },
                            contentDescription = null,
                            tint = accentContent,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                // 未读状态指示器
                if (notification.isUnread) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(11.dp)
                            .background(cardColor, CircleShape)
                            .padding(2.dp)
                            .background(colorScheme.error, CircleShape),
                    )
                }
            }

            // 通知主体
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // 标题行
                if (
                    notification.actor.isNotBlank() ||
                    displayType != HanimeNotificationDisplayType.OTHER
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (notification.actor.isNotBlank()) {
                            Text(
                                text = notification.actor,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }

                        // 通知类型标签
                        if (displayType != HanimeNotificationDisplayType.OTHER) {
                            val isLike =
                                displayType == HanimeNotificationDisplayType.LIKE

                            Surface(
                                color = accentContainer,
                                contentColor = accentContent,
                                shape = CircleShape,
                            ) {
                                Row(
                                    modifier = Modifier.padding(
                                        horizontal = 7.dp,
                                        vertical = 3.dp,
                                    ),
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = if (isLike) {
                                            Icons.Filled.ThumbUp
                                        } else {
                                            Icons.Filled.Forum
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(12.dp),
                                    )

                                    Text(
                                        text = stringResource(
                                            if (isLike) {
                                                R.string.notification_type_like
                                            } else {
                                                R.string.notification_type_reply
                                            }
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }

                // 通知内容
                Text(
                    text = notification.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )

                // 时间
                if (notification.time.isNotBlank()) {
                    Text(
                        text = DisplayTextLocalizer.localizeRelativeTime(
                            notification.time
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 内容缩略图
            notification.thumbnailUrl?.let { url ->
                AsyncImage(
                    model = url,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .width(84.dp)
                        .height(60.dp)
                        .clip(RoundedCornerShape(12.dp)),
                )
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 420, heightDp = 500)
@Composable
private fun NotificationCardPreview() {
    ComponentPreview {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NotificationCard(
                notification = HanimeNotification(
                    id = "1",
                    kind = "notification",
                    actor = "示例用户",
                    message = "評論了你的影片：「示例影片」",
                    time = "5分钟前",
                    avatarUrl = null,
                    thumbnailUrl = null,
                    isUnread = true,
                    target = HanimeNotificationTarget("410028", commentId = "123"),
                    rawHref = null,
                ),
                onClick = {},
            )
            NotificationCard(
                notification = HanimeNotification(
                    id = "2",
                    kind = "notification",
                    actor = "另一位用户",
                    message = "讚好了你的影片：「示例影片」",
                    time = "10分钟前",
                    avatarUrl = null,
                    thumbnailUrl = null,
                    isUnread = false,
                    target = HanimeNotificationTarget("410028"),
                    rawHref = null,
                ),
                onClick = {},
            )
        }
    }
}
