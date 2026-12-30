package com.yenaly.han1meviewer.ui.video.screen

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.filter.applyKeywordDisplayFilter
import com.yenaly.han1meviewer.logic.model.HanimeInfo
import com.yenaly.han1meviewer.logic.model.HanimeVideo
import com.yenaly.han1meviewer.ui.component.filter.rememberContentFilter
import com.yenaly.han1meviewer.ui.component.list.lazy.LazyRow
import com.yenaly.han1meviewer.ui.component.text.ExpandableRichText
import com.yenaly.han1meviewer.ui.component.video.TagChipGroup
import com.yenaly.han1meviewer.ui.component.video.VideoCardItem
import com.yenaly.han1meviewer.ui.component.video.rememberCardResponsiveWidth
import com.yenaly.han1meviewer.ui.theme.SpacingNormal
import com.yenaly.han1meviewer.ui.theme.VideoNormalCardMinWidth
import com.yenaly.han1meviewer.ui.theme.VideoSimplifiedCardMinWidth
import com.yenaly.han1meviewer.util.text.DisplayTextLocalizer
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.datetime.LocalDate
import kotlinx.datetime.format

private val previewSafeDateFormat = LocalDate.Formats.ISO

@Composable
internal fun ArtistSection(
    artist: HanimeVideo.Artist,
    onOpenArtist: () -> Unit,
    onToggleSubscribe: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onOpenArtist, onLongClick = null)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(
                model = artist.avatarUrl,
                contentDescription = artist.name,
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape),
                contentScale = ContentScale.Crop,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = artist.genre,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            artist.post?.let {
                if (artist.isSubscribed) {
                    OutlinedButton(
                        onClick = onToggleSubscribe,
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        border = BorderStroke(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Text(text = stringResource(R.string.subscribed))
                    }
                } else {
                    Button(onClick = onToggleSubscribe) {
                        Text(text = stringResource(R.string.subscribe))
                    }
                }
            }
        }
    }
}

@Composable
internal fun TitleSection(video: HanimeVideo, onCopyText: (String) -> Unit) {
    val primaryTitle = video.chineseTitle?.takeIf { it.isNotBlank() } ?: video.title
    val secondaryTitle = video.title.takeIf { it != primaryTitle }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SelectionContainer {
            Text(
                text = primaryTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.combinedClickable(
                    onClick = {},
                    onLongClick = { },
                )
            )
        }

        secondaryTitle?.let {
            SelectionContainer {
                Text(
                    text = it,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.combinedClickable(
                        onClick = {},
                        onLongClick = { },
                    )
                )
            }
        }
    }
}

@Composable
internal fun MetaSection(
    video: HanimeVideo,
    fromDownload: Boolean,
    onRateVideo: (Boolean) -> Unit,
) {
    val viewsText = if (fromDownload) {
        stringResource(R.string.s_view_times, "0721")
    } else {
        DisplayTextLocalizer.localizeViews(video.views.toString())
    }
    val uploadTime = video.uploadTime?.format(previewSafeDateFormat).orEmpty()

    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!fromDownload && video.ratingCount != null) {
            VideoRatingButtons(
                video = video,
                onRateVideo = onRateVideo,
            )
        }
        MetaInfoItem(
            icon = {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                )
            },
            text = viewsText,
        )

        MetaInfoItem(
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                )
            },
            text = uploadTime,
        )
    }
}

@Composable
private fun MetaInfoItem(
    icon: @Composable () -> Unit,
    text: String,
) {
    Row(
        modifier = Modifier.height(32.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        icon()
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun VideoRatingButtons(
    video: HanimeVideo,
    onRateVideo: (Boolean) -> Unit,
) {
    val likeContentColor by animateColorAsState(
        targetValue = if (video.isFav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "LikeColor"
    )
    val likeContainerColor by animateColorAsState(
        targetValue = if (video.isFav) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
        },
        label = "LikeContainer"
    )

    val dislikeContentColor by animateColorAsState(
        targetValue = if (video.isUnlike) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "DislikeColor"
    )
    val dislikeContainerColor by animateColorAsState(
        targetValue = if (video.isUnlike) {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
        },
        label = "DislikeContainer"
    )

    Row(
        modifier = Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(16.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .height(32.dp)
                .clip(RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp))
                .background(likeContainerColor)
                .combinedClickable(onClick = { onRateVideo(true) })
                .padding(start = 10.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector =
                    if (video.isFav) Icons.Filled.ThumbUp
                    else Icons.Outlined.ThumbUp,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = likeContentColor,
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "${video.likeRatio ?: 0}% (${video.ratingCount ?: 0})",
                style = MaterialTheme.typography.labelMedium,
                color = likeContentColor,
            )
        }

        Box(
            modifier = Modifier
                .width(1.dp)
                .height(32.dp)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        )

        Box(
            modifier = Modifier
                .size(width = 34.dp, height = 32.dp)
                .clip(RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp))
                .background(dislikeContainerColor)
                .combinedClickable(onClick = { onRateVideo(false) }),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector =
                    if (video.isUnlike) Icons.Filled.ThumbDown
                    else Icons.Outlined.ThumbDown,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = dislikeContentColor
            )
        }
    }
}

@Composable
internal fun ExpandableIntroductionSection(
    introduction: String,
    onIntroductionLinkClick: (String) -> Unit,
) {
    if (introduction.isBlank()) return
    ExpandableRichText(
        text = introduction,
        onLinkClick = onIntroductionLinkClick,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun ActionSection(
    isFav: Boolean,
    hasOriginalComic: Boolean,
    onQuickCheckIn: () -> Unit,
    onOpenOriginalComic: (() -> Unit)?,
    onToggleFavorite: () -> Unit,
    onManageMyList: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    onCopyShareText: () -> Unit,
    onOpenWebPage: () -> Unit,
    onOpenExternalPlayer: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VideoActionButton(
            iconRes = R.drawable.ic_baseline_check_circle_24,
            label = stringResource(R.string.quick_checkin),
            onClick = onQuickCheckIn,
        )
        if (hasOriginalComic && onOpenOriginalComic != null) {
            VideoActionButton(
                iconRes = R.drawable.ic_baseline_book,
                label = stringResource(R.string.original_comic),
                onClick = onOpenOriginalComic,
            )
        }
        VideoActionButton(
            iconRes = if (isFav) R.drawable.ic_baseline_favorite_24 else R.drawable.ic_baseline_favorite_border_24,
            label = if (isFav) stringResource(R.string.liked) else stringResource(R.string.add_to_fav),
            onClick = onToggleFavorite,
        )
        VideoActionButton(
            iconRes = R.drawable.baseline_format_list_bulleted_24,
            label = stringResource(R.string.add_to_playlist),
            onClick = onManageMyList,
        )
        VideoActionButton(
            iconRes = R.drawable.ic_baseline_download_24,
            label = stringResource(R.string.download),
            onClick = onDownload,
        )
        VideoActionButton(
            iconRes = R.drawable.ic_baseline_share_24,
            label = stringResource(R.string.share),
            onClick = onShare,
            onLongClick = onCopyShareText,
        )
        VideoActionButton(
            iconRes = R.drawable.ic_ext_link,
            label = stringResource(R.string.ext_player),
            onClick = onOpenExternalPlayer,
        )
        VideoActionButton(
            iconRes = R.drawable.ic_baseline_language_24,
            label = stringResource(R.string.jump_to_webpage),
            onClick = onOpenWebPage,
        )
    }
}

@Composable
private fun VideoActionButton(
    iconRes: Int,
    label: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .widthIn(min = 76.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun TagsSection(
    tags: List<String>,
    onTagClick: (String) -> Unit,
) {
    TagChipGroup(
        tags = tags,
        collapsible = true,
        collapsedMaxLines = 2,
        modifier = Modifier.fillMaxWidth(),
        onTagClick = onTagClick,
    )
}

@Composable
internal fun PlaylistSection(
    playlist: HanimeVideo.Playlist,
    initialIndex: Int?,
    onOpenVideo: (HanimeInfo) -> Unit,
    onShowAllPlaylist: (() -> Unit)?,
    onPlaylistScrollChange: (Int) -> Unit,
) {
    val [_, itemsToShow] = rememberCardResponsiveWidth()
    val videos = playlist.video
    val playingIndex = videos.indexOfFirst { it.isPlaying }
    val visibleItemCount = itemsToShow.toInt().coerceAtLeast(1)
    val centeredInitialIndex = if (playingIndex >= 0) {
        val centerOffset = (itemsToShow / 2f).toInt()
        val maxStartIndex = (videos.size - visibleItemCount).coerceAtLeast(0)
        (playingIndex - centerOffset).coerceIn(0, maxStartIndex)
    } else {
        0
    }
    val resolvedInitialIndex = (initialIndex ?: centeredInitialIndex)
        .coerceIn(0, videos.lastIndex.coerceAtLeast(0))
    val listState = remember(videos, resolvedInitialIndex) {
        LazyListState(firstVisibleItemIndex = resolvedInitialIndex)
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect(onPlaylistScrollChange)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(
            title = stringResource(R.string.series_video),
            subtitle = playlist.playlistName,
            actionText = if (onShowAllPlaylist != null) stringResource(R.string.more) else null,
            onActionClick = onShowAllPlaylist,
        )
        val [cardWidth, _] = rememberCardResponsiveWidth()
        LazyRow(
            state = listState,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 16.dp)
        ) {
            items(videos, key = { it.videoCode }) { item ->
                VideoCardItem(
                    modifier = Modifier.width(cardWidth),
                    videoItem = item,
                    isHorizontalCard = item.itemType == HanimeInfo.NORMAL,
                    isPlaying = item.isPlaying,
                    onClickVideosItem = { onOpenVideo(item) },
                    onLongClickVideosItem = { _, _ -> },
                )
            }
        }
    }
}

@Composable
internal fun RelatedVideosSection(
    videos: List<HanimeInfo>,
    onOpenVideo: (HanimeInfo) -> Unit,
) {
    val contentFilter = rememberContentFilter()
    val visibleVideos = remember(videos, contentFilter) {
        videos.applyKeywordDisplayFilter(contentFilter)
    }
    if (visibleVideos.isEmpty()) return
    Column(
        verticalArrangement = Arrangement.spacedBy(SpacingNormal),
    ) {
        SectionHeader(title = stringResource(R.string.related_video))

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val isNormal = visibleVideos.firstOrNull()?.itemType == HanimeInfo.NORMAL
            val minCardWidth =
                if (isNormal) VideoNormalCardMinWidth else VideoSimplifiedCardMinWidth
            val spacing = SpacingNormal
            val columns = maxOf(2, ((maxWidth + spacing) / (minCardWidth + spacing)).toInt())
            val itemWidth = ((maxWidth - (spacing * (columns - 1))) / columns) - 0.5.dp
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                maxItemsInEachRow = columns,
                horizontalArrangement = Arrangement.spacedBy(spacing),
                verticalArrangement = Arrangement.spacedBy(spacing)
            ) {
                visibleVideos.forEach { item ->
                    VideoCardItem(
                        modifier = Modifier.width(itemWidth),
                        videoItem = item,
                        isHorizontalCard = item.itemType == HanimeInfo.NORMAL,
                        isKeywordBlocked = contentFilter.matchesTitle(item.title),
                        onClickVideosItem = { onOpenVideo(item) },
                        onLongClickVideosItem = { _, _ -> },
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    subtitle: String? = null,
    actionText: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier.padding(start = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                )
                subtitle?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!actionText.isNullOrBlank() && onActionClick != null) {
                TextButton(onClick = onActionClick) {
                    Text(actionText)
                }
            }
        }
        HorizontalDivider()
    }
}
