package com.yenaly.han1meviewer.base

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.yenaly.han1meviewer.logic.prefs.AppDataStore

/**
 * Compose 页面使用的 Activity 基类，统一处理语言切换与 edge-to-edge。
 */
open class BaseActivity : ComponentActivity() {

    /**
     * 设置界面样式。默认启用 edge-to-edge，子类可按需覆盖。
     */
    open fun setUiStyle() {
        enableEdgeToEdge()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setUiStyle()
        super.onCreate(savedInstanceState)
    }

    override fun attachBaseContext(newBase: Context) {
        // 先确保设置与登录态快照已就绪，再读语言/字体；否则首个组合会先看到默认值
        AppDataStore.ensureLoaded()
        super.attachBaseContext(AppLocale.wrap(newBase))
    }
}

/**
 * 需要 Fragment 能力的 Activity 基类，例如使用 BiometricPrompt 的页面。
 */
open class BaseFragmentActivity : AppCompatActivity() {

    /**
     * 设置界面样式。默认启用 edge-to-edge，子类可按需覆盖。
     */
    open fun setUiStyle() {
        enableEdgeToEdge()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setUiStyle()
        super.onCreate(savedInstanceState)
        // 把设置里的语言同步给 AppCompat/框架：API < 33 时 setApplicationLocales
        // 只保存静态状态，必须在 delegate 挂上后调用，否则系统语言变化会盖掉显式语言。
        AppLocale.syncApplicationLocales(this)
    }

    override fun attachBaseContext(newBase: Context) {
        AppDataStore.ensureLoaded()
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        AppLocale.syncDefaultLocale(newConfig)
        // 系统配置变更会把 Resources 重置回 attach 时的 override，运行时覆盖需重新套用；
        // 放在 super 之后，uiMode 才是 AppCompat 更新过的值。
        AppLocale.applyRuntimeConfiguration(this)
    }
}
