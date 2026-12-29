package com.familywardrobe.app.data.order

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Minimal, dependency-free reader for the first worksheet of an .xlsx workbook.
 *
 * Only runs on files the user picked locally. It supports the cell types order exports normally
 * use: shared strings, inline strings, formula string results and numeric/boolean values.
 * Entries are capped to avoid zip bombs; DOCTYPE/external entities are disabled.
 */
internal object OrderXlsxReader {
    private const val MAX_ENTRY_BYTES = 16 * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 64L * 1024 * 1024
    private const val MAX_ENTRIES = 512

    fun readRows(bytes: ByteArray): List<List<String>> {
        val entries = unzip(bytes)
        val shared = entries["xl/sharedStrings.xml"]?.let(::parseSharedStrings).orEmpty()
        val sheetPath = resolveFirstSheetPath(entries)
        val sheetXml = entries[sheetPath]
            ?: entries.entries.firstOrNull { it.key.startsWith("xl/worksheets/") && it.key.endsWith(".xml") }?.value
            ?: throw IllegalArgumentException("XLSX 中未找到工作表，请确认文件是订单导出表格")
        return parseSheet(sheetXml, shared)
    }

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val wanted = mutableMapOf<String, ByteArray>()
        var entryCount = 0
        var total = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entryCount++
                if (entryCount > MAX_ENTRIES) throw IllegalArgumentException("XLSX 文件结构过于复杂，请另存为 CSV 后再导入")
                val name = entry.name.replace('\\', '/')
                val keep = !entry.isDirectory && (
                    name == "xl/workbook.xml" ||
                        name == "xl/_rels/workbook.xml.rels" ||
                        name == "xl/sharedStrings.xml" ||
                        (name.startsWith("xl/worksheets/") && name.endsWith(".xml"))
                    )
                if (keep) {
                    val data = readLimited(zip, name)
                    total += data.size
                    if (total > MAX_TOTAL_BYTES) throw IllegalArgumentException("XLSX 文件解压后过大，请拆分后再导入")
                    wanted[name] = data
                }
            }
        }
        return wanted
    }

    private fun readLimited(zip: ZipInputStream, name: String): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = zip.read(buffer)
            if (read < 0) break
            if (out.size().toLong() + read > MAX_ENTRY_BYTES) {
                throw IllegalArgumentException("XLSX 中的 $name 过大，请拆分后再导入")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun parseXml(bytes: ByteArray): Element {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        runCatching { factory.isXIncludeAware = false }
        runCatching { factory.isExpandEntityReferences = false }
        return factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes)).documentElement
    }

    private fun parseSharedStrings(xml: ByteArray): List<String> {
        val root = parseXml(xml)
        val nodes = root.getElementsByTagName("si")
        val result = ArrayList<String>(nodes.length)
        for (i in 0 until nodes.length) {
            val si = nodes.item(i) as? Element ?: continue
            result += stringItemText(si)
        }
        return result
    }

    /** Concatenates plain `<t>` runs of an `<si>`/`<is>` node, ignoring phonetic hints. */
    private fun stringItemText(parent: Element): String {
        val out = StringBuilder()
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node !is Element) continue
            when (node.tagName) {
                "t" -> out.append(node.textContent.orEmpty())
                "r" -> {
                    val runs = node.childNodes
                    for (j in 0 until runs.length) {
                        val run = runs.item(j)
                        if (run is Element && run.tagName == "t") out.append(run.textContent.orEmpty())
                    }
                }
            }
        }
        return out.toString()
    }

    private fun resolveFirstSheetPath(entries: Map<String, ByteArray>): String {
        val fallback = "xl/worksheets/sheet1.xml"
        return runCatching {
            val workbook = entries["xl/workbook.xml"] ?: return@runCatching fallback
            val sheet = (parseXml(workbook).getElementsByTagName("sheet").item(0) as? Element)
                ?: return@runCatching fallback
            val relId = sheet.getAttribute("r:id").ifBlank { sheet.getAttribute("id") }
            val rels = entries["xl/_rels/workbook.xml.rels"]?.let(::parseXml) ?: return@runCatching fallback
            val relNodes = rels.getElementsByTagName("Relationship")
            var target: String? = null
            for (i in 0 until relNodes.length) {
                val rel = relNodes.item(i) as? Element ?: continue
                if (rel.getAttribute("Id") == relId) {
                    target = rel.getAttribute("Target")
                    break
                }
            }
            if (target.isNullOrBlank()) return@runCatching fallback
            val resolved = if (target.startsWith("/")) target.removePrefix("/") else "xl/$target"
            val normalized = normalizePath(resolved)
            if (entries.containsKey(normalized)) normalized else fallback
        }.getOrDefault(fallback)
    }

    private fun normalizePath(path: String): String {
        val parts = ArrayDeque<String>()
        path.split('/').forEach { part ->
            when (part) {
                "", "." -> Unit
                ".." -> parts.removeLastOrNull()
                else -> parts.addLast(part)
            }
        }
        return parts.joinToString("/")
    }

    private fun parseSheet(xml: ByteArray, shared: List<String>): List<List<String>> {
        val root = parseXml(xml)
        val sheetData = root.getElementsByTagName("sheetData").item(0) as? Element ?: return emptyList()
        val result = mutableListOf<List<String>>()
        val rowNodes = sheetData.childNodes
        for (i in 0 until rowNodes.length) {
            val row = rowNodes.item(i) as? Element ?: continue
            if (row.tagName != "row") continue
            val cells = sortedMapOf<Int, String>()
            var nextCol = 0
            val cellNodes = row.childNodes
            for (j in 0 until cellNodes.length) {
                val cell = cellNodes.item(j) as? Element ?: continue
                if (cell.tagName != "c") continue
                val col = columnIndex(cell.getAttribute("r")) ?: nextCol
                nextCol = col + 1
                val value = when (cell.getAttribute("t")) {
                    "s" -> cell.child("v")?.textContent?.trim()?.toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty()
                    "inlineStr" -> cell.child("is")?.let(::stringItemText).orEmpty()
                    else -> cell.child("v")?.textContent.orEmpty()
                }
                if (value.isNotEmpty()) cells[col] = value
            }
            val width = (cells.keys.maxOrNull() ?: -1) + 1
            result += (0 until width).map { cells[it].orEmpty() }
        }
        return result
    }

    private fun Element.child(tag: String): Element? {
        val children = childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node is Element && node.tagName == tag) return node
        }
        return null
    }

    private fun columnIndex(ref: String): Int? {
        if (ref.isEmpty()) return null
        var index = 0
        var letters = 0
        for (ch in ref) {
            val upper = ch.uppercaseChar()
            if (upper !in 'A'..'Z') break
            index = index * 26 + (upper - 'A' + 1)
            letters++
        }
        return if (letters == 0) null else index - 1
    }
}
