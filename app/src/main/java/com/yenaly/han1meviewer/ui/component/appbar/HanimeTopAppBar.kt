package com.yenaly.han1meviewer.ui.component.appbar

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.yenaly.han1meviewer.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HanimeTopAppBar(
    modifier: Modifier = Modifier,
    title: String = "",
    onBack: (() -> Unit)?,
    subtitle: (@Composable () -> Unit)? = null,
    titleContent: (@Composable () -> Unit)? = null,
    actions: @Composable () -> Unit = {},
    scrollBehavior: TopAppBarScrollBehavior? = null,
) {
    HanimeAppBarSurface(modifier = modifier, scrollBehavior = scrollBehavior) {
        TopAppBar(
            colors = hanimeTopAppBarColors(),
            title = {
                when {
                    // 需要下拉菜单等交互的标题（如 Getchu 月份选择）走这里
                    titleContent != null -> titleContent()
                    subtitle != null -> {
                        Column {
                            Text(
                                text = title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            subtitle()
                        }
                    }

                    else -> {
                        Text(
                            text = title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            navigationIcon = {
                if (onBack != null) {
                    FilledIconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_baseline_arrow_back_24),
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                }
            },
            actions = { actions() },
            scrollBehavior = scrollBehavior,
        )
    }
}
