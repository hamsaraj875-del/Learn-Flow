package com.example.learnflow

import org.commonmark.Extension
import org.commonmark.ext.autolink.AutolinkExtension
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.safety.Safelist
import kotlin.random.Random
import org.jsoup.parser.Parser as JsoupParser

/** Result of converting one AI message. [html] is sanitized; math is still raw LaTeX in \( \) / \[ \] form. */
data class RenderedContent(val html: String, val hasMath: Boolean)

/**
 * Converts the messy text an LLM backend returns into safe HTML.
 *
 * Order of operations (the order matters):
 *  1. Code (fenced + inline) is cut out and replaced by placeholders.
 *  2. Double-escaped backslashes (\\frac, \\( ...) are collapsed if the whole message is double-escaped.
 *  3. Math ( \( \), \[ \], $ $, $$ $$, bare \begin{env} ) is cut out and replaced by placeholders,
 *     so Markdown can never touch underscores, asterisks, braces or backslashes inside equations.
 *  4. Markdown "repairs" run on the remaining text (bold-wrapped headings, escaped markers, ...).
 *  5. Code is put back, CommonMark (+ tables, strikethrough, autolink) produces HTML.
 *  6. jsoup sanitizes the HTML (no script, no event handlers, no javascript: URLs).
 *  7. Math is put back as HTML-escaped text inside \( \) / \[ \] for MathJax.
 *
 * Thread-safe: holds only immutable, thread-safe parser/renderer/safelist instances.
 */
object AiMarkdownPipeline {

    // ------------------------------------------------------------------ configuration

    /** true: a single newline inside a paragraph becomes <br> (chat-style). false: strict CommonMark. */
    private const val SOFT_LINE_BREAKS = true

    private val extensions: List<Extension> = listOf(
        TablesExtension.create(),
        StrikethroughExtension.create(),
        AutolinkExtension.create()
    )

    private val markdownParser: Parser = Parser.builder()
        .extensions(extensions)
        .build()

    private val htmlRenderer: HtmlRenderer = HtmlRenderer.builder()
        .extensions(extensions)
        .escapeHtml(false) // inline HTML such as <br> is allowed through; jsoup sanitizes afterwards
        .softbreak(if (SOFT_LINE_BREAKS) "<br>\n" else "\n")
        .build()

    private val safelist: Safelist = Safelist.relaxed()
        .addTags("hr", "del", "s", "kbd", "mark", "details", "summary", "figure", "figcaption")
        .addAttributes("code", "class")
        .addAttributes("th", "class", "align", "colspan", "rowspan")
        .addAttributes("td", "class", "align", "colspan", "rowspan")
        .removeProtocols("a", "href", "ftp")
        .removeProtocols("img", "src", "http") // https only (WebView blocks mixed content anyway)
        .addEnforcedAttribute("a", "rel", "noopener noreferrer")

    private val topLevelEnvs = setOf(
        "align", "align*", "equation", "equation*", "gather", "gather*",
        "multline", "multline*", "flalign", "flalign*", "eqnarray", "eqnarray*"
    )

    private val bareEnvs = topLevelEnvs + setOf(
        "aligned", "alignedat", "gathered", "split", "multlined", "cases", "dcases", "rcases",
        "array", "subarray", "matrix", "pmatrix", "bmatrix", "Bmatrix", "vmatrix", "Vmatrix", "smallmatrix"
    )

    // ------------------------------------------------------------------ public API

    fun convert(raw: String): RenderedContent {
        val ctx = Ctx(newNonce())
        var text = raw.replace("\r\n", "\n").replace('\r', '\n').removePrefix("\uFEFF")
        text = protectCode(text, ctx)
        text = fixDoubleEscaping(text)
        text = extractMath(text, ctx)
        text = fixMarkdown(text)
        text = restoreCode(text, ctx)

        val rawHtml = htmlRenderer.render(markdownParser.parse(text))
        val safeHtml = sanitize(rawHtml)
        return RenderedContent(restoreMath(safeHtml, ctx), ctx.math.isNotEmpty())
    }

    // ------------------------------------------------------------------ placeholder bookkeeping

    private class MathItem(val tex: String, val display: Boolean, val bare: Boolean)

    private class Ctx(val nonce: String) {
        val blocks = ArrayList<String>()
        val inline = ArrayList<String>()
        val math = ArrayList<MathItem>()
        fun blockToken(i: Int) = "ZZLFB${nonce}N${i}ZZ"
        fun inlineToken(i: Int) = "ZZLFI${nonce}N${i}ZZ"
        fun mathToken(i: Int) = "ZZLFM${nonce}N${i}ZZ"
    }

    private fun newNonce(): String = buildString {
        repeat(6) { append('a' + Random.nextInt(26)) }
    }

    // ------------------------------------------------------------------ step 1: code protection

    private val fenceStart = Regex("^([ \\t]*)(`{3,}|~{3,})(.*)$")

    private fun protectCode(input: String, ctx: Ctx): String {
        val lines = input.split("\n")
        val out = StringBuilder(input.length + 64)
        val chunk = StringBuilder()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val m = fenceStart.matchEntire(line)
            val fenceChar = m?.groupValues?.get(2)?.get(0)
            val validFence = m != null && fenceChar != null && !m.groupValues[3].contains(fenceChar)
            if (!validFence || m == null || fenceChar == null) {
                chunk.append(line).append('\n')
                i++
                continue
            }

            out.append(protectInlineCode(chunk.toString(), ctx))
            chunk.setLength(0)

            val indent = m.groupValues[1]
            val fence = m.groupValues[2]
            val block = StringBuilder(line)
            var j = i + 1
            var closed = false
            while (j < lines.size) {
                val l = lines[j]
                block.append('\n').append(l)
                j++
                if (isClosingFence(l, fenceChar, fence.length)) {
                    closed = true
                    break
                }
            }
            if (!closed) block.append('\n').append(indent).append(fence) // unterminated (e.g. truncated) block

            val idx = ctx.blocks.size
            ctx.blocks.add(block.toString())
            out.append('\n').append(ctx.blockToken(idx)).append("\n\n")
            i = j
        }
        out.append(protectInlineCode(chunk.toString(), ctx))
        return out.toString()
    }

    private fun isClosingFence(line: String, ch: Char, minLen: Int): Boolean {
        val t = line.trim()
        return t.length >= minLen && t.all { it == ch }
    }

    private fun protectInlineCode(s: String, ctx: Ctx): String {
        if (s.indexOf('`') < 0) return s
        val n = s.length
        val out = StringBuilder(n)
        var i = 0
        while (i < n) {
            val c = s[i]
            if (c == '\\' && i + 1 < n) {
                out.append(c).append(s[i + 1])
                i += 2
                continue
            }
            if (c != '`') {
                out.append(c)
                i++
                continue
            }
            var run = 0
            while (i + run < n && s[i + run] == '`') run++
            val close = findClosingRun(s, i + run, run)
            if (close < 0) {
                out.append(s, i, i + run)
                i += run
                continue
            }
            val span = s.substring(i, close + run)
            if (span.contains("\n\n")) {
                out.append(s, i, i + run)
                i += run
                continue
            }
            val idx = ctx.inline.size
            ctx.inline.add(span)
            out.append(ctx.inlineToken(idx))
            i = close + run
        }
        return out.toString()
    }

    private fun findClosingRun(s: String, from: Int, run: Int): Int {
        val n = s.length
        var i = from
        while (i < n) {
            if (s[i] == '`') {
                var r = 0
                while (i + r < n && s[i + r] == '`') r++
                if (r == run) return i
                i += r
            } else {
                i++
            }
        }
        return -1
    }

    private fun restoreCode(text: String, ctx: Ctx): String {
        if (ctx.blocks.isEmpty() && ctx.inline.isEmpty()) return text
        val blockRe = Regex("ZZLFB" + ctx.nonce + "N(\\d+)ZZ")
        val inlineRe = Regex("ZZLFI" + ctx.nonce + "N(\\d+)ZZ")
        val restoredLines = text.split("\n").map { line ->
            val m = blockRe.matchEntire(line.trim())
            if (m != null) maybeDecodeEntities(ctx.blocks[m.groupValues[1].toInt()]) else line
        }
        val joined = restoredLines.joinToString("\n")
        return inlineRe.replace(joined) { m -> maybeDecodeEntities(ctx.inline[m.groupValues[1].toInt()]) }
    }

    /** Code that was double-escaped by the backend (contains &lt; but no real < or >) is decoded. */
    private fun maybeDecodeEntities(code: String): String {
        if (code.indexOf('&') < 0) return code
        if (code.indexOf('<') >= 0 || code.indexOf('>') >= 0) return code
        return decodeEntities(code)
    }

    // ------------------------------------------------------------------ step 2: double-escaped backslashes

    private val singleBackslashCommand = Regex("""(?<!\\)\\[A-Za-z]{2,}""")
    private val doubleBackslashCommand = Regex("""\\\\[A-Za-z]{2,}""")
    private val doubleBackslashDelimiter = Regex("""\\\\[()\[\]]""")

    /**
     * If the message has LaTeX commands but none with a single backslash (\\frac, \\( ...), the backend
     * escaped everything twice: collapse every pair of backslashes. Normal LaTeX (which always has
     * single-backslash commands) is never touched, so real "\\" line breaks stay intact.
     */
    private fun fixDoubleEscaping(t: String): String {
        if (t.indexOf("\\\\") < 0) return t
        val doubled = doubleBackslashCommand.findAll(t).count() + doubleBackslashDelimiter.findAll(t).count()
        if (doubled == 0) return t
        if (singleBackslashCommand.containsMatchIn(t)) return t
        return t.replace("\\\\", "\\")
    }

    // ------------------------------------------------------------------ step 3: math extraction

    private val topLevelEnvRegex = Regex("""^\\begin\{([A-Za-z*]+)\}[\s\S]*\\end\{\1\}$""")
    private val brTag = Regex("(?i)<br\\s*/?>")

    private fun extractMath(s: String, ctx: Ctx): String {
        val n = s.length
        val out = StringBuilder(n)
        var i = 0
        while (i < n) {
            val c = s[i]

            if (c == '\\' && i + 1 < n) {
                val d = s[i + 1]
                if (d == '[') {
                    val end = indexOfUnescaped(s, "\\]", i + 2)
                    if (end >= 0) {
                        out.append(addMath(ctx, s.substring(i + 2, end), true))
                        i = end + 2
                        continue
                    }
                } else if (d == '(') {
                    val end = indexOfUnescaped(s, "\\)", i + 2)
                    if (end >= 0 && !s.substring(i + 2, end).contains("\n\n")) {
                        out.append(addMath(ctx, s.substring(i + 2, end), false))
                        i = end + 2
                        continue
                    }
                } else if (d == '$') {
                    out.append('\\').append('$') // escaped dollar: literal in Markdown, never math
                    i += 2
                    continue
                } else if (s.startsWith("\\begin{", i)) {
                    val end = findBareEnvironment(s, i)
                    if (end > i) {
                        out.append(addMath(ctx, s.substring(i, end), true))
                        i = end
                        continue
                    }
                }
                out.append(c).append(d) // copy the pair so "\\" never starts a delimiter
                i += 2
                continue
            }

            if (c == '$') {
                if (i + 1 < n && s[i + 1] == '$') {
                    val end = s.indexOf("\$\$", i + 2)
                    if (end >= 0 && !s.substring(i + 2, end).contains("\n\n")) {
                        out.append(addMath(ctx, s.substring(i + 2, end), true))
                        i = end + 2
                    } else {
                        out.append("\$\$")
                        i += 2
                    }
                    continue
                }
                val end = findInlineDollarEnd(s, i)
                if (end > i) {
                    out.append(addMath(ctx, s.substring(i + 1, end), false))
                    i = end + 1
                    continue
                }
            }

            out.append(c)
            i++
        }
        return out.toString()
    }

    private fun addMath(ctx: Ctx, rawTex: String, display: Boolean): String {
        val tex = brTag.replace(decodeEntities(rawTex), " ").trim()
        if (tex.isEmpty()) return ""
        val env = topLevelEnvRegex.find(tex)
        val bare = display && env != null && env.groupValues[1] in topLevelEnvs
        val idx = ctx.math.size
        ctx.math.add(MathItem(tex, display, bare))
        return ctx.mathToken(idx)
    }

    private fun restoreMath(html: String, ctx: Ctx): String {
        if (ctx.math.isEmpty()) return html
        val re = Regex("ZZLFM" + ctx.nonce + "N(\\d+)ZZ")
        return re.replace(html) { m ->
            val item = ctx.math[m.groupValues[1].toInt()]
            val tex = escapeHtml(item.tex)
            when {
                item.bare -> tex
                item.display -> "\\[" + tex + "\\]"
                else -> "\\(" + tex + "\\)"
            }
        }
    }

    /** Index of [token] whose first backslash is not itself escaped by a preceding backslash. */
    private fun indexOfUnescaped(s: String, token: String, from: Int): Int {
        var idx = s.indexOf(token, from)
        while (idx >= 0) {
            var k = 0
            var p = idx - 1
            while (p >= 0 && s[p] == '\\') {
                k++
                p--
            }
            if (k % 2 == 0) return idx
            idx = s.indexOf(token, idx + 1)
        }
        return -1
    }

    /** Pandoc-style rules so "costs $5 and $10" is not math: no space after the opener or before the closer. */
    private fun findInlineDollarEnd(s: String, open: Int): Int {
        val n = s.length
        if (open + 1 >= n || s[open + 1].isWhitespace()) return -1
        val limit = minOf(n, open + 1500)
        var j = open + 1
        while (j < limit) {
            val ch = s[j]
            if (ch == '\\') {
                j += 2
                continue
            }
            if (ch == '\n' && j + 1 < n && s[j + 1] == '\n') return -1
            if (ch == '$') {
                if (s[j - 1].isWhitespace()) return -1
                if (j + 1 < n && s[j + 1].isDigit()) return -1
                return j
            }
            j++
        }
        return -1
    }

    /** End index (exclusive) of a bare \begin{env}...\end{env} starting at [start], or -1. */
    private fun findBareEnvironment(s: String, start: Int): Int {
        val nameStart = start + 7 // length of "\begin{"
        val nameEnd = s.indexOf('}', nameStart)
        if (nameEnd < 0) return -1
        val name = s.substring(nameStart, nameEnd)
        if (name !in bareEnvs) return -1
        val beginTag = "\\begin{" + name + "}"
        val endTag = "\\end{" + name + "}"
        var depth = 1
        var pos = nameEnd + 1
        while (depth > 0) {
            val nb = s.indexOf(beginTag, pos)
            val ne = s.indexOf(endTag, pos)
            if (ne < 0) return -1
            if (nb in 0 until ne) {
                depth++
                pos = nb + beginTag.length
            } else {
                depth--
                pos = ne + endTag.length
            }
        }
        return pos
    }

    // ------------------------------------------------------------------ step 4: markdown repairs

    private val brEscaped = Regex("(?i)&lt;br\\s*/?&gt;")
    private val spaceEntity = Regex("&#x0*20;|&#0*32;", RegexOption.IGNORE_CASE)
    private val boldHeading = Regex("""^\s*(?:\*\*|__)\s*(#{1,6})\s+(.+?)\s*$""")
    private val hashNoSpace = Regex("""^(\s{0,3})(#{2,6})(?=[^\s#])""")
    private val bulletGlyph = Regex("^(\\s*)[•●▪◦‣∙·]\\s+")
    private val escLead = Regex("""^(\s*)\\([#>+*\-])""")
    private val escOrdered = Regex("""^(\s*\d+)\\\.""")
    private val escBold = Regex("""\\\*\\\*(.+?)\\\*\\\*""")
    private val fullBold = Regex("""^\s*\*\*(?!\*)(.+?)\*\*\s*$""")
    private val hrLine = Regex("""^\s{0,3}([-*_])(?:\s*\1){2,}\s*$""")
    private val tableDelim = Regex("""^\s*\|?\s*:?-{2,}:?\s*(?:\|\s*:?-{2,}:?\s*)*\|?\s*$""")
    private val listItem = Regex("""^(\s*)([-*+]|\d{1,9}[.)])(\s+)(\S.*)$""")

    private fun fixMarkdown(input: String): String {
        var t = brEscaped.replace(input, "<br>")
        t = spaceEntity.replace(t, " ")
        val lines = t.split("\n").map { rewriteLine(it.replace("\t", "    ")) }
        val unwrapped = unwrapBoldParagraphs(lines)
        val spaced = fixBlockSpacing(unwrapped)
        return normalizeListNesting(spaced).joinToString("\n")
    }

    private fun rewriteLine(original: String): String {
        var line = original

        // "**## Title**" -> "## Title"
        val hm = boldHeading.matchEntire(line)
        if (hm != null) {
            val title = hm.groupValues[2].trim().removeSuffix("**").removeSuffix("__").trim()
            line = hm.groupValues[1] + " " + title
        }
        // "###Title" -> "### Title"
        line = hashNoSpace.replace(line) { it.groupValues[1] + it.groupValues[2] + " " }
        // "• item" -> "- item"
        line = bulletGlyph.replace(line) { it.groupValues[1] + "- " }
        // "\# Title", "\- item", "1\. item" -> unescaped
        line = escLead.replace(line) { it.groupValues[1] + it.groupValues[2] }
        line = escOrdered.replace(line) { it.groupValues[1] + "." }
        // "\*\*bold\*\*" -> "**bold**"
        if (line.contains("\\*\\*")) {
            line = escBold.replace(line) { "**" + it.groupValues[1] + "**" }
        }
        return line
    }

    private fun isFullBold(line: String): Boolean =
        fullBold.matchEntire(line) != null && line.split("**").size == 3

    private fun isStructuralLine(line: String): Boolean {
        val t = line.trim()
        return t.isEmpty() ||
                t.startsWith("#") ||
                t.contains('|') ||
                t.startsWith("ZZLFB") ||
                hrLine.matches(line) ||
                listItem.matches(line)
    }

    /**
     * Some backends wrap every line in ** **. If most paragraph lines are fully bold, the long /
     * sentence-like ones (or pure-math ones) are unwrapped; short labels such as "**Problem:**" stay bold.
     */
    private fun unwrapBoldParagraphs(lines: List<String>): List<String> {
        var candidates = 0
        var bold = 0
        for (l in lines) {
            if (isStructuralLine(l)) continue
            candidates++
            if (isFullBold(l)) bold++
        }
        if (candidates < 4 || bold * 2 < candidates) return lines
        return lines.map { l ->
            if (!isFullBold(l)) return@map l
            val inner = fullBold.matchEntire(l)?.groupValues?.get(1)?.trim().orEmpty()
            if (inner.isEmpty()) return@map l
            val sentenceLike = inner.length >= 50 || inner.last() in ".,;?!)"
            if (sentenceLike || inner.contains("ZZLFM")) inner else l
        }
    }

    /** Blank lines before horizontal rules / tables and after tables, so they are never mis-parsed. */
    private fun fixBlockSpacing(lines: List<String>): List<String> {
        val out = ArrayList<String>(lines.size + 8)
        var inTable = false
        for (line in lines) {
            if (line.isBlank()) {
                inTable = false
                out.add(line)
                continue
            }
            if (line.contains('|') && !inTable && tableDelim.matches(line)) {
                val headerIdx = out.size - 1
                if (headerIdx >= 0 && out[headerIdx].contains('|')) {
                    if (headerIdx >= 1 && out[headerIdx - 1].isNotBlank() && !out[headerIdx - 1].contains('|')) {
                        out.add(headerIdx, "")
                    }
                    inTable = true
                }
                out.add(line)
                continue
            }
            if (inTable && !line.contains('|')) {
                out.add("")
                inTable = false
            }
            if (hrLine.matches(line) && out.isNotEmpty() && out.last().isNotBlank()) {
                out.add("") // otherwise "text\n---" becomes a setext heading
            }
            out.add(line)
        }
        return out
    }

    /** Nested items indented less than the parent's content column (2 spaces under "1. ") are re-indented. */
    private fun normalizeListNesting(lines: List<String>): List<String> {
        val out = ArrayList<String>(lines.size)
        val stack = ArrayList<IntArray>() // each: [indent, contentOffset]
        for (line in lines) {
            if (line.isBlank()) {
                out.add(line)
                continue
            }
            val m = listItem.matchEntire(line)
            if (m == null) {
                val trimmed = line.trimStart()
                val indent = line.length - trimmed.length
                if (indent == 0 && !trimmed.startsWith("ZZLFB")) stack.clear()
                out.add(line)
                continue
            }
            var indent = m.groupValues[1].length
            while (stack.isNotEmpty() && indent <= stack[stack.size - 1][0]) {
                stack.removeAt(stack.size - 1)
            }
            if (stack.isNotEmpty() && indent < stack[stack.size - 1][1]) {
                indent = stack[stack.size - 1][1]
            }
            val marker = m.groupValues[2]
            val gap = m.groupValues[3]
            stack.add(intArrayOf(indent, indent + marker.length + minOf(gap.length, 4)))
            out.add(" ".repeat(indent) + marker + gap + m.groupValues[4])
        }
        return out
    }

    // ------------------------------------------------------------------ step 6: sanitizing

    private val textAlign = Regex("text-align\\s*:\\s*(left|right|center)", RegexOption.IGNORE_CASE)

    private fun sanitize(html: String): String {
        val doc = Jsoup.parseBodyFragment(html)
        doc.outputSettings().prettyPrint(false)
        // CommonMark tables may emit style="text-align:..."; convert to the safelisted align attribute.
        for (cell in doc.select("th[style],td[style]")) {
            val m = textAlign.find(cell.attr("style"))
            if (m != null) cell.attr("align", m.groupValues[1].lowercase())
            cell.removeAttr("style")
        }
        val settings = Document.OutputSettings().prettyPrint(false)
        return Jsoup.clean(doc.body().html(), "", safelist, settings)
    }

    // ------------------------------------------------------------------ helpers

    private val entityRegex = Regex("&(?:#[xX][0-9a-fA-F]+|#[0-9]+|[A-Za-z][A-Za-z0-9]{1,31});")

    /** Decodes only well-formed entities that end in ';' (so a LaTeX "&=" or "a&b" is never altered). */
    private fun decodeEntities(s: String): String {
        if (s.indexOf('&') < 0) return s
        return entityRegex.replace(s) { m -> JsoupParser.unescapeEntities(m.value, false) }
    }

    private fun escapeHtml(s: String): String {
        val sb = StringBuilder(s.length + 16)
        for (ch in s) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&#39;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}