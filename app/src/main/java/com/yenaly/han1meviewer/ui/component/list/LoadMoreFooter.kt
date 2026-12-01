package com.yenaly.han1meviewer.ui.component.list

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.logic.state.PagedList
import com.yenaly.han1meviewer.logic.state.dataOrNull
import com.yenaly.han1meviewer.logic.state.isLoadingNextPage
import com.yenaly.han1meviewer.ui.component.list.lazy.LazyColumn
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

/**
 * 分页列表的加载更多页脚，直接消费分页页状态：加载中转圈，没有下一页显示"已全部加载"，
 * 失败可重试。
 *
 * @param onRetry 加载下一页失败时的重试回调
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoadMoreFooter(
    state: PageState<PagedList<*>>,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    onRetry: (() -> Unit)? = null,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        val paged = state.dataOrNull
        when {
            state is PageState.Loading || state.isLoadingNextPage -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LoadingIndicator(
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(R.string.loading),
                        color = textColor,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            state is PageState.Error -> {
                Text(
                    text = stringResource(R.string.load_failed_retry),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = if (onRetry != null) Modifier.clickable(onClick = onRetry) else Modifier,
                )
            }

            paged != null && !paged.hasMore -> {
                Text(
                    text = stringResource(R.string.load_complete_with_pages, paged.page),
                    color = textColor.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun LoadMoreFooterPreview() {
    var loadMoreState by remember {
        mutableStateOf<PageState<PagedList<Unit>>>(PageState.Loading)
    }

    LaunchedEffect(Unit) {
        delay(1000.milliseconds)
        loadMoreState = PageState.Success(PagedList(Unit, page = 3, hasMore = false))
    }

    LazyColumn {
        items(20) { index ->
            Text("Item $index")
        }

        item {
            LoadMoreFooter(
                state = loadMoreState,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
