package com.yenaly.han1meviewer.app

import android.content.Context
import com.yenaly.han1meviewer.base.BaseInitializer
import com.yenaly.han1meviewer.logic.prefs.AppDataStore

/**
 * 应用启动初始化器：保存全局 Application Context，并启动 DataStore 预加载（非阻塞）。
 * androidx.startup 的 InitializationProvider 在 Application.attach 之后、onCreate 之前运行，
 * 此时 getApplicationContext() 可靠；不要把预加载提前到 attachBaseContext——那里拿到的 Application 尚未 attach。
 */
class HInitializer : BaseInitializer() {

    override fun create(context: Context) {
        super.create(context)
        AppDataStore.init(context)
    }
}