package com.vimalasriram.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * [LedgerStore] is plain java.io, so it runs on the JVM with no device or
 * emulator: `./gradlew test`.
 */
class LedgerStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun store() = LedgerStore(File(temp.root, "ledger"))

    @Test
    fun `unset key reads back as null`() {
        assertNull(store().read("budget"))
    }

    @Test
    fun `value round-trips verbatim`() {
        val json = """{"categories":{"Food":600.0},"total":3000.0}"""
        val s = store()
        s.write("budget", json)
        assertEquals(json, s.read("budget"))
    }

    @Test
    fun `write replaces the previous value rather than appending`() {
        val s = store()
        s.write("expenses", """[{"id":"a","amount":100}]""")
        s.write("expenses", """[]""")
        assertEquals("[]", s.read("expenses"))
    }

    @Test
    fun `keys are independent`() {
        val s = store()
        s.write("budget", "B")
        s.write("expenses", "E")
        assertEquals("B", s.read("budget"))
        assertEquals("E", s.read("expenses"))
    }

    @Test
    fun `data survives a new store over the same directory`() {
        val dir = File(temp.root, "ledger")
        LedgerStore(dir).write("budget", "kept")
        assertEquals("kept", LedgerStore(dir).read("budget"))
    }

    @Test
    fun `non-ascii notes survive the utf-8 round trip`() {
        val json = """[{"note":"Café — ₹250 · 日本"}]"""
        val s = store()
        s.write("expenses", json)
        assertEquals(json, s.read("expenses"))
    }

    @Test
    fun `a large ledger round-trips`() {
        val json = (1..5000).joinToString(",", "[", "]") {
            """{"id":"$it","date":"2026-08-05","category":"Food","amount":$it.50,"note":"entry $it"}"""
        }
        val s = store()
        s.write("expenses", json)
        assertEquals(json, s.read("expenses"))
    }

    @Test
    fun `write leaves no temp file behind`() {
        val dir = File(temp.root, "ledger")
        LedgerStore(dir).write("budget", "x")
        val leftovers = dir.listFiles()?.filter { it.name.endsWith(".tmp") }.orEmpty()
        assertTrue("temp files left: $leftovers", leftovers.isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `path traversal in a key is rejected`() {
        store().read("../../shared_prefs/secrets")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `separators in a key are rejected`() {
        store().write("a/b", "x")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `empty key is rejected`() {
        store().read("")
    }
}
