package com.tivimax.player.ui.vm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncFlowsTest {
    @Test
    fun `yazarken yalniz ilk dolu liste gecer bitince bir kez tazelenir`() = runBlocking {
        val table = MutableStateFlow(emptyList<Int>())
        val writing = MutableStateFlow(true)
        val seen = mutableListOf<List<Int>>()
        val job = launch(Dispatchers.Unconfined) { table.holdWhile(writing).collect { seen.add(it) } }

        table.value = listOf(1)
        yield()
        table.value = listOf(1, 2)
        yield()
        table.value = listOf(1, 2, 3)
        yield()
        assertEquals(listOf(emptyList(), listOf(1)), seen)

        writing.value = false
        yield()
        assertEquals(listOf(1, 2, 3), seen.last())
        assertEquals(3, seen.size)

        table.value = listOf(9)
        yield()
        assertEquals(listOf(9), seen.last())
        job.cancel()
    }
}
