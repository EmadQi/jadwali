package io.github.emadqi.jadwali

import io.github.emadqi.jadwali.data.Feedback
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.URLDecoder

class FeedbackTest {
    /** الثلاث خانات بس، والنص يوصل كما انكتب (عربي ورموز وأسطر) */
    @Test fun body() {
        val text = "اقتراح: 50% & أكثر = أحسن؟\nسطر + ثاني"
        val got = Feedback.body("اقتراح", "  $text ", "2.0.1").split("&").associate { it.substringBefore("=") to URLDecoder.decode(it.substringAfter("="), "UTF-8") }
        assertEquals(mapOf("entry.1682421979" to "اقتراح", "entry.1563719967" to text, "entry.1775886025" to "2.0.1"), got)
    }
}
