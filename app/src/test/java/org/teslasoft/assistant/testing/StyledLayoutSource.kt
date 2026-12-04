package org.teslasoft.assistant.testing

import java.io.File
import org.w3c.dom.Element
import org.w3c.dom.Node
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Read a layout contract through the attributes lifted into its shared style.
 *
 * This reads the current production style definitions and dimensions. It never
 * reads the preservation baseline. Only extraction wrappers are folded back
 * into their elements; the original component family and all expectations
 * about values, IDs, child order and behavior remain visible to the contracts.
 */
fun File.readStyledLayoutSource(): String {
    if (!invariantSeparatorsPath.contains("/res/layout")) return readChatSource()
    val resourceDirectory = generateSequence(parentFile) { it.parentFile }
        .first { it.name == "res" }
    val factory = DocumentBuilderFactory.newInstance()
    val stylesDocument = factory.newDocumentBuilder()
        .parse(File(resourceDirectory, "values/themes.xml"))
    val styleNodes = stylesDocument.getElementsByTagName("style")
    val styles = (0 until styleNodes.length).map { styleNodes.item(it) as Element }
        .associateBy { it.getAttribute("name") }
    val dimensionsDocument = factory.newDocumentBuilder()
        .parse(File(resourceDirectory, "values/dimens.xml"))
    val dimensionNodes = dimensionsDocument.getElementsByTagName("dimen")
    val dimensions = (0 until dimensionNodes.length).map { dimensionNodes.item(it) as Element }
        .associate { it.getAttribute("name") to it.textContent }
    val document = factory.newDocumentBuilder().parse(this)
    val result = StringBuilder()

    fun escape(value: String): String = value.replace("&", "&amp;")
        .replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")

    fun render(element: Element, depth: Int) {
        val explicit = linkedMapOf<String, String>()
        for (index in 0 until element.attributes.length) {
            val attribute = element.attributes.item(index)
            explicit[attribute.nodeName] = attribute.nodeValue
        }
        val lifted = linkedMapOf<String, String>()
        var style = explicit["style"].orEmpty().removePrefix("@style/")
        val visited = mutableSetOf<String>()
        val layers = mutableListOf<Element>()
        while (style.startsWith("Widget.App.Preserved.")) {
            check(visited.add(style)) { "Cyclic extraction style: $style" }
            val definition = checkNotNull(styles[style]) { "Missing extraction style: $style" }
            layers += definition
            style = definition.getAttribute("parent").removePrefix("@style/")
        }
        for (definition in layers.asReversed()) {
            for (index in 0 until definition.childNodes.length) {
                val item = definition.childNodes.item(index) as? Element ?: continue
                if (item.tagName != "item") continue
                val name = item.getAttribute("name")
                val attribute = if (name.startsWith("android:")) name else "app:$name"
                var value = item.textContent
                if (value.startsWith("@dimen/preserved_")) {
                    value = checkNotNull(dimensions[value.removePrefix("@dimen/")]) {
                        "Missing extracted dimension: $value"
                    }
                }
                lifted[attribute] = value
            }
        }
        if (layers.isNotEmpty()) {
            explicit.remove("style")
            if (style.isNotEmpty()) explicit["style"] = "@style/$style"
        }
        val attributes = linkedMapOf<String, String>()
        attributes.putAll(lifted)
        attributes.putAll(explicit)
        // Attribute order is immaterial to Android; placing the ID first also
        // makes each element easy for existing structural contracts to isolate.
        val ordered = linkedMapOf<String, String>()
        attributes["android:id"]?.let { ordered["android:id"] = it }
        attributes["style"]?.let { ordered["style"] = it }
        for ((name, value) in attributes) if (name !in ordered) ordered[name] = value
        result.append("    ".repeat(depth)).append('<').append(element.tagName)
        for ((name, value) in ordered) result.append(' ').append(name)
            .append("=\"").append(escape(value)).append('\"')
        val elements = (0 until element.childNodes.length)
            .mapNotNull { element.childNodes.item(it) as? Element }
        if (elements.isEmpty()) {
            result.append(" />\n")
        } else {
            result.append(">\n")
            elements.forEach { render(it, depth + 1) }
            result.append("    ".repeat(depth)).append("</").append(element.tagName).append(">\n")
        }
    }
    render(document.documentElement, 0)
    return result.toString()
}
