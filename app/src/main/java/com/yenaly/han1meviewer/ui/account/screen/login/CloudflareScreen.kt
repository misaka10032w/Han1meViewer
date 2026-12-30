package com.yenaly.han1meviewer.ui.account.screen.login

import android.webkit.WebView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.ui.component.appbar.HanimeScaffold
import com.yenaly.han1meviewer.ui.component.list.HanimePullToRefreshWebView
import com.yenaly.han1meviewer.ui.component.preview.ComponentPreview


@Composable
fun CloudflareScreen(
    progress: Int,
    tipText: String,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onClose: () -> Unit,
    webViewFactory: () -> WebView,
) {
    HanimeScaffold(
        title = stringResource(R.string.complete_cloudflare_verification),
        onBack = onClose,
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
        ) {
            HanimePullToRefreshWebView(
                isRefreshing = isRefreshing,
                progress = progress,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize(),
                webViewFactory = webViewFactory,
            )

            Card(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                ),
            ) {
                Text(
                    text = tipText,
                    modifier = Modifier.padding(12.dp),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun CloudflareScreenPreview() {
    val context = LocalContext.current
    ComponentPreview {
        CloudflareScreen(
            progress = 40,
            tipText = "提示文本",
            isRefreshing = true,
            onRefresh = {},
            onClose = {},
            webViewFactory = {
                WebView(context).apply {
                }
            },
        )
    }
}
