package io.github.emadqi.jadwali.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** قراءة العلبة = نتيجة parse.js القديم (scan-expected.json) */
class ScanTest {
    private val x = JSONObject(javaClass.getResource("/scan-expected.json")!!.readText())
    private fun JSONObject.s(k: String) = if (isNull(k)) null else getString(k)
    private fun JSONArray.strs() = List(length()) { getString(it) }

    @Test fun barcodes() {
        for (c in x.getJSONArray("codes").objects()) {
            val o = c.optJSONObject("out")
            assertEquals(c.getString("raw"), o?.let { ScanCode(it.s("gtin"), it.s("expiry"), it.s("batch"), it.s("serial")) }, Scan.parseBarcode(c.getString("raw")))
        }
    }

    @Test fun texts() {
        for (c in x.getJSONArray("texts").objects()) {
            val i = c.get("input"); val o = c.getJSONObject("out")
            val blocks = if (i is JSONArray) i.objects().map { ScanBlock(it.getString("text"), it.getInt("height")) } else listOf(ScanBlock(i as String, 0))
            assertEquals("$i", ScanResult(o.getJSONArray("names").strs(), o.getJSONArray("strengths").strs(), o.s("form"), o.s("expiry"), o.s("batch")), Scan.parseText(blocks))
        }
    }

    @Test fun knownNames() {
        for (c in x.getJSONArray("match").objects()) assertEquals(
            c.getJSONArray("out").objects().map { it.getString("name") to it.getBoolean("known") },
            Scan.matchKnown(c.getJSONArray("c").strs(), x.getJSONArray("known").strs()))
    }

    @Test fun barcodeBeatsTextAndPhotosAddUp() {
        val a = Scan.merge(ScanResult(), ScanRaw(emptyList(), listOf(ScanBlock("Panadol", 50), ScanBlock("500 mg tablets EXP 01/2027", 20))), listOf("Panadol"))
        val b = Scan.merge(a, ScanRaw(listOf("(01)06285074000127(17)280331(10)Z9"), emptyList()), emptyList())
        assertEquals("2027-01-31", a.expiry)
        assertEquals("2028-03-31", b.expiry); assertEquals("Z9", b.batch); assertEquals(listOf("Panadol"), b.names); assertEquals("tablet", b.form)
        assertFalse(Scan.useful(ScanRaw(listOf("https://x"), emptyList())))
        assertNull(Scan.gs1Date("270230"))
    }
}
