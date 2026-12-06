package com.emfitsolutions.gopreach.data.report

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PdfLinksTest {

    /** A small PDF laid out as Android's PdfDocument (Skia) writes one: a classic cross-reference table, Letter pages. */
    private fun skiaLikePdf(pages: Int, w: Int = 792, h: Int = 612): ByteArray {
        val objects = mutableListOf<String>()
        objects += "<</Type /Catalog\n/Pages 2 0 R>>" // 1
        val kids = (0 until pages).map { 3 + it * 2 }
        objects += "<</Type /Pages\n/Count $pages\n/Kids [${kids.joinToString(" ") { "$it 0 R" }}]>>" // 2
        repeat(pages) { i ->
            objects += "<</Type /Page\n/Resources <</ProcSet [/PDF /Text]>>\n/MediaBox [0 0 $w $h]\n/Contents ${4 + i * 2} 0 R\n/Parent 2 0 R>>"
            objects += "<</Length 10>> stream\n0 0 m 1 1 l\nendstream"
        }
        val sb = StringBuilder("%PDF-1.4\n%âãÏÓ\n")
        val offsets = objects.mapIndexed { i, body ->
            val at = sb.length
            sb.append("${i + 1} 0 obj\n$body\nendobj\n")
            at
        }
        val xref = sb.length
        sb.append("xref\n0 ${objects.size + 1}\n0000000000 65535 f \n")
        offsets.forEach { sb.append(String.format("%010d 00000 n \n", it)) }
        sb.append("trailer\n<</Size ${objects.size + 1}\n/Root 1 0 R>>\nstartxref\n$xref\n%%EOF")
        return sb.toString().toByteArray(Charsets.ISO_8859_1)
    }

    /** Every object of every cross-reference section is where the section says. */
    private fun assertOffsetsValid(pdf: ByteArray) {
        val text = String(pdf, Charsets.ISO_8859_1)
        Regex("""xref\n(\d+) (\d+)\n((?:\d{10} \d{5} [nf][ \r]\n)+)""").findAll(text).forEach { m ->
            var num = m.groupValues[1].toInt()
            m.groupValues[3].lines().filter { it.isNotBlank() }.forEach { line ->
                val (off, gen, kind) = line.trim().split(" ")
                if (kind == "n") assertTrue("object $num at $off", text.startsWith("$num ${gen.toInt()} obj", off.toInt()))
                num++
            }
        }
    }

    private val maps = "https://www.google.com/maps/search/?api=1&query=16.519284,121.181562"

    @Test
    fun linksAreAddedAsAnIncrementalUpdateAndReadBack() {
        val pdf = skiaLikePdf(3)
        val links = listOf(
            PdfLink(0, 537f, 150f, 649.5f, 163.4f, maps),
            PdfLink(0, 537f, 163.4f, 649.5f, 176.8f, "https://example.com/a(b)"),
            PdfLink(2, 10f, 20f, 30f, 40f, maps),
        )
        val out = PdfLinks.add(pdf, links)
        // The original bytes are untouched; the links follow them.
        assertArrayEquals(pdf, out.copyOf(pdf.size))
        assertTrue(String(out, Charsets.ISO_8859_1).contains("/Prev "))
        assertOffsetsValid(out)
        assertEquals(links, PdfLinks.read(out))
        // Twice: the second update adds to the first one's /Annots.
        val again = PdfLinks.add(out, listOf(PdfLink(1, 1f, 2f, 3f, 4f, maps)))
        assertOffsetsValid(again)
        assertEquals((links + PdfLink(1, 1f, 2f, 3f, 4f, maps)).sortedBy { it.page }, PdfLinks.read(again).sortedBy { it.page })
    }

    @Test
    fun anythingUnexpectedLeavesThePdfAsItWas() {
        val pdf = skiaLikePdf(1)
        assertArrayEquals(pdf, PdfLinks.add(pdf, emptyList()))
        assertArrayEquals("not a pdf".toByteArray(), PdfLinks.add("not a pdf".toByteArray(), listOf(PdfLink(0, 0f, 0f, 1f, 1f, maps))))
        // A page that does not exist is skipped (nothing to add: unchanged).
        assertArrayEquals(pdf, PdfLinks.add(pdf, listOf(PdfLink(5, 0f, 0f, 1f, 1f, maps))))
        assertEquals(emptyList<PdfLink>(), PdfLinks.read(pdf))
        assertEquals(emptyList<PdfLink>(), PdfLinks.read("garbage".toByteArray()))
    }

    @Test
    fun linkHitTesting() {
        val l = PdfLink(0, 10f, 20f, 30f, 40f, maps)
        assertTrue(l.contains(10f, 20f))
        assertTrue(l.contains(29f, 39f))
        assertTrue(!l.contains(31f, 25f))
    }

    /**
     * A real Skia PDF (set SKIA_PDF to one, e.g. printed to PDF by Chrome or Edge, which use the same PDF writer as
     * Android): the links are added to it and written to SKIA_PDF_OUT for a PDF reader to check.
     */
    @Test
    fun aRealSkiaPdf() {
        val path = System.getenv("SKIA_PDF") ?: return
        val pdf = File(path).readBytes()
        val links = listOf(PdfLink(0, 100f, 100f, 300f, 120f, maps), PdfLink(2, 50f, 700f, 250f, 720f, "https://example.com/third"))
        val out = PdfLinks.add(pdf, links)
        assertTrue(out.size > pdf.size)
        assertOffsetsValid(out)
        assertEquals(links, PdfLinks.read(out))
        System.getenv("SKIA_PDF_OUT")?.let { File(it).writeBytes(out) }
    }
}
