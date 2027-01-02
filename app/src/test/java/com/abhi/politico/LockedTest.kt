package com.abhi.politico

import com.abhi.politico.data.BadFile
import com.abhi.politico.data.BadSignature
import com.abhi.politico.data.Edition
import com.abhi.politico.data.Kind
import com.abhi.politico.data.Locked
import com.abhi.politico.data.ReaderCode
import com.abhi.politico.data.SAMPLE_CODE
import com.abhi.politico.data.SAMPLE_PUBLIC_KEY
import com.abhi.politico.data.Search
import com.abhi.politico.data.Step
import com.abhi.politico.data.Term
import com.abhi.politico.data.WrongCode
import com.abhi.politico.data.findTerms
import com.abhi.politico.data.niceDate
import com.abhi.politico.data.niceTime
import com.abhi.politico.data.safeUrl
import com.abhi.politico.data.stageLine
import com.abhi.politico.data.steps
import com.abhi.politico.ui.scaled
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.GZIPOutputStream

/** The sample files were locked by the daily run's own code (pack.py), so this proves the two sides agree. */
class LockedTest {
    private val signer = Locked.publicKey(SAMPLE_PUBLIC_KEY)
    private val key = ReaderCode.key(SAMPLE_CODE.replace("-", ""))
    private fun file(name: String) = File("src/debug/assets/$name").readBytes()
    private fun sample(): Edition = Locked.open(Locked.check(file("sample.bin"), signer), key)

    @Test fun opensWhatTheDailyRunLocked() {
        val e = sample()
        assertEquals(5L, e.rev); assertEquals(4, e.articles.size); assertEquals(5, e.bills.size); assertEquals(1, e.lessons.size)
        assertEquals("b1", e.articles[0].bill)
    }
    @Test fun refusesAnotherSigner() { assertThrows(BadSignature::class.java) { Locked.check(file("sample-foreign.bin"), signer) } }
    @Test fun refusesAnyChange() {
        val text = file("sample.bin").decodeToString()
        for (f in listOf("\"rev\":5" to "\"rev\":6", "2026-08-18T07" to "2026-08-19T07")) assertThrows(BadSignature::class.java) { Locked.check(text.replaceFirst(f.first, f.second).encodeToByteArray(), signer) }
        val at = text.indexOf("\"data\":\"") + 40
        val flipped = text.substring(0, at) + (if (text[at] == 'A') 'B' else 'A') + text.substring(at + 1)
        assertThrows(BadSignature::class.java) { Locked.check(flipped.encodeToByteArray(), signer) }
    }
    @Test fun refusesAnotherCode() { assertThrows(WrongCode::class.java) { Locked.open(Locked.check(file("sample-othercode.bin"), signer), key) } }
    @Test fun refusesRubbish() { for (b in listOf("", "{}", "<html>", "[1]", "{\"v\":1")) assertThrows(BadFile::class.java) { Locked.check(b.encodeToByteArray(), signer) } }
    @Test fun refusesAGzipBomb() {
        val out = java.io.ByteArrayOutputStream(); GZIPOutputStream(out).use { it.write(ByteArray(2_000_000)) }
        assertThrows(BadFile::class.java) { Locked.gunzip(out.toByteArray(), 1_000_000) }
    }

    @Test fun codeForgivesHowItIsTyped() {
        val c = SAMPLE_CODE.replace("-", "")
        assertTrue(ReaderCode.typedRight(ReaderCode.clean(SAMPLE_CODE.lowercase())))
        assertEquals(c, ReaderCode.clean(" " + c.chunked(5).joinToString("  ") + "\n"))
        assertEquals("011", ReaderCode.clean("o-i L"))
    }
    @Test fun codeCatchesOneWrongLetter() {
        val c = SAMPLE_CODE.replace("-", ""); var missed = 0
        for (i in 0 until 24) for (l in ReaderCode.LETTERS) if (l != c[i] && ReaderCode.typedRight(c.replaceRange(i, i + 1, l.toString()))) missed++
        assertTrue("$missed of 744 slipped through", missed < 60)   // one in 32 is expected
        assertFalse(ReaderCode.typedRight(c.dropLast(1))); assertFalse(ReaderCode.typedRight(""))
    }

    @Test fun datesReadOneWay() {
        assertEquals("17 Aug 2026", niceDate("2026-08-17")); assertEquals("5 Jan 2027", niceDate("2027-01-05T10:00:00+05:30"))
        assertEquals("18 Aug 2026, 07:00", niceTime("2026-08-18T07:00:00+05:30"))
        for (bad in listOf(null, "", "soon", "2026-13-01")) assertNull(niceDate(bad))
    }
    @Test fun billStepsAreInOrderAndToScale() {
        val s = sample().bill("b1")!!.steps()
        assertEquals(listOf("Introduced", "Lok Sabha", "Rajya Sabha", "Signed"), s.map { it.name })
        assertEquals(listOf(0f, 2f / 7, 3f / 7, 1f), scaled(s))
    }
    @Test fun stageNeverBorrowsAnotherDate() {
        val e = sample()
        assertEquals("Passed by Lok Sabha", stageLine(e.bill("b3")!!)); assertEquals("Passed by both Houses, 11 Aug 2026", stageLine(e.bill("b5")!!)); assertEquals("Signed, 17 Aug 2026", stageLine(e.bill("b1")!!))
        assertEquals("Passed by Lok Sabha", e.billNews[0].now)
    }
    @Test fun olderArticlesPointToNews() {
        val e = sample(); val old = e.article("s3")!!; val lead = e.article("s1")!!
        assertEquals("s1", e.newer(old)!!.id); assertNull(e.newer(lead)); assertNull(e.newer(old.copy(later = "gone"))); assertNull(e.newer(old.copy(later = "s3")))
        assertEquals(lead.note, e.note(lead)); assertNull(e.note(old)); assertNull(e.note(lead.copy(id = "left-the-file")))
    }
    @Test fun theRealPublicKeyReads() { Locked.publicKey(File("content-public-key.txt").readText().trim()) }
    @Test fun noScaleWithoutEveryDate() {
        assertNull(scaled(sample().bill("b3")!!.steps()))
        assertNull(scaled(listOf(Step("A", "2026-08-10"), Step("B", "2026-08-10")))); assertNull(scaled(listOf(Step("A", "2026-08-10"))))
    }
    @Test fun termsMatchWholeWordsOnce() {
        val t = listOf(Term("Act", "m"), Term("Royalty", "m"), Term("Royalty rate", "m"), Term("Empty", ""))
        assertEquals(listOf("Royalty rate", "Act"), findTerms("The royalty rate in the Act. Action, royalties, empty.", t).map { it.third.term })
    }
    @Test fun searchFindsEveryKind() {
        val e = sample()
        assertEquals(setOf(Kind.Article, Kind.Bill, Kind.Listed, Kind.Lesson, Kind.Term), Search.run(e, "sample").map { it.kind }.toSet())
        assertEquals("s2", Search.run(e, "DEFENCE free").first().id)
        assertTrue(Search.run(e, "zzz").isEmpty()); assertTrue(Search.run(e, " ").isEmpty())
    }
    @Test fun onlyWebAddressesOpen() {
        for (bad in listOf("javascript:alert(1)", "file:///x", "intent://x", "", null, "https://")) assertNull(safeUrl(bad))
        assertNotNull(safeUrl("https://pib.gov.in/x"))
    }
    @Test fun oddFilesStillOpen() {
        val e = Edition.parse("""{"rev":1,"new":3,"articles":[{"id":"a","date":null,"headline":{"t":"x"}},{"id":"a"}],"bills":[{"id":"b","introduced":null}]}""")
        assertEquals(1, e.articles.size); assertTrue(e.bills[0].steps().isEmpty())
    }
}
