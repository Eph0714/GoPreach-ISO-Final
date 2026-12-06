package com.emfitsolutions.gopreach.data.report

import java.io.ByteArrayOutputStream
import java.util.Locale

/** A clickable area of a PDF page ([page] counted from 0), in points from the page's top-left corner, opening [url]. */
data class PdfLink(val page: Int, val left: Float, val top: Float, val right: Float, val bottom: Float, val url: String) {
    fun contains(x: Float, y: Float): Boolean = x in left..right && y in top..bottom
}

/**
 * Web links in a PDF. Android's [android.graphics.pdf.PdfDocument] can draw but cannot make a link, so [add] appends the
 * link annotations as an incremental update (the original bytes are kept as they are, followed by the changed page
 * objects, the new annotations, a cross-reference section and a trailer pointing back to the original one): every PDF
 * reader, the print framework and [android.graphics.pdf.PdfRenderer] read it. [read] finds them again for the preview.
 *
 * Only for the PDFs this app writes (a classic cross-reference table, as PdfDocument writes it). Anything unexpected
 * leaves the PDF exactly as it was: the links are an extra, never a reason for a report to fail.
 */
object PdfLinks {

    private class Obj(val num: Int, val gen: Int, val dict: String)

    private class Parsed(val text: String, val offsets: Map<Int, Pair<Int, Int>>, val trailer: String, val startXref: Int) {
        private val cache = HashMap<Int, Obj?>()

        fun obj(num: Int): Obj? = cache.getOrPut(num) {
            val (offset, gen) = offsets[num] ?: return@getOrPut null
            val head = Regex("""\s*$num\s+$gen\s+obj\b""").at(text, offset) ?: return@getOrPut null
            val start = text.indexOf("<<", head.range.last + 1)
            if (start < 0 || text.substring(head.range.last + 1, start).isNotBlank()) return@getOrPut null
            val end = dictEnd(text, start) ?: return@getOrPut null
            Obj(num, gen, text.substring(start, end))
        }

        fun trailerRef(key: String): Int? = ref(trailer, key)

        /** The page objects in page order (the page tree read from the catalog), with each page's MediaBox. */
        fun pages(): List<Pair<Obj, FloatArray>> {
            val catalog = trailerRef("Root")?.let(::obj) ?: return emptyList()
            val root = ref(catalog.dict, "Pages")?.let(::obj) ?: return emptyList()
            val out = mutableListOf<Pair<Obj, FloatArray>>()
            fun walk(node: Obj, inherited: FloatArray?, depth: Int) {
                if (depth > 32) return
                val box = mediaBox(node.dict) ?: inherited
                if (Regex("""/Type\s*/Pages\b""").containsMatchIn(node.dict)) {
                    val kids = Regex("""/Kids\s*\[([^\]]*)]""").find(node.dict)?.groupValues?.get(1) ?: return
                    Regex("""(\d+)\s+\d+\s+R""").findAll(kids).forEach { m -> obj(m.groupValues[1].toInt())?.let { walk(it, box, depth + 1) } }
                } else if (Regex("""/Type\s*/Page\b""").containsMatchIn(node.dict) && box != null) {
                    out += node to box
                }
            }
            walk(root, null, 0)
            return out
        }
    }

    /** [pdf] with [links] added, or [pdf] unchanged when there are none or it is not a PDF this can change. */
    fun add(pdf: ByteArray, links: List<PdfLink>): ByteArray {
        if (links.isEmpty()) return pdf
        return runCatching { addOrThrow(pdf, links) }.getOrDefault(pdf)
    }

    /** The web links of [pdf], page by page (empty when it has none or cannot be read). */
    fun read(pdf: ByteArray): List<PdfLink> = runCatching {
        val p = parse(String(pdf, Charsets.ISO_8859_1)) ?: return emptyList()
        p.pages().flatMapIndexed { index, (page, box) ->
            val annots = Regex("""/Annots\s*\[([^\]]*)]""").find(page.dict)?.groupValues?.get(1).orEmpty()
            Regex("""(\d+)\s+\d+\s+R""").findAll(annots).mapNotNull { m ->
                val a = p.obj(m.groupValues[1].toInt())?.dict ?: return@mapNotNull null
                if (!Regex("""/Subtype\s*/Link\b""").containsMatchIn(a)) return@mapNotNull null
                val url = uriOf(a) ?: return@mapNotNull null
                val r = numbers(Regex("""/Rect\s*\[([^\]]*)]""").find(a)?.groupValues?.get(1) ?: return@mapNotNull null)
                if (r.size != 4) return@mapNotNull null
                val top = box[3]
                fun c(v: Float) = Math.round(v * 100f) / 100f // as written: two decimals
                PdfLink(index, c(minOf(r[0], r[2]) - box[0]), c(top - maxOf(r[1], r[3])), c(maxOf(r[0], r[2]) - box[0]), c(top - minOf(r[1], r[3])), url)
            }.toList()
        }
    }.getOrDefault(emptyList())

    // ------------------------------------------------------------------ writing

    private fun addOrThrow(pdf: ByteArray, links: List<PdfLink>): ByteArray {
        val p = parse(String(pdf, Charsets.ISO_8859_1)) ?: return pdf
        val pages = p.pages()
        val size = Regex("""/Size\s+(\d+)""").find(p.trailer)?.groupValues?.get(1)?.toInt() ?: return pdf
        val root = Regex("""/Root\s+\d+\s+\d+\s+R""").find(p.trailer)?.value ?: return pdf

        val out = ByteArrayOutputStream(pdf.size + links.size * 200 + 1024)
        out.write(pdf)
        if (pdf.last() != '\n'.code.toByte()) out.write('\n'.code)
        val written = sortedMapOf<Int, Pair<Int, Int>>() // object number -> (offset, generation)
        fun put(num: Int, gen: Int, body: String) {
            written[num] = out.size() to gen
            out.write("$num $gen obj\n$body\nendobj\n".toByteArray(Charsets.ISO_8859_1))
        }

        var next = size
        links.groupBy { it.page }.forEach { (index, onPage) ->
            val (page, box) = pages.getOrNull(index) ?: return@forEach
            val refs = onPage.map { l ->
                val num = next++
                val bottom = box[3] - l.bottom
                val top = box[3] - l.top
                put(
                    num, 0,
                    "<< /Type /Annot /Subtype /Link /Rect [${f(box[0] + l.left)} ${f(bottom)} ${f(box[0] + l.right)} ${f(top)}] " +
                        "/Border [0 0 0] /F 4 /A << /S /URI /URI (${escape(l.url)}) >> >>",
                )
                "$num 0 R"
            }
            val existing = Regex("""/Annots\s*\[([^\]]*)]""").find(page.dict)
            val dict = if (existing != null) {
                page.dict.replaceRange(existing.range, "/Annots [${existing.groupValues[1].trim()} ${refs.joinToString(" ")}]")
            } else {
                if (Regex("""/Annots\b""").containsMatchIn(page.dict)) return pdf // an indirect array: leave the PDF alone
                page.dict.substring(0, page.dict.length - 2).trimEnd() + "\n/Annots [${refs.joinToString(" ")}]>>"
            }
            put(page.num, page.gen, dict)
        }
        if (written.isEmpty()) return pdf

        val xref = out.size()
        val sb = StringBuilder("xref\n")
        // Consecutive object numbers make one subsection.
        val nums = written.keys.toList()
        var i = 0
        while (i < nums.size) {
            var j = i
            while (j + 1 < nums.size && nums[j + 1] == nums[j] + 1) j++
            sb.append("${nums[i]} ${j - i + 1}\n")
            for (k in i..j) {
                val (offset, gen) = written.getValue(nums[k])
                sb.append(String.format(Locale.ROOT, "%010d %05d n\r\n", offset, gen))
            }
            i = j + 1
        }
        val info = Regex("""/Info\s+\d+\s+\d+\s+R""").find(p.trailer)?.value
        val id = Regex("""/ID\s*\[[^\]]*]""").find(p.trailer)?.value
        sb.append("trailer\n<< /Size $next $root")
        info?.let { sb.append(" $it") }
        id?.let { sb.append(" $it") }
        sb.append(" /Prev ${p.startXref} >>\nstartxref\n$xref\n%%EOF\n")
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
        return out.toByteArray()
    }

    private fun f(v: Float): String = String.format(Locale.ROOT, "%.2f", v)

    private fun escape(s: String): String = buildString {
        s.forEach { c ->
            when {
                c == '\\' || c == '(' || c == ')' -> append('\\').append(c)
                c.code in 32..126 -> append(c)
                else -> append(String.format(Locale.ROOT, "%%%02X", c.code and 0xFF))
            }
        }
    }

    // ------------------------------------------------------------------ reading

    /** The objects' offsets from the cross-reference tables (newest first, following /Prev), and the newest trailer. */
    private fun parse(text: String): Parsed? {
        val startXref = Regex("""startxref\s+(\d+)""").findAll(text).lastOrNull()?.groupValues?.get(1)?.toInt() ?: return null
        val offsets = HashMap<Int, Pair<Int, Int>>()
        var trailer: String? = null
        var at: Int? = startXref
        val seen = HashSet<Int>()
        while (at != null && seen.add(at)) {
            if (!text.startsWith("xref", at)) return null // a cross-reference stream: not a PDF this app writes
            var pos = at + 4
            val tokens = Regex("""\S+""")
            while (true) {
                val head = Regex("""\s*(\d+)\s+(\d+)\s""").at(text, pos) ?: break
                val first = head.groupValues[1].toInt()
                val count = head.groupValues[2].toInt()
                pos = head.range.last + 1
                for (k in 0 until count) {
                    val off = tokens.find(text, pos) ?: return null
                    val gen = tokens.find(text, off.range.last + 1) ?: return null
                    val kind = tokens.find(text, gen.range.last + 1) ?: return null
                    pos = kind.range.last + 1
                    if (kind.value == "n") offsets.putIfAbsent(first + k, off.value.toInt() to gen.value.toInt())
                }
            }
            val t = text.indexOf("trailer", pos)
            if (t < 0) return null
            val start = text.indexOf("<<", t)
            val end = dictEnd(text, start) ?: return null
            val dict = text.substring(start, end)
            if (trailer == null) trailer = dict
            at = Regex("""/Prev\s+(\d+)""").find(dict)?.groupValues?.get(1)?.toInt()
        }
        return Parsed(text, offsets, trailer ?: return null, startXref)
    }

    /** The index just after the ">>" closing the dictionary that opens at [start] (nested dictionaries and strings skipped). */
    private fun dictEnd(s: String, start: Int): Int? {
        var depth = 0
        var i = start
        while (i < s.length) {
            val c = s[i]
            when {
                c == '(' -> { // a literal string: balanced parentheses, backslash escapes
                    var level = 0
                    while (i < s.length) {
                        when (s[i]) {
                            '\\' -> i++
                            '(' -> level++
                            ')' -> if (--level == 0) break
                        }
                        i++
                    }
                }
                c == '<' && s.startsWith("<<", i) -> { depth++; i++ }
                c == '>' && s.startsWith(">>", i) -> { depth--; i++; if (depth == 0) return i + 1 }
                c == '<' -> { val e = s.indexOf('>', i); if (e < 0) return null; i = e } // a hex string
            }
            i++
        }
        return null
    }

    /** The match of this pattern that starts exactly at [pos], or null. */
    private fun Regex.at(text: String, pos: Int): MatchResult? = find(text, pos)?.takeIf { it.range.first == pos }

    private fun ref(dict: String, key: String): Int? =
        Regex("""/$key\s+(\d+)\s+\d+\s+R""").find(dict)?.groupValues?.get(1)?.toInt()

    private fun numbers(s: String): List<Float> = Regex("""-?\d*\.?\d+""").findAll(s).map { it.value.toFloat() }.toList()

    private fun mediaBox(dict: String): FloatArray? =
        Regex("""/MediaBox\s*\[([^\]]*)]""").find(dict)?.groupValues?.get(1)?.let(::numbers)?.takeIf { it.size == 4 }?.toFloatArray()

    /** The /URI of a link's action: a literal string "(...)" or a hex string "<...>". */
    private fun uriOf(annot: String): String? {
        val m = Regex("""/URI\s*([(<])""").find(annot) ?: return null
        val i = m.groups[1]!!.range.first
        return if (annot[i] == '<') {
            val e = annot.indexOf('>', i)
            annot.substring(i + 1, e).filter { !it.isWhitespace() }.chunked(2).map { it.padEnd(2, '0').toInt(16).toChar() }.joinToString("")
        } else buildString {
            var k = i + 1
            var level = 1
            while (k < annot.length) {
                val c = annot[k]
                if (c == '\\' && k + 1 < annot.length) { append(annot[k + 1]); k += 2; continue }
                if (c == '(') level++
                if (c == ')' && --level == 0) break
                append(c)
                k++
            }
        }
    }
}
