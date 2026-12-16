package com.zeusvault

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.zeusvault.core.data.RecordDraft
import com.zeusvault.core.session.AppContainer
import com.zeusvault.core.session.UnlockResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Data survives the process being killed. Run in two separate instrumentation runs with a
 * force-stop between them (a fresh process each time):
 *   am instrument -e zv.persist seed   ... ; am force-stop com.zeusvault ; am instrument -e zv.persist verify ...
 * In a normal test run both steps are skipped.
 */
@RunWith(AndroidJUnit4::class)
class PersistenceTest {
    private val app: AppContainer get() = ApplicationProvider.getApplicationContext<ZeusApp>().container
    private fun step() = InstrumentationRegistry.getArguments().getString("zv.persist")

    @Test fun seed(): Unit = runBlocking {
        assumeTrue(step() == "seed")
        app.wipeEverything()
        app.settings.update { it.copy(showcaseSeen = true, permissionsAsked = true) }
        app.setUp(mapOf("first_name" to "Ravi", "last_name" to "Shah", "mobile1" to "9825012345"), "2580", null)
        val s = app.session.value!!
        val id = s.records.save(RecordDraft(typeId = "login", fields = mapOf("name" to "Example Bank", "username" to "ravi01"), secrets = mapOf("password" to "t7#Kq2v!")))
        s.records.save(RecordDraft(typeId = "login", fields = mapOf("name" to "Edited later", "username" to "x"), secrets = emptyMap()))
        s.records.save(RecordDraft(id = id, typeId = "login", fields = mapOf("name" to "Example Bank (edited)", "username" to "ravi01"), secrets = emptyMap()))
        val gone = s.records.all().first().first { it.title == "Edited later" }.id
        s.records.delete(gone)
        s.expenses.addManual(BigDecimal("1505"), "Blinkit", "Groceries", "CASH", LocalDate.now(), null, "DEBIT", null)
        s.files.write("persist_check", "attachment bytes".toByteArray())
    }

    @Test fun verify(): Unit = runBlocking {
        assumeTrue(step() == "verify")
        // A new process: the key lives only in memory, so the vault starts locked.
        assertNull(app.session.value)
        assertEquals(UnlockResult.Ok, app.unlockWithPin("2580"))
        val s = app.session.value!!
        val titles = s.records.all().first().map { it.title }
        assertTrue("records: $titles", "Example Bank (edited)" in titles)
        assertTrue("deleted record came back: $titles", "Edited later" !in titles)
        assertEquals(1, s.db.expenses().allOnce().size)
        assertEquals("attachment bytes", String(s.files.open("persist_check").readBytes()))
        app.wipeEverything()
    }
}
