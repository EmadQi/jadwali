package io.github.emadqi.jadwali.data

/**
 * ملفات المرجع (rules/meds-expected.json وbackup-plain.json) طلّعها التطبيق القديم بنصوصه العامية، ولا تتعدّل.
 * بعد قرار عماد (25 ديسمبر 2026) صارت نصوص التطبيق فصحى، فنحوّل هنا صيغة المرجع نفسها، ويبقى كل ما عداها مقارنًا حرفًا بحرف.
 */
object OldWording {
    private val notices = listOf("\"بكرة: " to "\"غداً: ", "\"الحين: " to "\"الآن: ", "\"بعد نص ساعة: " to "\"بعد نصف ساعة: ", " دقايق: " to " دقائق: ")
    private val ranges = listOf(" لين اليوم\"" to " حتى اليوم\"")
    private val demo = listOf("\"كورس أسبوعين\"" to "\"دورة أسبوعين\"", "\"الكورس الأول\"" to "\"الدورة الأولى\"", "\"الكورس الثاني\"" to "\"الدورة الثانية\"",
        "\"الكورس الثالث\"" to "\"الدورة الثالثة\"", "\"أوقفته بعد ما خف الألم\"" to "\"أوقفته بعد أن خف الألم\"", "\"كنت مسافر\"" to "\"كنت مسافراً\"")

    private fun map(text: String, pairs: List<Pair<String, String>>) = pairs.fold(text) { t, (a, b) ->
        check(a in t) { "الصيغة القديمة ليست في المرجع: $a" }
        t.replace(a, b)
    }
    fun rules(text: String) = map(text, notices)
    fun meds(text: String) = map(text, ranges)
    fun demo(text: String) = map(text, demo)
}
