package com.yenaly.han1meviewer.ui.playlist

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.util.getHanimeShareText
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.playlist.screen.PlaylistScreen
import com.yenaly.han1meviewer.ui.playlist.viewmodel.MyPlayListViewModel
import com.yenaly.han1meviewer.util.clip.copyTextToClipboard

@Composable
fun MyPlaylistRouteScreen(
    onBack: () -> Unit,
    onNavigateToVideo: (String) -> Unit,
) {
    val viewModel: MyPlayListViewModel = hiltViewModel()
    val copied = stringResource(R.string.copy_to_clipboard)
    PlaylistScreen(
        viewModel = viewModel,
        navigateBack = onBack,
        onClickItem = onNavigateToVideo,
        onLongClickItem = { videoCode, title ->
            copyTextToClipboard(getHanimeShareText(title, videoCode))
            GlobalToasts.show(copied, level = GlobalToasts.ToastLevel.INFO)
        },
    )
}
