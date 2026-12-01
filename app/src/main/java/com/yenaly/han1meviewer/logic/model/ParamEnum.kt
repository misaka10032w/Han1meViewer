package com.yenaly.han1meviewer.logic.model

import com.yenaly.han1meviewer.constant.EMPTY_STRING

enum class MyListType(val value: String) {
    FAV_VIDEO("likes"), // 喜欢的视频
    WATCH_LATER("saves"), // 稍后再看
    SUBSCRIPTION("SL")
}

enum class FavStatus(val value: String) {
    ADD_FAV(EMPTY_STRING),
    CANCEL_FAV("1")
}

enum class CommentPlace(val value: String) {
    COMMENT("comment"), // 主評論
    CHILD_COMMENT("reply") // 子評論
}