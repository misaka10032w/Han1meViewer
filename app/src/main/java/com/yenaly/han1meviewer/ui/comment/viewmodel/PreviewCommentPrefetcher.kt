package com.yenaly.han1meviewer.ui.comment.viewmodel

import android.util.Log
import androidx.annotation.IntDef
import com.yenaly.han1meviewer.logic.model.VideoComments

/**
 * 连通预览页与预览评论页的评论预取器。
 */
class PreviewCommentPrefetcher private constructor(
    private val commentViewModel: CommentViewModel
) {

    @IntDef(flag = true, value = [Scope.PREVIEW_ACTIVITY, Scope.PREVIEW_COMMENT_ACTIVITY])
    annotation class Scope {
        companion object {
            const val PREVIEW_ACTIVITY = 1
            const val PREVIEW_COMMENT_ACTIVITY = 1 shl 1
        }
    }

    companion object {
        private const val TAG = "PreviewCommentPrefetcher"

        private var prefetcher: PreviewCommentPrefetcher? = null

        fun here(viewModel: CommentViewModel): PreviewCommentPrefetcher {
            return prefetcher ?: PreviewCommentPrefetcher(viewModel).also { prefetcher = it }
        }

        fun bye(@Scope scope: Int) {
            prefetcher?.also {
                it.activityMask = it.activityMask and scope.inv()
                if (it.activityMask == 0) {
                    prefetcher = null
                    Log.i(TAG, "bye executed successfully")
                } else {
                    if (it.activityMask and Scope.PREVIEW_ACTIVITY != 0) {
                        Log.i(
                            TAG, "bye executed failed: " +
                                    "prefetcher is still alive cuz of PreviewActivity"
                        )
                    }
                    if (it.activityMask and Scope.PREVIEW_COMMENT_ACTIVITY != 0) {
                        Log.i(
                            TAG, "bye executed failed: " +
                                    "prefetcher is still alive cuz of PreviewCommentActivity"
                        )
                    }
                }
            }
        }
    }

    private var activityMask = 0

    fun tag(@Scope scope: Int) {
        activityMask = activityMask or scope
    }

    /**
     * 预取评论。默认仅在目标月份尚未加载成功时拉取——预览页每次回到前台都会重新组合，
     * 若无条件刷新，从评论页返回时评论区会闪一次刷新态；只有用户主动重试才传 [force]。
     */
    fun fetch(type: String, code: String, force: Boolean = false) {
        if (force) {
            commentViewModel.getComment(type, code)
        } else {
            commentViewModel.getCommentIfNeeded(type, code)
        }
    }

    fun update(comments: List<VideoComments.VideoComment>) {
        commentViewModel.updateComments(comments)
    }
}