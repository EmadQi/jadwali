package io.github.emadqi.jadwali

import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.emadqi.jadwali.ui.Design
import io.github.emadqi.jadwali.ui.FeedbackSheet
import io.github.emadqi.jadwali.ui.JadwaliTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** «راسل المبرمج» بإرسال وهمي: ما توصل أي رسالة لعماد من الاختبار */
@RunWith(AndroidJUnit4::class)
class FeedbackUiTest {
    @get:Rule val rule = createComposeRule()
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    private fun shot(name: String) {
        rule.waitForIdle(); Thread.sleep(700)
        val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        java.io.File(ctx.getExternalFilesDir(null)!!, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun waitText(t: String) = rule.waitUntil(10_000) { rule.onAllNodes(hasText(t, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun flow(dark: Boolean) {
        val calls = mutableListOf<List<String>>(); var closed = false
        rule.setContent { JadwaliTheme(dark, Design.RAML) { FeedbackSheet({ t, x, v -> calls += listOf(t, x, v); calls.size > 1 }) { closed = true } } }
        waitText("إرسال")
        rule.onNodeWithText("إرسال").assertIsNotEnabled()
        rule.onNodeWithText("شكوى أو مشكلة").performClick()
        rule.onNode(hasSetTextAction()).performTextInput("رسالة تجربة")
        rule.onNodeWithText("إرسال").performScrollTo().performClick()
        // الفشل يبان، والنص باقي
        waitText("ما وصلت الرسالة")
        rule.onNode(hasSetTextAction() and hasText("رسالة تجربة")).assertExists()
        shot(if (dark) "feedback-dark" else "feedback")
        rule.onNodeWithText("إرسال").performScrollTo().performClick()
        waitText("وصلت رسالتك")
        val want = listOf("شكوى", "رسالة تجربة", BuildConfigInfo.version(ctx))
        assertEquals(listOf(want, want), calls)
        rule.onNodeWithText("إغلاق").performClick()
        rule.waitUntil(5_000) { closed }
    }
    @Test fun feedbackLight() = flow(false)
    @Test fun feedbackDark() = flow(true)
}
