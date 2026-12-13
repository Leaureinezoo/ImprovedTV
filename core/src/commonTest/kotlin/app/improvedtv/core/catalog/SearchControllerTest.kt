package app.improvedtv.core.catalog

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SearchControllerTest {
    private fun hit(name: String) = SearchHit(CatalogKind.LIVE, 1, name, null)

    private fun TestScope.controller(scope: CoroutineScope, search: suspend (String) -> List<SearchHit>) =
        SearchController(scope, search, debounceMs = 200, searchDispatcher = UnconfinedTestDispatcher(testScheduler))

    @Test
    fun typingQuicklySearchesOnce() = runTest {
        val calls = mutableListOf<String>()
        val c = controller(backgroundScope) { calls += it; emptyList() }
        c.onQueryChanged("t"); advanceTimeBy(50)
        c.onQueryChanged("tf"); advanceTimeBy(50)
        c.onQueryChanged("tf1"); advanceTimeBy(250)
        assertEquals(listOf("tf1"), calls)
    }

    @Test
    fun newQueryCancelsSlowSearch() = runTest {
        val c = controller(backgroundScope) { q -> if (q == "a") delay(10_000); listOf(hit(q)) }
        c.onQueryChanged("a"); advanceTimeBy(300)
        c.onQueryChanged("b"); advanceTimeBy(300)
        assertEquals(listOf("b"), c.results.value.map { it.name })
    }

    @Test
    fun blankQueryClearsWithoutSearching() = runTest {
        var called = false
        val c = controller(backgroundScope) { called = true; emptyList() }
        c.onQueryChanged("  "); advanceTimeBy(300)
        assertFalse(called)
        assertTrue(c.results.value.isEmpty())
    }
}
