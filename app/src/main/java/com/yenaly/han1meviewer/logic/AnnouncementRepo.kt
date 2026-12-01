package com.yenaly.han1meviewer.logic

import android.util.Log
import com.google.firebase.database.FirebaseDatabase
import com.yenaly.han1meviewer.constant.FIREBASE_REALTIME_DATABASE
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.model.Announcement
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * 首页公告：读取 Firebase Realtime Database 的 announcements 节点。
 * 用户关闭公告后 24 小时内不再返回内容。
 */
object AnnouncementRepo {

    private const val DISMISS_COOLDOWN_MILLIS = 24 * 60 * 60 * 1000L

    private val database by lazy { FirebaseDatabase.getInstance(FIREBASE_REALTIME_DATABASE) }

    /** 当前应展示的有效公告，按优先级排序；冷却期内或读取失败时为空列表。 */
    suspend fun fetchActiveAnnouncements(): List<Announcement> {
        val dismissedAt = Preferences.announcementDismissTime
        if (System.currentTimeMillis() - dismissedAt < DISMISS_COOLDOWN_MILLIS) return emptyList()

        return suspendCancellableCoroutine { continuation ->
            database.getReference("announcements").get()
                .addOnSuccessListener { snapshot ->
                    val list = if (snapshot.exists()) {
                        snapshot.children.mapNotNull { it.getValue(Announcement::class.java) }
                            .filter { it.isActive }
                            .sortedBy { it.priority }
                    } else {
                        emptyList()
                    }
                    if (continuation.isActive) continuation.resume(list)
                }
                .addOnFailureListener { e ->
                    Log.e("Announcement", "读取失败: ${e.message}")
                    if (continuation.isActive) continuation.resume(emptyList())
                }
        }
    }
}
