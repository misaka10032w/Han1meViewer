package com.yenaly.han1meviewer.ui.activity

import android.Manifest
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.base.BaseFragmentActivity
import com.yenaly.han1meviewer.base.PermissionRequester
import com.yenaly.han1meviewer.constant.FirebaseConstants
import com.yenaly.han1meviewer.logic.network.SiteRotationMonitor
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.session.AppSession
import com.yenaly.han1meviewer.logic.session.NotificationCenter
import com.yenaly.han1meviewer.logic.session.logout
import com.yenaly.han1meviewer.logic.session.logoutAndPersist
import com.yenaly.han1meviewer.ui.component.feedback.ActionPrompts
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.home.viewmodel.HomePageViewModel
import com.yenaly.han1meviewer.ui.main.MainActivityContent
import com.yenaly.han1meviewer.ui.navigation.VideoRoute
import com.yenaly.han1meviewer.ui.player.VideoPageHost
import com.yenaly.han1meviewer.util.analytics.HAnalytics
import com.yenaly.han1meviewer.util.clip.ClipboardVideoLinkGuard
import com.yenaly.han1meviewer.util.ext.ActivityManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * @project Hanime1
 * @author Yenaly Liew
 * @time 2022/06/08 008 17:35
 */
@AndroidEntryPoint
class MainActivity : BaseFragmentActivity(), PermissionRequester {

    @Inject
    lateinit var appSession: AppSession

    @Inject
    lateinit var notificationCenter: NotificationCenter

    val viewModel by viewModels<HomePageViewModel>()

    lateinit var navigator: com.yenaly.han1meviewer.ui.navigation.Navigator
    private var showAuthGuard by mutableStateOf(true)
    private val pendingNavigationRequests = MutableSharedFlow<Intent>(extraBufferCapacity = 1)
    private var currentVideoHost: VideoPageHost? = null
    private var pendingClipboardCheck = false

    var showSiteSwitchConfirm by mutableStateOf(false)
        private set
    var showLogoutConfirm by mutableStateOf(false)
        private set
    private var logoutCloseCurrentPage = false

    /** 检测到站点域名轮换时的新站点地址，非空即弹确认框；见 [SiteRotationMonitor]。 */
    var rotatedSite by mutableStateOf<String?>(null)
        private set

    companion object {
        private const val REQUEST_WRITE_EXTERNAL_STORAGE = 1234
        const val ACTION_TOGGLE_PLAY = "com.yenaly.han1meviewer.ACTION_TOGGLE_PLAY"
    }

    // 登錄完了後讓activity刷新主頁
    private val loginDataLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                viewModel.getHomePage()
            }
        }
    private var hasAuthenticated = false
    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            Log.i("pipmode", "✅ onReceive called with action: ${intent?.action}")
            when (intent?.action) {
                ACTION_TOGGLE_PLAY -> {
                    Log.i("pipmode", "🎬 ACTION_TOGGLE_PLAY triggered")
                    togglePlayPause()
                }
            }
        }
    }

    private fun initData() {
        setContent {
            MainActivityContent(
                activity = this,
                viewModel = viewModel,
                pendingNavigationRequests = pendingNavigationRequests,
                showAuthGuard = showAuthGuard,
                onLogoutClick = { requestLogout(false) },
                onRequireLogin = { gotoLoginActivity() },
                onSwitchSiteClick = { requestSiteSwitch() },
                onNavigateControllerReady = { navigator = it },
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            installSplashScreen().apply {
                // 设置快照就绪前留在系统开屏，避免首帧闪默认主题
                setKeepOnScreenCondition { !hasAuthenticated || !AppDataStore.isReady }
            }
        }
        super.onCreate(savedInstanceState)

        val useLock = Preferences.useLockScreen

        if (useLock && isDeviceSecureCompat(this)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                authenticate(
                    this,
                    onSuccess = {
                        hasAuthenticated = true
                        showAuthGuard = false
                        initData()
                    },
                    onFailed = {
                        finish()
                    }
                )
            } else {
                // Android 7~8，不支持 BiometricPrompt
                GlobalToasts.show(
                    getString(R.string.not_compact_lock_screen),
                    level = GlobalToasts.ToastLevel.WARNING
                )
                hasAuthenticated = true
                showAuthGuard = false
                initData()
            }
        } else {
            hasAuthenticated = true
            showAuthGuard = false
            initData()
        }
        val launchIntent = intent
        observeSiteRotation()
        lifecycleScope.launch {
            pendingNavigationRequests.subscriptionCount.first { it > 0 }
            pendingNavigationRequests.emit(launchIntent)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingNavigationRequests.tryEmit(intent)
    }

    private fun isDeviceSecureCompat(context: Context): Boolean {
        val km = context.getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        return km.isDeviceSecure
    }

    private fun authenticate(
        activity: FragmentActivity,
        onSuccess: () -> Unit,
        onFailed: () -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val biometricPrompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationFailed() {
                    // 指纹被识别但不匹配（单次）
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    // 取消、锁定、连续失败后触发
                    onFailed()
                }
            }
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.auth_request))
            .setSubtitle(getString(R.string.unlock_method))
            .setDescription(getString(R.string.unlock_desc))
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()

        biometricPrompt.authenticate(promptInfo)
    }

    override fun onStart() {
        super.onStart()
        registerPipReceiver()
        pendingClipboardCheck = true
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Android 10+ 只有在窗口获得焦点时才能读取剪贴板。
        // 每次回到应用只检查一次，避免弹窗等焦点变化导致重复读取。
        if (hasFocus && pendingClipboardCheck) {
            pendingClipboardCheck = false
            ClipboardVideoLinkGuard.findNewVideoCode()?.let(::showClipboardLinkPrompt)
        }
    }

    private fun registerPipReceiver() {
        val filter = IntentFilter().apply {
            addAction(ACTION_TOGGLE_PLAY)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(pipActionReceiver, filter, RECEIVER_NOT_EXPORTED)
            Log.i("pipmode", "✅ registerReceiver with RECEIVER_NOT_EXPORTED")
        } else {
            @SuppressLint("UnspecifiedRegisterReceiverFlag")
            registerReceiver(pipActionReceiver, filter)
            Log.i("pipmode", "✅ registerReceiver (legacy)")
        }
    }

    override fun onStop() {
        super.onStop()
        unregisterReceiver(pipActionReceiver)
    }

    /** 剪贴板里出现新的影片链接时，用带操作的底部提示询问是否打开。 */
    private fun showClipboardLinkPrompt(videoCode: String) {
        ActionPrompts.show(
            message = getString(R.string.detect_ha1_related_link_in_clipboard),
            actionLabel = getString(R.string.enter),
        ) {
            // 剪贴板链接跳转埋点
            HAnalytics.logEvent(
                FirebaseConstants.EVENT_CLIPBOARD_LINK_OPEN,
                FirebaseConstants.PARAM_VIDEO_CODE to videoCode,
            )
            navigateToVideoDetail(videoCode)
        }
    }

    fun requestSiteSwitch() {
        showSiteSwitchConfirm = true
    }

    fun dismissSiteSwitch() {
        showSiteSwitchConfirm = false
    }

    fun switchSite(targetUrl: String) {
        showSiteSwitchConfirm = false
        // 与官方域名比较：启用自定义镜像站时 baseUrl 是镜像地址，与切换列表里的域名永远不相等
        if (targetUrl == Preferences.domainName) return
        // 站点切换埋点
        HAnalytics.logEvent(
            FirebaseConstants.EVENT_SITE_SWITCH,
            FirebaseConstants.PARAM_FROM_URL to Preferences.domainName,
            FirebaseConstants.PARAM_TO_URL to targetUrl,
        )
        // 等设置落盘后再重启进程，否则新域名可能来不及保存
        lifecycleScope.launch {
            AppDataStore.settings.update {
                it.copy(
                    network = it.network.copy(
                        selectedBaseUrl = targetUrl,
                        domainName = targetUrl
                    )
                )
            }
            Handler(Looper.getMainLooper()).postDelayed({
                ActivityManager.restart(killProcess = true)
            }, 500)
        }
    }

    fun gotoLoginActivity() {
        val intent = Intent(this, LoginActivity::class.java)
        loginDataLauncher.launch(intent)
    }

    /** 站点域名探测轮换，部分站点会302跳转到最新的域名 */
    private fun observeSiteRotation() {
        lifecycleScope.launch {
            SiteRotationMonitor.proposedSite.collect { rotatedSite = it }
        }
    }

    fun dismissSiteRotation() = SiteRotationMonitor.dismiss()

    /**
     * 确认更换到轮换后的新域名：写入设置并登出（登录态绑在旧域名的 cookie 上，换域名后无法延续），
     * 再重启进程让新地址生效。与 [switchSite] 一样须等设置落盘后再重启，否则新域名可能来不及保存。
     */
    fun confirmSiteRotation() {
        val newSite = rotatedSite ?: return
        SiteRotationMonitor.dismiss()
        HAnalytics.logEvent(
            FirebaseConstants.EVENT_SITE_SWITCH,
            FirebaseConstants.PARAM_FROM_URL to Preferences.baseUrl,
            FirebaseConstants.PARAM_TO_URL to newSite,
        )
        lifecycleScope.launch {
            AppDataStore.settings.update { s ->
                s.copy(
                    network = s.network.let { n ->
                        // 启用自定义镜像站时生效地址是 customMirrorSite（baseUrl 由它算出），只改它
                        if (n.useCustomMirrorSite) n.copy(customMirrorSite = newSite)
                        else n.copy(domainName = newSite, selectedBaseUrl = newSite)
                    }
                )
            }
            logoutAndPersist()
            Handler(Looper.getMainLooper()).postDelayed({
                ActivityManager.restart(killProcess = true)
            }, 500)
        }
    }

    fun requestLogout(closeCurrentPageOnConfirm: Boolean) {
        logoutCloseCurrentPage = closeCurrentPageOnConfirm
        showLogoutConfirm = true
    }

    fun dismissLogoutConfirm() {
        showLogoutConfirm = false
    }

    fun confirmLogout() {
        showLogoutConfirm = false
        // 登出埋点
        HAnalytics.logEvent(FirebaseConstants.EVENT_LOGOUT)
        if (logoutCloseCurrentPage) {
            navigator.goBack()
        }
        logoutWithRefresh()
    }

    fun logoutWithRefresh() {
        logout()
        viewModel.getHomePage()
    }

    fun navigateToVideoDetail(videoCode: String, fileUri: String? = null) {
        // 走节流 + 去重的安全导航：连点系列列表会叠加压栈并制造多页并存窗口
        navigator.navigateSafely(VideoRoute(videoCode, fileUri))
    }

    fun registerCurrentVideoHost(host: VideoPageHost?) {
        currentVideoHost = host
    }

    /** 条件注销视频页宿主：仅当 [host] 仍是当前注册者时置空（转场中旧页先于新页销毁）。 */
    fun unregisterVideoHost(host: VideoPageHost) {
        if (currentVideoHost === host) {
            currentVideoHost = null
        }
    }

    private var onGranted: (() -> Unit)? = null
    private var onDenied: (() -> Unit)? = null
    private var onPermanentlyDenied: (() -> Unit)? = null
    override fun requestStoragePermission(
        onGranted: () -> Unit,
        onDenied: () -> Unit,
        onPermanentlyDenied: () -> Unit
    ) {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            val permission = Manifest.permission.WRITE_EXTERNAL_STORAGE
            if (ContextCompat.checkSelfPermission(
                    this,
                    permission
                ) == PackageManager.PERMISSION_GRANTED
            ) {
                onGranted()
            } else {
                this.onGranted = onGranted
                this.onDenied = onDenied
                this.onPermanentlyDenied = onPermanentlyDenied
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(permission),
                    REQUEST_WRITE_EXTERNAL_STORAGE
                )
            }
        } else {
            onGranted() // Android 10+ 不需要权限
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)

        if (requestCode == REQUEST_WRITE_EXTERNAL_STORAGE) {
            val permission = permissions.getOrNull(0)
            val grantResult = grantResults.getOrNull(0)

            if (permission == Manifest.permission.WRITE_EXTERNAL_STORAGE) {
                when {
                    grantResult == PackageManager.PERMISSION_GRANTED -> {
                        onGranted?.invoke()
                    }

                    shouldShowRequestPermissionRationale(permission) -> {
                        onDenied?.invoke()
                    }

                    else -> {
                        // 永久拒绝（勾选“不再询问”）
                        onPermanentlyDenied?.invoke()
                    }
                }
                // 清除引用，防止内存泄露
                onGranted = null
                onDenied = null
                onPermanentlyDenied = null
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val currentFragment = currentVideoHost
        val allowPip = Preferences.allowPipMode

        Log.i("pipmode", "enter pip mode?\n$currentFragment\nallowpip:$allowPip\n")

        if (currentFragment?.shouldEnterPip() == true && allowPip) {
            Log.i("pipmode", "enter pip mode")
            currentFragment.enterPipMode()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)

        val currentFragment = currentVideoHost

        currentFragment?.onPipModeChanged(isInPictureInPictureMode)
    }

    fun togglePlayPause() {
        currentVideoHost?.togglePlayPause()
    }
}
