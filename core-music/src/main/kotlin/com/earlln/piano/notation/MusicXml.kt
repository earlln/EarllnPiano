package com.earlln.piano.notation

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.ByteArrayInputStream
import java.io.StringReader
import java.io.StringWriter
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

/** A file that is not a score this app can read, with a reason fit to show. */
class NotationFormatException(message: String) : Exception(message)

/**
 * Reading and writing MusicXML: the plain `.musicxml` text and the zipped `.mxl` that
 * recognisers such as Audiveris write. Nothing here is fetched from the network: the DTD a
 * MusicXML file names is never loaded.
 */
object MusicXml {

    /** The score text in [bytes], unzipping an `.mxl` first. */
    fun text(bytes: ByteArray): String {
        if (bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) return unzip(bytes)
        return String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
    }

    /**
     * The MusicXML score in [text], which may be a file's text or a chat answer copied whole:
     * Markdown code fences and words before and after the score are left out. Throws
     * [NotMusicXmlException] when there is no score, or it does not reach its end (an answer
     * cut short).
     */
    fun extract(text: String): String {
        val t = text.removePrefix("\uFEFF").lines()
            .filterNot { it.trimStart().startsWith("```") }
            .joinToString("\n")
        val root = Regex("<score-(partwise|timewise)\\b").find(t)
            ?: throw NotMusicXmlException("MusicXML 악보 데이터를 찾지 못했습니다. <score-partwise>로 시작하는 데이터를 넣어 주세요.")
        val close = "</score-${root.groupValues[1]}>"
        val end = t.lastIndexOf(close)
        if (end < root.range.first) {
            throw NotMusicXmlException(
                "악보 데이터가 끝까지 오지 않았습니다 ($close 없음). 답이 중간에 끊겼다면 \"이어서\"라고 해서 나머지를 받은 뒤, 전부 이어 붙여 넣어 주세요.",
            )
        }
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" + t.substring(root.range.first, end + close.length)
    }

    fun parse(text: String): Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isValidating = false
            for (feature in listOf(
                "http://apache.org/xml/features/nonvalidating/load-external-dtd",
                "http://xml.org/sax/features/external-general-entities",
                "http://xml.org/sax/features/external-parameter-entities",
            )) {
                runCatching { setFeature(feature, false) }
            }
        }
        val builder = factory.newDocumentBuilder()
        builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
        val doc = try {
            builder.parse(InputSource(StringReader(text)))
        } catch (e: Exception) {
            throw NotationFormatException("악보 파일을 읽을 수 없습니다: ${e.message}")
        }
        when (doc.documentElement?.tagName) {
            "score-partwise" -> Unit
            "score-timewise" -> throw NotationFormatException("timewise 형식의 MusicXML은 아직 지원하지 않습니다.")
            else -> throw NotationFormatException("MusicXML 악보가 아닙니다.")
        }
        return doc
    }

    fun write(doc: Document): String {
        val transformer = TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.ENCODING, "UTF-8")
            setOutputProperty(OutputKeys.INDENT, "no")
            doc.doctype?.let { type ->
                type.publicId?.let { setOutputProperty(OutputKeys.DOCTYPE_PUBLIC, it) }
                type.systemId?.let { setOutputProperty(OutputKeys.DOCTYPE_SYSTEM, it) }
            }
        }
        val out = StringWriter()
        transformer.transform(DOMSource(doc), StreamResult(out))
        return out.toString()
    }

    private fun unzip(bytes: ByteArray): String {
        val entries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory) entries[entry.name] = zip.readBytes()
            }
        }
        val container = entries["META-INF/container.xml"]?.let { String(it, Charsets.UTF_8) }
        val root = container?.let { Regex("full-path=\"([^\"]+)\"").find(it)?.groupValues?.get(1) }
        val chosen = root?.let { entries[it] }
            ?: entries.entries.firstOrNull { (name, _) ->
                !name.startsWith("META-INF/") && (name.endsWith(".xml") || name.endsWith(".musicxml"))
            }?.value
            ?: throw NotationFormatException("압축된 MusicXML(.mxl) 안에서 악보를 찾지 못했습니다.")
        return String(chosen, Charsets.UTF_8).removePrefix("\uFEFF")
    }
}

// --- Small DOM helpers shared by the notation code -------------------------------------

internal fun Element.childElements(): List<Element> {
    val out = ArrayList<Element>()
    var n: Node? = firstChild
    while (n != null) {
        if (n is Element) out += n
        n = n.nextSibling
    }
    return out
}

internal fun Element.children(name: String): List<Element> = childElements().filter { it.tagName == name }

internal fun Element.child(name: String): Element? = childElements().firstOrNull { it.tagName == name }

internal fun Element.childText(name: String): String? = child(name)?.textContent?.trim()

internal fun Element.addChild(name: String, text: String? = null): Element {
    val el = ownerDocument.createElement(name)
    if (text != null) el.textContent = text
    appendChild(el)
    return el
}

internal fun Element.remove() {
    parentNode?.removeChild(this)
}

internal fun Element.removeChildren(name: String) {
    children(name).forEach { it.remove() }
}

/** Sets a child's text, creating the child when missing ([order] says where it belongs). */
internal fun Element.setChildText(name: String, text: String, order: List<String>) {
    val existing = child(name)
    if (existing != null) {
        existing.textContent = text
    } else {
        val el = ownerDocument.createElement(name)
        el.textContent = text
        insertInOrder(el, order)
    }
}

/**
 * Inserts [el] where MusicXML's schema wants it among the children: after every child that
 * comes before it in [order], before the first that comes after. Unknown children are skipped.
 */
internal fun Element.insertInOrder(el: Element, order: List<String>) {
    val rank = order.indexOf(el.tagName)
    val after = childElements().firstOrNull { other ->
        val r = order.indexOf(other.tagName)
        r > rank
    }
    if (rank < 0 || after == null) appendChild(el) else insertBefore(el, after)
}

/** Text that holds no whole MusicXML score; the message says why, for the person. */
class NotMusicXmlException(message: String) : IllegalArgumentException(message)
