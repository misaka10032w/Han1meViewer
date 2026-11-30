package com.yenaly.han1meviewer.di

import android.content.Context
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.logic.prefs.AppSettingsStore
import com.yenaly.han1meviewer.logic.prefs.SessionStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Singleton

/** 进程级协程作用域，给单例对象（如 AppSession）用；随进程结束，不需要取消。 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // init 幂等；正常路径 HInitializer 已在 Application.onCreate 之前完成
    @Provides
    @Singleton
    fun provideSettingsStore(@ApplicationContext context: Context): AppSettingsStore {
        AppDataStore.init(context)
        return AppDataStore.settings
    }

    @Provides
    @Singleton
    fun provideSessionStore(@ApplicationContext context: Context): SessionStore {
        AppDataStore.init(context)
        return AppDataStore.session
    }
}
