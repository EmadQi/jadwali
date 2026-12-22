package io.github.emadqi.jadwali.data

/*
  معلومات الدواء من الباركود والنص المقروء من العلبة: نسخة من www/js/scan/parse.js (ScanTest يقارن بنتيجة الكود القديم).
  منطق صافي بدون واجهة ولا كاميرا.
*/
class ScanBlock(val text: String, val height: Int)
/** اللي قرأه المحرّك من صورة وحدة */
class ScanRaw(val barcodes: List<String>, val blocks: List<ScanBlock>)
data class ScanCode(val gtin: String?, val expiry: String?, val batch: String?, val serial: String?)
data class ScanResult(
    val names: List<String> = emptyList(), val strengths: List<String> = emptyList(), val form: String? = null,
    val expiry: String? = null, val batch: String? = null, val gtin: String? = null,
)

object Scan {
    private const val GS = '\u001d'
    private val FIXED = mapOf("00" to 18, "01" to 14, "02" to 14, "03" to 14, "11" to 6, "12" to 6, "13" to 6, "15" to 6, "16" to 6, "17" to 6, "20" to 2)
    // المتغيرة الطول، الأطول أول
    private val VARIABLE = listOf("7003", "240", "241", "250", "251", "253", "254", "400", "710", "711", "712", "713", "714",
        "10", "21", "22", "30", "37", "90", "91", "92", "93", "94", "95", "96", "97", "98", "99")

    // \b و\d في أندرويد يشملون الحروف والأرقام العربية، وفي جافاسكربت اللاتينية بس: نكتبها صريحة
    private const val W = "[A-Za-z0-9_]"
    private fun rx(s: String) = Regex(s.replace("\\b", "(?:(?<=$W)(?!$W)|(?<!$W)(?=$W))").replace("\\d", "[0-9]"), RegexOption.IGNORE_CASE)

    private fun lastDay(y: Int, m: Int) = java.time.YearMonth.of(y, m).lengthOfMonth()
    private fun iso(y: Int, m: Int, d: Int) = "%04d-%02d-%02d".format(java.util.Locale.ROOT, y, m, d)
    private fun String.cut(from: Int, to: Int) = substring(from.coerceAtMost(length), to.coerceAtMost(length))
    // trim في كوتلن يشيل رمز GS (فاصل الحقول)، وفي جافاسكربت لا
    private fun String.jsTrim() = trim { it != GS && (it.isWhitespace() || it == '\uFEFF') }

    fun validGtin(code: String): Boolean {
        if (!Regex("[0-9]{8,14}").matches(code)) return false
        val d = code.padStart(14, '0').map { it - '0' }
        val sum = d.take(13).withIndex().sumOf { (i, n) -> n * if (i % 2 == 0) 3 else 1 }
        return (10 - sum % 10) % 10 == d[13]
    }

    /** YYMMDD، واليوم 00 = آخر الشهر. (القديم يقبل 30 فبراير، وهنا لا: تاريخ ما ينقرا) */
    fun gs1Date(v: String?): String? {
        if (v == null || !Regex("[0-9]{6}").matches(v)) return null
        val y = 2000 + v.substring(0, 2).toInt(); val m = v.substring(2, 4).toInt(); val d = v.substring(4, 6).toInt()
        if (m !in 1..12 || d > lastDay(y, m)) return null
        return iso(y, m, if (d == 0) lastDay(y, m) else d)
    }

    fun parseGS1(raw: String): ScanCode? {
        var s = raw.jsTrim().replace(Regex("^\\](d2|C1|Q3|e0|d1)"), "")
        val f = HashMap<String, String>()
        if (Regex("^\\([0-9]{2,4}\\)").containsMatchIn(s)) {
            for (m in Regex("\\(([0-9]{2,4})\\)([^()]*)").findAll(s)) f[m.groupValues[1]] = m.groupValues[2].jsTrim()
        } else {
            s = s.trimStart(GS)
            var i = 0
            while (i < s.length) {
                val two = s.cut(i, i + 2)
                val n = FIXED[two]
                if (n != null) {
                    f[two] = s.cut(i + 2, i + 2 + n)
                    i += 2 + n
                    if (s.getOrNull(i) == GS) i++
                    continue
                }
                val ai = VARIABLE.find { s.startsWith(it, i) } ?: break
                val end = s.indexOf(GS, i + ai.length).let { if (it < 0) s.length else it }
                f[ai] = s.substring(i + ai.length, end)
                i = end + 1
            }
        }
        val gtin = f["01"]?.takeIf(::validGtin)
        val expiry = gs1Date(f["17"])
        if (gtin == null && expiry == null) return null
        return ScanCode(gtin, expiry, f["10"]?.ifEmpty { null }, f["21"]?.ifEmpty { null })
    }

    /** أي باركود: رمز GS1 مربع، أو خطي عادي فيه GTIN بس */
    fun parseBarcode(raw: String): ScanCode? {
        val s = raw.jsTrim()
        if (Regex("[0-9]{8,14}").matches(s)) return if (validGtin(s)) ScanCode(s.padStart(14, '0'), null, null, null) else null
        return parseGS1(s)
    }

    /* ---------- النص ---------- */

    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val FORM_WORDS = listOf(
        "tablet" to rx("""\b(tablets?|tabs?|caplets?|film[- ]coated)\b|أقراص|قرص|حبوب"""),
        "capsule" to rx("""\b(capsules?|caps)\b|كبسولات|كبسولة"""),
        "syrup" to rx("""\b(syrup|suspension|oral solution|elixir)\b|شراب|معلق"""),
        "injection" to rx("""\b(injection|injectable|vials?|ampoules?|pre-?filled|pen)\b|حقن|إبرة|ابرة"""),
        "drops" to rx("""\b(drops?|eye drops|ear drops)\b|قطرة|نقط"""),
        "inhaler" to rx("""\b(inhaler|inhalation|spray|puffs?|nebuli[sz]er)\b|بخاخ|استنشاق"""),
        "cream" to rx("""\b(cream|ointment|gel|lotion)\b|مرهم|كريم|جل"""),
    )
    private val NOT_NAME = rx("""تاريخ|الانتهاء|التشغيلة|الإنتاج|يحفظ|بعيدا|الأطفال|أقراص|كبسولات|شراب|علبة|\b(date|caplets?|powder|suspension|solution|syrup|cream|ointment|drops?|injection|exp|expiry|lot|batch|mfg|mfd|manufactur|store|storage|keep|reach|children|temperature|below|above|protect|light|moisture|www|http|rx|only|each|contains?|tablets?|capsules?|film|coated|oral|use|dose|dosage|see|leaflet|read|pharma|pharmaceuticals?|ltd|inc|llc|gmbh|company|co\.|saudi|arabia|ksa|made in|marketed|distributed|registered|reg\.?|no\.?|price|sr|sar|barcode|gtin|sn|serial|for|by|and|the|of|with)\b""")
    private val STRENGTH = rx("""(\d+(?:[.,]\d+)?)\s?(mg|mcg|µg|μg|g|ml|iu|units?|%|ملغ|مجم|مل)(?:\s?/\s?(\d+(?:[.,]\d+)?)?\s?(ml|g|dose|tab|مل))?(?![a-z])""")
    private val EXPIRY = rx("""(?:\bexp(?:iry|iration)?\b\.?(?:\s*date)?|\buse\s*(?:by|before)|\bbest\s*before|تاريخ\s*الانتهاء|الانتهاء|ينتهي|ت\.\s*ا\.?)\s*[:.\-]?\s*([^\n]{0,24})""")
    private val BATCH = rx("""(?:\blot\b|\bbatch\b|\bb\.?\s?no\b|رقم\s*التشغيلة|التشغيلة)\s*(?:no\.?|number|#)?\s*[:.#]?\s*([A-Z0-9][A-Z0-9\-]{2,19})""")
    private const val LETTER = "A-Za-z\\u00C0-\\u024F\\u0600-\\u06FF"
    private val EDGES = Regex("^[^$LETTER]+|[^$LETTER]+$")
    private val NOT_LETTER = Regex("[^$LETTER]")

    private fun unit(u: String) = when (val k = u.lowercase()) {
        "µg", "μg" -> "mcg"; "iu" -> "IU"; "unit", "units" -> "units"; "ملغ", "مجم" -> "mg"; "مل" -> "ml"; else -> k
    }

    // «50,000 IU» آلاف، مو 50: كان القديم يقراها 50.000. والفاصلة مع رقم أو رقمين كسر («2,5 mg»)
    private fun num(s: String) = if (Regex("[1-9][0-9]{0,2},[0-9]{3}").matches(s)) s.replace(",", "") else s.replace(',', '.')

    private fun strengths(text: String) = STRENGTH.findAll(text).map { m ->
        val (num, u, per, perUnit) = m.destructured
        "${num(num)} ${unit(u)}" + if (perUnit.isEmpty()) "" else "/${if (per.isEmpty()) "" else num(per) + " "}${unit(perUnit)}"
    }.distinct().toList()

    private fun date(year: String, month: Int, day: Int? = null): String? {
        val y = year.toInt().let { if (it < 100) it + 2000 else it }
        if (month !in 1..12 || y !in 2000..2100) return null
        return iso(y, month, day?.takeIf { it in 1..lastDay(y, month) } ?: lastDay(y, month))
    }

    private val DMY = rx("""^(\d{1,2})\s*[/\-.]\s*(\d{1,2})\s*[/\-.]\s*(\d{2,4})""")
    private val YM = rx("""^(\d{4})\s*[/\-.]\s*(\d{1,2})""")
    private val MY = rx("""^(\d{1,2})\s*[/\-.]\s*(\d{2,4})""")
    private val NAMED = rx("""^([a-z]{3})[a-z]*\.?\s*[/\-.]?\s*(\d{2,4})""")

    private fun expiryValue(v: String): String? {
        DMY.find(v)?.groupValues?.let { return date(it[3], it[2].toInt(), it[1].toInt()) }
        YM.find(v)?.groupValues?.let { return date(it[1], it[2].toInt()) }
        MY.find(v)?.groupValues?.let { return date(it[2], it[1].toInt()) }
        NAMED.find(v)?.groupValues?.let { val m = MONTHS.indexOf(it[1].lowercase()); if (m >= 0) return date(it[2], m + 1) }
        return null
    }

    private fun titleCase(s: String): String {
        if (s != s.uppercase(java.util.Locale.ROOT) || !s.any { it in 'A'..'Z' }) return s
        return s.lowercase(java.util.Locale.ROOT).replace(Regex("(^|[\\s\\-])([a-z])")) { it.groupValues[1] + it.groupValues[2].uppercase(java.util.Locale.ROOT) }
    }

    private class Line(val text: String, val height: Int, val order: Int)

    /** المرشحين للاسم: الأكبر خط والأقرب لفوق، بدون أرقام ولا كلمات عامة */
    private fun names(lines: List<Line>): List<String> {
        val maxH = maxOf(1, lines.maxOfOrNull { it.height } ?: 1)
        fun letters(t: String) = t.replace(NOT_LETTER, "").length
        val scored = ArrayList<Pair<String, Double>>()
        for (l in lines) {
            var t = l.text.replace(STRENGTH, " ").replace(Regex("[®™©]"), "").replace(Regex("\\s+"), " ").trim().replace(EDGES, "")
            if (letters(t) < 3 || t.length > 32) continue
            if (NOT_NAME.containsMatchIn(t)) {
                if (!t.contains(' ')) continue
                t = t.split(' ').filter { !NOT_NAME.containsMatchIn(it) }.joinToString(" ")
                if (letters(t) < 3) continue
            }
            if (Regex("[0-9]{3,}").containsMatchIn(t)) continue
            val words = t.split(' ').size
            var score = l.height.toDouble() / maxH * 3
            score += maxOf(0.0, 1.5 - l.order * 0.15)
            if (t == t.uppercase(java.util.Locale.ROOT) && t.any { it in 'A'..'Z' }) score += 0.8
            if (words <= 2) score += 0.7
            if (words > 3) score -= 1
            scored += titleCase(t) to score
        }
        return scored.sortedByDescending { it.second }.map { it.first }.distinctBy { it.lowercase(java.util.Locale.ROOT) }.take(4)
    }

    private fun latinDigits(t: String) = t.map { when (it) { in '\u0660'..'\u0669' -> '0' + (it - '\u0660'); in '\u06F0'..'\u06F9' -> '0' + (it - '\u06F0'); else -> it } }.joinToString("")

    fun parseText(blocks: List<ScanBlock>): ScanResult {
        val lines = blocks.flatMap { b -> latinDigits(b.text).split(Regex("\n+")).map { it to b.height } }
            .mapIndexed { i, (t, h) -> Line(t.map { if (it.isWhitespace() || it == '\uFEFF') ' ' else it }.joinToString("").replace(Regex(" +"), " ").trim(), h, i) }
            .filter { it.text.isNotEmpty() }
        val all = lines.joinToString("\n") { it.text }
        return ScanResult(
            names = names(lines), strengths = strengths(all), form = FORM_WORDS.find { it.second.containsMatchIn(all) }?.first,
            expiry = EXPIRY.findAll(all).firstNotNullOfOrNull { expiryValue(it.groupValues[1]) },
            batch = BATCH.find(all)?.groupValues?.get(1)?.uppercase(java.util.Locale.ROOT),
        )
    }

    /* ---------- مطابقة الأسماء المعروفة (أدويتك) ---------- */

    private fun lev(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]; dp[0] = i
            for (j in 1..b.length) {
                val tmp = dp[j]
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return dp[b.length]
    }
    private fun key(s: String) = s.lowercase(java.util.Locale.ROOT).replace(Regex("[^a-z\\u0600-\\u06FF]"), "")

    /** يصحح أخطاء القراءة البسيطة: «Glucophaqe» ← «Glucophage». الثاني: هل هو من المعروفة */
    fun matchKnown(names: List<String>, known: List<String>): List<Pair<String, Boolean>> {
        val list = known.map { it to key(it) }.filter { it.second.length >= 3 }
        return names.map { c ->
            val ck = key(c)
            val best = list.map { (n, k) -> n to 1 - lev(ck, k).toDouble() / maxOf(ck.length, k.length) }.filter { it.second >= 0.78 }.maxByOrNull { it.second }
            if (best != null) best.first to true else c to false
        }
    }

    /** نتيجة صورة، مدموجة مع اللي قبلها (review.js feed). الباركود أدق من النص */
    fun merge(before: ScanResult, raw: ScanRaw, known: List<String>): ScanResult {
        val codes = raw.barcodes.mapNotNull(::parseBarcode)
        val t = parseText(raw.blocks)
        val matched = matchKnown(t.names, known).sortedByDescending { it.second }.map { it.first }
        return ScanResult(
            names = (before.names + matched).distinct().take(5), strengths = (before.strengths + t.strengths).distinct(), form = before.form ?: t.form,
            expiry = codes.lastOrNull { it.expiry != null }?.expiry ?: t.expiry ?: before.expiry,
            batch = codes.lastOrNull { it.batch != null }?.batch ?: t.batch ?: before.batch,
            gtin = codes.lastOrNull { it.gtin != null }?.gtin ?: before.gtin,
        )
    }

    /** قرأنا شي مفيد من الصورة؟ */
    fun useful(raw: ScanRaw): Boolean = raw.barcodes.any { parseBarcode(it) != null } || parseText(raw.blocks).let { it.names.isNotEmpty() || it.strengths.isNotEmpty() || it.expiry != null }
}
