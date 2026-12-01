package com.yenaly.han1meviewer.ui.component.content

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.ui.component.animation.SittingCatLoadingAnimation
import com.yenaly.han1meviewer.ui.component.preview.ComponentPreview

/** 随机加载提示文案；[LoadingContent] 与 PageContent 的默认 loading 文案都走这里。 */
@Composable
fun rememberRandomLoadingHint(): String {
    val placeholders = stringArrayResource(R.array.loading_hints)
    return remember(placeholders) { placeholders.random() }
}

/**
 * 加载状态内容组件。
 *
 * 展示加载指示器和提示文本。
 *
 * @param modifier 修饰符
 * @param message 加载提示文本，默认随机取一条 loading_hints
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoadingContent(
    modifier: Modifier = Modifier,
    message: String = rememberRandomLoadingHint(),
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SittingCatLoadingAnimation(modifier = Modifier.size(70.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LoadingContentPreview() {
    ComponentPreview {
        LoadingContent()
    }
}
