package me.kavishdevar.librepods

import java.io.IOException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import me.kavishdevar.librepods.repository.saveChanges
import org.junit.Assert.assertEquals
import org.junit.Test

class SaveChangesTest {
    @Test
    fun `only changes are saved`() = runBlocking {
        val saved = mutableListOf<Int>()
        val value = MutableStateFlow(1)
        val job = launch(start = CoroutineStart.UNDISPATCHED) { value.saveChanges { saved += it } }
        repeat(5) { yield() }
        assertEquals(emptyList<Int>(), saved)

        value.value = 2
        repeat(5) { yield() }
        assertEquals(listOf(2), saved)
        job.cancel()
    }

    @Test
    fun `a full storage doesn't stop the next changes from being saved`() = runBlocking {
        val saved = mutableListOf<Int>()
        var isFull = true
        val value = MutableStateFlow(1)
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            value.saveChanges { if (isFull) throw IOException("no space left") else saved += it }
        }
        value.value = 2
        repeat(5) { yield() }
        assertEquals(emptyList<Int>(), saved)

        isFull = false
        value.value = 3
        repeat(5) { yield() }
        assertEquals(listOf(3), saved)
        job.cancel()
    }

    @Test
    fun `going back to what was there is also a change once the other one was tried`() = runBlocking {
        val tried = mutableListOf<Int>()
        val value = MutableStateFlow(1)
        val job = launch(start = CoroutineStart.UNDISPATCHED) { value.saveChanges { tried += it } }
        for (next in listOf(2, 1)) {
            value.value = next
            repeat(5) { yield() }
        }
        assertEquals(listOf(2, 1), tried)
        job.cancel()
    }
}
