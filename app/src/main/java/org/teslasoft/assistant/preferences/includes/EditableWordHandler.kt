package org.teslasoft.assistant.preferences.includes

import org.teslasoft.assistant.preferences.documents.DocumentMarkdown
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

/** Streams Word parts in dependency order. No relationship is dereferenced. */
internal class EditableWordHandler(private val write: (String) -> Unit) : DefaultHandler() {
    private val styles = mutableMapOf<String, MutableMap<String, String>>()
    private val defaults = mutableMapOf<String, String>()
    private val links = mutableMapOf<String, String>()
    private val numbering = mutableMapOf<String, String>()
    private val formats = mutableMapOf<Pair<String, String>, String>()
    private var abstractId = ""
    private var numId = ""
    private var level = ""
    private var style: MutableMap<String, String>? = null
    private var defaultStyle = ""
    private val paragraph = mutableMapOf<String, String>()
    private val run = mutableMapOf<String, String>()
    private var properties: MutableMap<String, String>? = null
    private var reading = false
    private var started = false
    private var link: String? = null
    private var inRun = false
    private var table = false
    private var firstRow = true
    private var span = 1
    private val separators = mutableListOf<String>()
    private var cellParagraph = false
    private var firstBlock = true
    var reduced = false
        private set

    private fun applyStyle(id: String, target: MutableMap<String, String>) {
        val seen = hashSetOf<String>()
        var current = id
        val chain = mutableListOf<Map<String,String>>()
        while (current.isNotEmpty()) {
            if (!seen.add(current) || chain.size >= 64) { reduced = true; break }
            val entry = styles[current] ?: break
            chain.add(entry)
            current = entry["basedOn"].orEmpty()
        }
        chain.asReversed().forEach { target.putAll(it) }
    }

    private fun resolved(): MutableMap<String, String> {
        val values = defaults.toMutableMap()
        applyStyle(defaultStyle, values)
        applyStyle(paragraph["pStyle"].orEmpty(), values)
        values.putAll(paragraph)
        applyStyle(run["rStyle"].orEmpty(), values)
        values.putAll(run)
        return values
    }

    private var lineStart = true

    private fun begin() {
        if (started) return
        started = true
        lineStart = !table
        if (!firstBlock && !table) write("\n\n")
        firstBlock = false
        val p = resolved()
        val heading = p["outlineLvl"]?.toIntOrNull()?.plus(1)
            ?: p["pStyle"]?.lowercase()?.removePrefix("heading")?.toIntOrNull()
        if (heading != null && heading in 1..6) {
            write("#".repeat(heading) + " ")
            lineStart = false
        }
        val number = p["numId"]
        if (number != null && number != "0") {
            val depth = p["ilvl"] ?: "0"
            write("    ".repeat(depth.toIntOrNull()?.coerceIn(0, 8) ?: 0))
            write(if (formats[numbering[number].orEmpty() to depth] == "bullet") "- " else "1. ")
            lineStart = false
        }
    }

    // A Word run can end mid-word. Keep matching Markdown delimiters open
    // across runs and defer trailing spaces until their position is known.
    private var openMark = ""
    private val spaces = StringBuilder()

    private fun closeMark() {
        if (openMark.isNotEmpty()) write(openMark.reversed())
        openMark = ""
        if (spaces.isNotEmpty()) write(spaces.toString())
        spaces.clear()
    }

    private fun advanceLineStart(raw: String) {
        val lastNewline = raw.lastIndexOf('\n')
        val tail = if (lastNewline >= 0) {
            lineStart = true
            raw.substring(lastNewline + 1)
        } else raw
        if (!lineStart) return
        if (tail.any { it != ' ' && it != '\t' && it != '\r' && it !in '0'..'9' }) lineStart = false
    }

    private fun emitRun(mark: String, raw: String) {
        if (mark != openMark) closeMark()
        if (mark.isEmpty()) {
            write(DocumentMarkdown.escapeImport(raw, atLineStart = lineStart, splitRuns = true))
            advanceLineStart(raw)
            return
        }
        if (raw.isBlank()) {
            if (openMark.isEmpty()) write(raw) else spaces.append(raw)
            advanceLineStart(raw)
            return
        }
        if (spaces.isNotEmpty()) write(spaces.toString())
        spaces.clear()
        val leading = raw.takeWhile { it.isWhitespace() }
        if (leading.isNotEmpty()) write(leading)
        if (openMark.isEmpty()) {
            write(mark)
            openMark = mark
        }
        lineStart = false
        write(DocumentMarkdown.escapeImport(raw.trim(), atLineStart = false, splitRuns = true))
        spaces.append(raw.takeLastWhile { it.isWhitespace() })
    }

    private val content = StringBuilder()
    override fun startElement(uri: String?, local: String, qName: String?, a: Attributes) {
        fun attr(key: String): String? = (0 until a.length).firstOrNull { a.getLocalName(it) == key }
            ?.let { a.getValue(it) }
        val v = attr("val") ?: "1"
        when (local) {
            "Relationship" -> {
                val url = attr("Target").orEmpty()
                if (attr("Type")?.endsWith("/hyperlink") == true &&
                    (url.startsWith("https://") || url.startsWith("http://")) &&
                    url.none { it.isWhitespace() || it in "()<>\\" }
                ) links[attr("Id").orEmpty()] = url
            }
            "abstractNum" -> abstractId = attr("abstractNumId").orEmpty()
            "lvl" -> level = attr("ilvl").orEmpty()
            "numFmt" -> formats[abstractId to level] = v
            "num" -> numId = attr("numId").orEmpty()
            "abstractNumId" -> numbering[numId] = v
            "style" -> {
                val id = attr("styleId").orEmpty()
                style = styles.getOrPut(id) { mutableMapOf() }
                if (attr("type") == "paragraph" && attr("default") == "1") defaultStyle = id
            }
            "basedOn" -> style?.put(local, v)
            "docDefaults" -> style = defaults
            "p" -> {
                if (table && cellParagraph) { write(" "); reduced = true }
                cellParagraph = table
                paragraph.clear()
                run.clear()
                started = false
            }
            "r" -> { run.clear(); inRun = true; content.clear() }
            "pPr", "rPr" -> properties = style ?: if (inRun) run else paragraph
            "pStyle", "rStyle", "jc", "b", "i", "strike", "vertAlign", "numId", "ilvl", "outlineLvl" -> properties?.put(local, v)
            "t" -> reading = inRun
            "tab" -> if (inRun) content.append('\t')
            "br", "cr" -> if (inRun) {
                if (table) {
                    content.append(' ')
                    reduced = true
                } else content.append("  \n")
            }
            "hyperlink" -> {
                closeMark()
                begin()
                link = links[attr("id")]
                if (link != null) {
                    write("[")
                    lineStart = false
                } else reduced = true
            }
            "tbl" -> {
                require(!table)
                if (!firstBlock) write("\n\n")
                firstBlock = false
                table = true
                firstRow = true
            }
            "tr" -> { separators.clear(); write("|") }
            "tc" -> { span = 1; cellParagraph = false; write(" ") }
            "gridSpan" -> if (table) {
                span = v.toInt().also { require(it in 1..16384) }
            }
            "drawing", "pict", "object", "u", "highlight", "footnoteReference", "vMerge" -> reduced = true
        }
    }

    override fun characters(ch: CharArray, start: Int, length: Int) {
        if (!reading) return
        if (!table) content.append(ch, start, length)
        else for (i in start until start + length) {
            if (ch[i] == '\n' || ch[i] == '\r') {
                content.append(' ')
                reduced = true
            } else content.append(ch[i])
        }
    }

    override fun endElement(uri: String?, local: String, qName: String?) {
        when (local) {
            "style", "docDefaults" -> style = null
            "pPr", "rPr" -> properties = null
            "t" -> reading = false
            "hyperlink" -> { closeMark(); link?.let { write("]($it)") }; link = null }
            "r" -> {
                inRun = false
                if (content.isEmpty()) return
                begin()
                val p = resolved()
                val raw = content.toString()
                fun on(key: String) = p[key]?.lowercase() !in listOf(null, "0", "false", "off")
                val mark = (if (p["vertAlign"] == "superscript") "^" else "") +
                    (if (on("strike")) "~~" else "") +
                    (if (on("b")) "**" else "") + (if (on("i")) "*" else "")
                emitRun(mark, raw)
            }
            "p" -> {
                closeMark()
                run.clear()
                begin()
                if (!table) when (resolved()["jc"]) {
                    "left", "start" -> write(" {.left}")
                    "right", "end" -> write(" {.right}")
                    "center" -> write(" {.center}")
                    "both" -> write(" {.justify}")
                }
            }
            "tc" -> {
                if (firstRow) {
                    val separator = when (resolved()["jc"]) {
                        "left", "start" -> " :--- |"
                        "right", "end" -> " ---: |"
                        "center" -> " :---: |"
                        else -> " --- |"
                    }
                    repeat(span) { separators.add(separator) }
                }
                write(" " + "|".repeat(span))
            }
            "tr" -> {
                if (firstRow) write("\n|" + separators.joinToString(""))
                firstRow = false
                write("\n")
            }
            "tbl" -> table = false
        }
    }
}
