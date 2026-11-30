package com.yenaly.han1meviewer.logic.state

/**
 * 分页列表页的 [PageState.Success] 载荷。刷新 / 加载下一页的进度用 [PageState.Success] 的两个标记承载，
 * "没有下一页"用 [hasMore] 表达（换成 NoMoreData 会丢掉已加载的数据）。
 *
 * @param items 累计后的全部数据
 * @param page 已加载到的页码，从 1 开始；0 表示还没有任何数据
 * @param totalPages 服务端给的总页数，分页模式下用
 * @param hasMore 是否还有下一页
 */
data class PagedList<out T>(
    val items: T,
    val page: Int = 0,
    val totalPages: Int = 1,
    val hasMore: Boolean = true,
)

/** 有数据且正在下拉刷新 / 重新拉第一页。 */
val <T> PageState<PagedList<T>>.isPullRefreshing: Boolean
    get() = this is PageState.Success && isRefreshing

/** 有数据且正在加载下一页。 */
val <T> PageState<PagedList<T>>.isLoadingNextPage: Boolean
    get() = this is PageState.Success && isNextPageLoading

/** 有数据、还有下一页、且当前没有请求在飞。 */
val <T> PageState<PagedList<T>>.canLoadMore: Boolean
    get() = this is PageState.Success && info.hasMore && !isRefreshing && !isNextPageLoading

/** 有请求在进行中（刷新或加载下一页），用于防止重复发起。 */
val <T> PageState<PagedList<T>>.isBusy: Boolean
    get() = this is PageState.Success && (isRefreshing || isNextPageLoading)
