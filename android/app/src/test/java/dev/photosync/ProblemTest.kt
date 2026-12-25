package dev.photosync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProblemTest {
    @Test fun everyServerCodeHasOneProblem() {
        val codes = Problem.entries.mapNotNull { it.code }
        assertEquals(codes.distinct(), codes)
        codes.forEach { assertEquals(it, Problem.fromCode(it).code) }
        assertEquals(Problem.REFUSED, Problem.fromCode("something_new"))
        assertEquals(Problem.REFUSED, Problem.fromCode(null))
    }

    @Test fun namesTheComputer() {
        assertEquals("Can't reach 100% \$1 PC", Problem.UNREACHABLE.title("100% \$1 PC"))
    }

    @Test fun onlyUnusualFormatsAreConverted() {
        fun bytes(s: String) = s.toByteArray(Charsets.ISO_8859_1)
        assertTrue(pastesEverywhere(bytes("\u00ff\u00d8\u00ff\u00e0")))
        assertTrue(pastesEverywhere(bytes("\u0089PNG\r\n\u001a\n")))
        assertTrue(pastesEverywhere(bytes("RIFF1234WEBPVP8 ")))
        assertFalse(pastesEverywhere(bytes("\u0000\u0000\u0000\u0018ftypheic")))
        assertFalse(pastesEverywhere(bytes("")))
    }
}
