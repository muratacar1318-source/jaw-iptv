package com.tivimax.player.ui.vm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onStart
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

    @Test
    fun `dolu liste varken yazma kaynagi yeniden okutmaz`() = runBlocking {
        val table = MutableStateFlow(listOf(1))
        val writing = MutableStateFlow(false)
        val seen = mutableListOf<List<Int>>()
        var reads = 0
        val source = table.onStart { reads++ }
        val job = launch(Dispatchers.Unconfined) { source.holdWhile(writing).collect { seen.add(it) } }
        yield()
        assertEquals(1, reads)

        writing.value = true
        yield()
        table.value = listOf(1, 2)
        yield()
        assertEquals(1, reads)
        assertEquals(listOf(listOf(1)), seen)

        writing.value = false
        yield()
        assertEquals(2, reads)
        assertEquals(listOf(listOf(1), listOf(1, 2)), seen)
        job.cancel()
    }

    @Test
    fun `ilk yazmada liste okunmadi sayilir sonra bir kez okunur`() = runBlocking {
        val table = MutableStateFlow(emptyList<Int>())
        val writing = MutableStateFlow(true)
        val seen = mutableListOf<List<Int>?>()
        val job = launch(Dispatchers.Unconfined) { table.nullUntilRead(writing).collect { seen.add(it) } }
        yield()
        table.value = listOf(1)
        yield()
        assertEquals(listOf<List<Int>?>(null), seen)

        writing.value = false
        yield()
        assertEquals(listOf(null, listOf(1)), seen)

        // Elde dolu liste varken güncelleme: eski liste kalır, bitince tazelenir
        writing.value = true
        yield()
        table.value = listOf(1, 2)
        yield()
        assertEquals(listOf(null, listOf(1)), seen)
        writing.value = false
        yield()
        assertEquals(listOf(null, listOf(1), listOf(1, 2)), seen)
        job.cancel()
    }

    @Test
    fun `kayitli liste okunmadan yazma baslarsa liste bir kez okunur`() = runBlocking {
        val table = MutableStateFlow(listOf(1))
        val seen = mutableListOf<List<Int>?>()
        val job = launch(Dispatchers.Unconfined) { table.nullUntilRead(MutableStateFlow(true)).collect { seen.add(it) } }
        yield()
        table.value = listOf(1, 2)
        yield()
        assertEquals(listOf(null, listOf(1)), seen)
        job.cancel()
    }

    @Test
    fun `gercekten bos liste bos olarak yayinlanir`() = runBlocking {
        val seen = mutableListOf<List<Int>?>()
        val job = launch(Dispatchers.Unconfined) {
            MutableStateFlow(emptyList<Int>()).nullUntilRead(MutableStateFlow(false)).collect { seen.add(it) }
        }
        yield()
        assertEquals(listOf<List<Int>?>(emptyList()), seen)
        job.cancel()
    }

    @Test
    fun `okuma hatasi akisi oldurmez veritabani degisince yeniden okunur`() = runBlocking {
        val database = MutableStateFlow<String?>("eski")
        val rows = flow {
            if (database.value == "eski") throw IllegalStateException("kapandı")
            emit(listOf(7))
            awaitCancellation()
        }
        val seen = mutableListOf<List<Int>>()
        val job = launch(Dispatchers.Unconfined) {
            rows.restartOnDatabaseChange(database) { emptyList() }.collect { seen.add(it) }
        }
        yield()
        assertEquals(listOf(emptyList<Int>()), seen)

        database.value = "yeni"
        yield()
        assertEquals(listOf(emptyList(), listOf(7)), seen)
        job.cancel()
    }

    @Test
    fun `liste bosaldiysa yazarken ilk dolu liste yine gecer`() = runBlocking {
        val table = MutableStateFlow(listOf(1))
        val writing = MutableStateFlow(false)
        val seen = mutableListOf<List<Int>>()
        val job = launch(Dispatchers.Unconfined) { table.holdWhile(writing).collect { seen.add(it) } }
        yield()
        table.value = emptyList()
        yield()
        writing.value = true
        yield()
        table.value = listOf(5)
        yield()
        table.value = listOf(5, 6)
        yield()
        assertEquals(listOf(5), seen.last())
        job.cancel()
    }
}
