package com.yenaly.han1meviewer.util.ext

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.core.net.toUri
import androidx.core.util.TypedValueCompat

/**
 * 全局 Application Context，由 [com.yenaly.han1meviewer.base.BaseInitializer] 初始化。
 */
lateinit var applicationContext: Context
    internal set

/**
 * 全局 Application 实例。
 */
val application: Application
    get() = applicationContext as Application

/**
 * 将 dp 数值转换为对应的像素值。
 */
val Number.dp: Int
    get() {
        val px = TypedValueCompat.dpToPx(toFloat(), applicationContext.resources.displayMetrics)
        return (if (px >= 0) px + 0.5f else px - 0.5f).toInt()
    }

/**
 * 应用可用屏幕宽度，单位像素。
 */
val appScreenWidth: Int
    get() = applicationContext.resources.displayMetrics.widthPixels

/**
 * 应用可用屏幕高度，单位像素。
 */
val appScreenHeight: Int
    get() = applicationContext.resources.displayMetrics.heightPixels

/**
 * 系统状态栏高度，单位像素。
 */
@get:SuppressLint("DiscouragedApi", "InternalInsetResource")
val statusBarHeight: Int
    get() {
        val resources = applicationContext.resources
        val resourceId = resources.getIdentifier("status_bar_height", "dimen", "android")
        return resources.getDimensionPixelSize(resourceId)
    }

/**
 * 系统导航栏高度，单位像素。
 */
@get:SuppressLint("DiscouragedApi", "InternalInsetResource")
val navBarHeight: Int
    get() {
        val resources = applicationContext.resources
        val resourceId = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        return resources.getDimensionPixelSize(resourceId)
    }

/**
 * 从 Context 链中查找指定类型的 Activity，找不到时返回 null。
 */
inline fun <reified T : Activity> Context.findActivityOrNull(): T? {
    var context = this
    while (context is ContextWrapper) {
        if (context is T) {
            return context
        }
        context = context.baseContext
    }
    return null
}

/**
 * 使用外部浏览器打开指定链接。
 *
 * 本应用自己也声明了 hanime1.me 等域名的深度链接：用户一旦在系统里允许"打开支持的链接"，
 * 普通的 ACTION_VIEW 会被交回本应用（singleTask 的 MainActivity 收到 onNewIntent 后导航到同一页面，
 * 看起来像没反应）。因此用 selector 把候选限定为真正的浏览器（声明了 CATEGORY_APP_BROWSER 的应用），
 * 没有浏览器可用时再回退到普通 intent 交给系统处理。
 */
infix fun Context.browse(uri: String) {
    val view = Intent(Intent.ACTION_VIEW, uri.toUri()).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK
    }
    val browserOnly = Intent(view).apply {
        selector = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER)
    }
    try {
        startActivity(browserOnly)
    } catch (_: ActivityNotFoundException) {
        startActivity(view)
    }
}
