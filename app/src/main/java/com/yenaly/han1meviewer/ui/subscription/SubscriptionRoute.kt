package com.yenaly.han1meviewer.ui.subscription

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.util.getHanimeSearchShareText
import com.yenaly.han1meviewer.util.getHanimeShareText
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.component.feedback.UiEffectHost
import com.yenaly.han1meviewer.ui.subscription.screen.SubscriptionScreen
import com.yenaly.han1meviewer.ui.subscription.viewmodel.MySubscriptionsViewModel
import com.yenaly.han1meviewer.util.clip.copyTextToClipboard

@Composable
fun SubscriptionRouteScreen(
    onBack: () -> Unit,
    onNavigateToSearch: (String?) -> Unit,
    onNavigateToVideo: (String) -> Unit,
) {
    val viewModel: MySubscriptionsViewModel = hiltViewModel()

    UiEffectHost(effects = viewModel.effects)
    val copied = stringResource(R.string.copy_to_clipboard)
    SubscriptionScreen(
        navigateBack = onBack,
        viewModel = viewModel,
        onClickArtist = { onNavigateToSearch(it) },
        onLongClickArtist = { artistName ->
            copyTextToClipboard(getHanimeSearchShareText(artistName))
            GlobalToasts.show(copied, level = GlobalToasts.ToastLevel.INFO)
        },
        onClickVideosItem = onNavigateToVideo,
        onLongClickVideosItem = { videoCode, title ->
            copyTextToClipboard(getHanimeShareText(title, videoCode))
            GlobalToasts.show(copied, level = GlobalToasts.ToastLevel.INFO)
        },
    )
}
