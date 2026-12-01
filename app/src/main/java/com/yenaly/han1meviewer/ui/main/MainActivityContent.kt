package com.yenaly.han1meviewer.ui.main

import android.content.Intent
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yenaly.han1meviewer.constant.FirebaseConstants
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.exception.CloudFlareBlockedException
import com.yenaly.han1meviewer.logic.model.github.Latest
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.logic.state.PageState
import com.yenaly.han1meviewer.ui.activity.MainActivity
import com.yenaly.han1meviewer.ui.component.feedback.ActionPromptHost
import com.yenaly.han1meviewer.ui.component.dialog.ChoiceDialog
import com.yenaly.han1meviewer.ui.component.dialog.ConfirmDialog
import com.yenaly.han1meviewer.ui.component.dialog.GlobalDialogHost
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToastHost
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.component.dialog.UpdateDialog
import com.yenaly.han1meviewer.ui.component.dialog.UsageNoticeDialog
import com.yenaly.han1meviewer.ui.navigation.Navigator
import com.yenaly.han1meviewer.ui.navigation.ContentLibraryRoute
import com.yenaly.han1meviewer.ui.navigation.HomeRoute
import com.yenaly.han1meviewer.ui.navigation.MainDestinationSpec
import com.yenaly.han1meviewer.ui.navigation.MainNavHost
import com.yenaly.han1meviewer.ui.navigation.ProfileRoute
import com.yenaly.han1meviewer.ui.navigation.SubscriptionRoute
import com.yenaly.han1meviewer.ui.navigation.handleMainIntent
import com.yenaly.han1meviewer.ui.navigation.navigateTopLevelDestination
import com.yenaly.han1meviewer.ui.navigation.rememberNavigationState
import com.yenaly.han1meviewer.ui.navigation.settings.buildDomainOptions
import com.yenaly.han1meviewer.ui.theme.HanimeTheme
import com.yenaly.han1meviewer.ui.home.viewmodel.HomePageViewModel
import com.yenaly.han1meviewer.util.analytics.HAnalytics
import com.yenaly.han1meviewer.logic.network.getUpdateIfExists
import com.yenaly.han1meviewer.logic.network.installApkPackage
import com.yenaly.han1meviewer.util.net.requestPostNotificationPermission
import com.yenaly.han1meviewer.worker.HUpdateWorker
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalTime::class)
@Composable
fun MainActivityContent(
    activity: MainActivity,
    viewModel: HomePageViewModel,
    pendingNavigationRequests: Flow<Intent>,
    showAuthGuard: Boolean,
    onLogoutClick: () -> Unit,
    onRequireLogin: () -> Unit,
    onSwitchSiteClick: () -> Unit,
    onNavigateControllerReady: (Navigator) -> Unit,
) {
    HanimeTheme {
        val windowBackground = MaterialTheme.colorScheme.background
        LaunchedEffect(windowBackground) {
            activity.window.setBackgroundDrawable(windowBackground.toArgb().toDrawable())
        }
        val navigationState = rememberNavigationState(
            topLevelRoutes = setOf(
                HomeRoute,
                SubscriptionRoute,
                ContentLibraryRoute,
                ProfileRoute,
            )
        )
        val appNavigator = remember { Navigator(navigationState) }
        LaunchedEffect(appNavigator) {
            onNavigateControllerReady(appNavigator)
        }
        val scope = rememberCoroutineScope()
        var currentMainDestination by remember { mutableStateOf(MainDestinationSpec.Home) }
        var pendingUpdate by remember { mutableStateOf<Latest?>(null) }
        var usageNoticeVisible by remember { mutableStateOf(!Preferences.usageNoticeAccepted) }
        val updateDownloadBackground = stringResource(R.string.update_download_background)

        val homeState by viewModel.homePageFlow.collectAsStateWithLifecycle()
        val isLoggedIn by AppDataStore.session.isLoggedIn.collectAsStateWithLifecycle()
        val headerAvatarUrl = if (isLoggedIn) {
            (homeState as? PageState.Success)?.info?.page?.avatarUrl
        } else {
            null
        }
        val headerUsername = if (isLoggedIn) {
            (homeState as? PageState.Success)?.info?.page?.username
        } else {
            null
        }
        val selectedTopLevelDestination = currentMainDestination.topLevelDestination

        LaunchedEffect(Unit) {
            pendingNavigationRequests.collect { intent ->
                appNavigator.handleMainIntent(intent)
            }
        }
        LaunchedEffect(Unit) {
            activity.appSession.pendingUpdateDialog.collect { latest ->
                AppDataStore.settings.update {
                    it.copy(update = it.update.copy(lastPopupTime = Clock.System.now().epochSeconds))
                }
                pendingUpdate = latest
            }
        }
        LaunchedEffect(viewModel) {
            viewModel.sessionExpiredMessage.collect { event ->
                if (event.message != null) {
                    GlobalToasts.show(event.message, level = GlobalToasts.ToastLevel.WARNING)
                } else {
                    GlobalToasts.show(activity.getString(event.fallbackResId), level = GlobalToasts.ToastLevel.WARNING)
                }
            }
        }
        LaunchedEffect(homeState) {
            if (homeState is PageState.Error) {
                val throwable = (homeState as PageState.Error).throwable
                if (throwable is CloudFlareBlockedException) {
                    Log.e("error", "被屏蔽时的处理")
                    // 首页内容被 Cloudflare 屏蔽埋点
                    HAnalytics.logEvent(FirebaseConstants.EVENT_CLOUDFLARE_BLOCKED)
                }
            }
        }
        MainActivityScaffold(
            selectedDestination = selectedTopLevelDestination,
            showNavigationSuite = currentMainDestination.showNavigationSuite,
            onDestinationSelected = { destination ->
                appNavigator.navigateTopLevelDestination(
                    destination = destination,
                    isLoggedIn = isLoggedIn,
                    onRequireLogin = onRequireLogin,
                )
            },
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                MainNavHost(
                    activity = activity,
                    navigator = appNavigator,
                    navigationState = navigationState,
                    isLoggedIn = isLoggedIn,
                    avatarUrl = headerAvatarUrl,
                    username = headerUsername,
                    currentSite = Preferences.baseUrl,
                    onRequireLogin = onRequireLogin,
                    onSwitchSiteClick = onSwitchSiteClick,
                    onLogoutClick = onLogoutClick,
                    onDestinationChanged = { destination ->
                        currentMainDestination = destination
                    },
                )
                if (showAuthGuard) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.55f)),
                    )
                }

                pendingUpdate?.let { latest ->
                    UpdateDialog(
                        latest = latest,
                        onDismiss = { pendingUpdate = null },
                        onConfirm = {
                            pendingUpdate = null
                            // 用户确认更新埋点（记录目标版本）
                            HAnalytics.logEvent(
                                FirebaseConstants.EVENT_UPDATE_CONFIRM,
                                FirebaseConstants.PARAM_METHOD to latest.version,
                            )
                            scope.launch {
                                val file = activity.getUpdateIfExists(latest)
                                if (file != null) {
                                    activity.installApkPackage(file)
                                } else {
                                    if (activity.requestPostNotificationPermission()) {
                                        HUpdateWorker.enqueue(activity.applicationContext, latest)
                                        GlobalToasts.show(updateDownloadBackground, level = GlobalToasts.ToastLevel.INFO)
                                    }
                                }
                            }
                        },
                    )
                }
                UsageNoticeDialog(
                    visible = usageNoticeVisible,
                    onAccepted = {
                        AppDataStore.settings.set { it.copy(misc = it.misc.copy(usageNoticeAccepted = true)) }
                        usageNoticeVisible = false
                    },
                    onDeclined = { activity.finish() },
                )
            }
        }

        if (activity.showSiteSwitchConfirm) {
            ChoiceDialog(
                title = stringResource(R.string.confirm_switch_site),
                options = buildDomainOptions(activity),
                selectedValue = Preferences.baseUrl,
                onDismiss = { activity.dismissSiteSwitch() },
                onSelect = { targetUrl -> activity.switchSite(targetUrl) },
            )
        }

        if (activity.showLogoutConfirm) {
            ConfirmDialog(
                visible = true,
                title = stringResource(R.string.sure_to_logout),
                message = null,
                confirmText = stringResource(R.string.sure),
                dismissText = stringResource(R.string.no),
                onConfirm = { activity.confirmLogout() },
                onDismiss = { activity.dismissLogoutConfirm() },
            )
        }

        GlobalDialogHost()
        GlobalToastHost()
        ActionPromptHost()
    }
}
