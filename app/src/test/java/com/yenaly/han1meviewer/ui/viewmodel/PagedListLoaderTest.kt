package com.yenaly.han1meviewer.ui.viewmodel

import com.yenaly.han1meviewer.logic.state.PageState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PagedListLoaderTest {

    private data class Payload(
        val items: List<String>,
        val hasMore: Boolean,
        val totalPages: Int,
    )

    private fun merge(cached: Payload?, incoming: Payload) = PagedListLoader.Merged(
        payload = incoming.copy(items = cached?.items.orEmpty() + incoming.items),
        hasMore = incoming.hasMore,
        totalPages = incoming.totalPages,
        pageAddedItems = incoming.items.isNotEmpty(),
    )

    @Test
    fun `a single non-empty final page is reported as page one`() = runBlocking {
        val loader = PagedListLoader(
            scope = this,
            fetch = {
                flowOf(
                    PageState.Success(
                        Payload(
                            listOf("a"),
                            hasMore = false,
                            totalPages = 1
                        )
                    )
                )
            },
            merge = ::merge,
            onUserRefreshFinished = {},
        )

        loader.refresh(keepCache = false)
        val state = loader.state.first { it is PageState.Success } as PageState.Success

        assertEquals(1, state.info.page)
        assertEquals(1, state.info.totalPages)
        assertFalse(state.info.hasMore)
    }

    @Test
    fun `a non-empty last page keeps its real page number`() = runBlocking {
        val pages = mapOf(
            1 to Payload(listOf("a"), hasMore = true, totalPages = 3),
            2 to Payload(listOf("b"), hasMore = true, totalPages = 3),
            3 to Payload(listOf("c"), hasMore = false, totalPages = 3),
        )
        val loader = PagedListLoader(
            scope = this,
            fetch = { page -> flowOf(PageState.Success(pages.getValue(page))) },
            merge = ::merge,
            onUserRefreshFinished = {},
        )

        loader.refresh(keepCache = false)
        val first = loader.state.first { it is PageState.Success } as PageState.Success
        assertEquals(1, first.info.page)

        loader.loadMore()
        val second = loader.state.first {
            it is PageState.Success && it.info.items.items.size == 2 && !it.isNextPageLoading
        } as PageState.Success
        assertEquals(2, second.info.page)
        assertTrue(second.info.hasMore)

        loader.loadMore()
        val third = loader.state.first {
            it is PageState.Success && it.info.items.items.size == 3 && !it.isNextPageLoading
        } as PageState.Success
        assertEquals(3, third.info.page)
        assertEquals(3, third.info.totalPages)
        assertFalse(third.info.hasMore)
        assertEquals(listOf("a", "b", "c"), third.info.items.items)
    }

    @Test
    fun `an out-of-range empty trailing page does not increase loaded page count`() = runBlocking {
        val loader = PagedListLoader(
            scope = this,
            fetch = { page ->
                if (page == 1) {
                    flowOf(PageState.Success(Payload(listOf("a"), hasMore = true, totalPages = 2)))
                } else {
                    flowOf(PageState.Empty)
                }
            },
            merge = ::merge,
            onUserRefreshFinished = {},
        )

        loader.refresh(keepCache = false)
        loader.state.first { it is PageState.Success }
        loader.loadMore()
        val last = loader.state.first {
            it is PageState.Success && !it.info.hasMore && !it.isNextPageLoading
        } as PageState.Success

        assertEquals(1, last.info.page)
        assertFalse(last.info.hasMore)
        assertEquals(listOf("a"), last.info.items.items)
    }

    @Test
    fun `a successful empty trailing page does not increase loaded page count`() = runBlocking {
        val pages = mapOf(
            1 to Payload(listOf("a"), hasMore = true, totalPages = 2),
            // 旧版 myList / playlist 接口越界时并不是 PageState.Empty，而是成功返回空列表。
            2 to Payload(emptyList(), hasMore = false, totalPages = 2),
        )
        val loader = PagedListLoader(
            scope = this,
            fetch = { page -> flowOf(PageState.Success(pages.getValue(page))) },
            merge = ::merge,
            onUserRefreshFinished = {},
        )

        loader.refresh(keepCache = false)
        loader.state.first { it is PageState.Success }
        loader.loadMore()
        val last = loader.state.first {
            it is PageState.Success && !it.info.hasMore && !it.isNextPageLoading
        } as PageState.Success

        assertEquals(1, last.info.page)
        assertEquals(2, last.info.totalPages)
        assertFalse(last.info.hasMore)
        assertEquals(listOf("a"), last.info.items.items)
    }
}
