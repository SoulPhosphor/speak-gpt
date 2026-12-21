package org.teslasoft.assistant.preferences.documents

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal object DocumentExport {
    fun write(source: String, format: String, output: OutputStream) {
        when (format) {
            "md" -> output.write(source.toByteArray())
            "txt" -> output.write(DocumentMarkdown.parse(source).text.toByteArray())
            "docx" -> word(DocumentMarkdown.parse(source), output)
            else -> error("Unknown document format")
        }
    }

    private const val WORD = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    private const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val PACKAGE = "http://schemas.openxmlformats.org/package/2006/relationships"

    private fun escape(value: String) = value.filter { it >= ' ' || it == '\t' }
        .replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;")

    private fun word(view: MarkdownView, output: OutputStream) {
        ZipOutputStream(output).use { zip ->
            val writer = zip.bufferedWriter()
            fun part(name: String, body: String) {
                zip.putNextEntry(ZipEntry(name))
                writer.write(body)
                writer.flush()
                zip.closeEntry()
            }
            part("[Content_Types].xml", """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                <Default Extension="xml" ContentType="application/xml"/>
                <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
                <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
                </Types>""")
            part("_rels/.rels", """<Relationships xmlns="$PACKAGE"><Relationship Id="rId1" Type="$REL/officeDocument" Target="word/document.xml"/></Relationships>""")
            val styles = (1..6).joinToString("") { level ->
                """<w:style w:type="paragraph" w:styleId="Heading$level"><w:name w:val="heading $level"/>
                    <w:pPr><w:outlineLvl w:val="${level-1}"/></w:pPr>
                    <w:rPr><w:b/><w:sz w:val="${40-level*3}"/></w:rPr></w:style>"""
            }
            part("word/styles.xml", """<w:styles xmlns:w="$WORD"><w:style w:type="paragraph" w:styleId="Normal" w:default="1"><w:name w:val="Normal"/></w:style>$styles</w:styles>""")
            val links = mutableListOf<String>()
            zip.putNextEntry(ZipEntry("word/document.xml"))
            writer.write("""<w:document xmlns:w="$WORD" xmlns:r="$REL"><w:body>""")
            val blocks = view.blocks.associateBy { view.visual(it.start) }
            val runs = view.spans.sortedBy { it.content }
            val active = mutableListOf<MarkdownSpan>()
            var index = 0
            var start = 0
            while (start <= view.text.length) {
                val newline = view.text.indexOf('\n', start).let { if (it < 0) view.text.length else it }
                val end = if (newline > start && view.text[newline - 1] == '\r') newline - 1 else newline
                val block = blocks[start]
                writer.write("<w:p><w:pPr>")
                if (block != null && block.level > 0) writer.write("""<w:pStyle w:val="Heading${block.level}"/>""")
                block?.alignment?.let {
                    val value = if (it == DocumentAlignment.JUSTIFY) "both" else it.name.lowercase()
                    writer.write("""<w:jc w:val="$value"/>""")
                }
                writer.write("</w:pPr>")
                var pos = start
                while (pos < end) {
                    while (index < runs.size && view.visual(runs[index].content) <= pos) active.add(runs[index++])
                    active.removeAll { view.visual(it.contentEnd) <= pos }
                    val limit = minOf(end, active.minOfOrNull { view.visual(it.contentEnd) } ?: end,
                        runs.getOrNull(index)?.let { view.visual(it.content) } ?: end)
                    val link = active.firstNotNullOfOrNull { it.link }?.takeIf {
                        it.startsWith("https://") || it.startsWith("http://")
                    }
                    if (link != null) {
                        links.add(link)
                        writer.write("""<w:hyperlink r:id="link${links.size}">""")
                    }
                    writer.write("<w:r><w:rPr>")
                    if (active.any { it.format == InlineFormat.BOLD }) writer.write("<w:b/>")
                    if (active.any { it.format == InlineFormat.ITALIC }) writer.write("<w:i/>")
                    if (active.any { it.format == InlineFormat.STRIKE }) writer.write("<w:strike/>")
                    writer.write("""</w:rPr><w:t xml:space="preserve">""")
                    writer.write(escape(view.text.substring(pos,limit)).replace("\t", """</w:t><w:tab/><w:t xml:space="preserve">"""))
                    writer.write("</w:t></w:r>")
                    if (link != null) writer.write("</w:hyperlink>")
                    pos = limit
                }
                writer.write("</w:p>")
                if (newline == view.text.length) break
                start = newline + 1
                // A single blank Markdown separator denotes the paragraph boundary.
                if (block != null && view.text.startsWith("\n", start)) start++
                else if (block != null && view.text.startsWith("\r\n", start)) start += 2
            }
            writer.write("</w:body></w:document>")
            writer.flush()
            zip.closeEntry()
            val relationships = links.mapIndexed { i, url ->
                """<Relationship Id="link${i+1}" Type="$REL/hyperlink" Target="${escape(url)}" TargetMode="External"/>"""
            }.joinToString("")
            part("word/_rels/document.xml.rels", """<Relationships xmlns="$PACKAGE"><Relationship Id="styles" Type="$REL/styles" Target="styles.xml"/>$relationships</Relationships>""")
        }
    }
}
