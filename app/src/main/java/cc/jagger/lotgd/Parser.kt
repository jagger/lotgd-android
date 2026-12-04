package cc.jagger.lotgd

import org.jsoup.Jsoup
import org.jsoup.nodes.Comment
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

data class Seg(
    val text: String,
    val color: Long? = null, // 0xRRGGBB
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val dim: Boolean = false,
    val link: Int? = null, // index into Page.navs: tapping this text follows that link
)

data class Nav(val section: String, val key: String, val label: String, val href: String, val inline: Boolean = false)
data class Field(
    val name: String, val kind: String, val value: String = "",
    val options: List<Pair<String, String>> = emptyList(), val label: String = "",
)
data class Button(val name: String?, val value: String, val label: String)
data class Form(val action: String, val method: String, val fields: List<Field>, val buttons: List<Button>)
data class Stat(val label: String, val value: String)
data class Bar(val percent: Int, val color: String)

data class Page(
    val url: String,
    val title: String,
    val body: List<Seg>,
    val navs: List<Nav>,
    val forms: List<Form>,
    val stats: List<Stat>,
    val bars: Map<String, Bar>,
    val mail: Pair<Int, Int>?,
    val gear: Map<String, Map<String, Int>>,
)

object Colors {
    private val map: Map<String, Long> = mapOf(
        "colDkBlue" to 0x5C7CFA, "colDkGreen" to 0x2F9E44, "colDkCyan" to 0x15AABF, "colDkRed" to 0xC92A2A,
        "colDkMagenta" to 0xAE3EC9, "colDkYellow" to 0xC9A227, "colDkWhite" to 0xCED4DA,
        "colLtBlue" to 0x74C0FC, "colLtGreen" to 0x69DB7C, "colLtCyan" to 0x66D9E8, "colLtRed" to 0xFF6B6B,
        "colLtMagenta" to 0xF783AC, "colLtYellow" to 0xFFE066, "colLtWhite" to 0xFFFFFF, "colLtBlack" to 0x868E96,
        "colDkOrange" to 0xD9480F, "colLtOrange" to 0xFFA94D, "colBlue" to 0x4C6EF5, "colLime" to 0xA9E34B,
        "colXLtGreen" to 0xB2F2BB, "colRose" to 0xFFA8A8, "colBlueViolet" to 0x8A2BE2, "colIceViolet" to 0xE599F7,
        "colLtBrown" to 0xD2B48C, "colDkBrown" to 0xA0642D, "colXLtGray" to 0xDEE2E6, "colLtGray" to 0xADB5BD,
        "colDkGray" to 0x6C757D, "colMdGrey" to 0x909296, "colDkLinkBlue" to 0x1C7ED6, "colLtLinkBlue" to 0x74C0FC,
        "colMdBlue" to 0x4169E1, "colAttention" to 0xFF6B6B, "colWhiteBlack" to 0xFFFFFF,
        "colSaddleBrown" to 0xA0642D, "colBeige" to 0xF5DEB3, "colKhaki" to 0xF0E68C, "colTan" to 0xD2B48C,
    )
    private val byLower = map.mapKeys { it.key.lowercase() }
    fun forClasses(classes: Collection<String>): Long? = classes.firstNotNullOfOrNull { byLower[it.lowercase()] }
}

private val BLOCK = setOf("p", "div", "table", "tr", "center", "h1", "h2", "h3", "h4", "ul", "ol", "li", "hr", "blockquote")
private val SKIP = setOf("script", "style", "noscript", "head", "title", "select", "textarea", "option")
private val BUTTON_TYPES = setOf("submit", "image", "button", "reset")
private val WS = Regex("\\s+")
private val EXTERNAL = Regex("^(#|[a-z][a-z0-9+.-]*:|//)", RegexOption.IGNORE_CASE)

internal fun clean(s: String?) = WS.replace(s ?: "", " ").trim()

private fun isGameLink(a: Element): Boolean {
    val href = a.attr("href").trim()
    return href.isNotEmpty() && !a.hasAttr("target") && !a.hasClass("nav") && !EXTERNAL.containsMatchIn(href)
}

private val NUMERIC = Regex("[\\d,.\\-+%/]+")

private fun isGridDiv(el: Element) = el.normalName() == "div" && el.classNames().any { it.endsWith("grid") }

private class Renderer(val navs: MutableList<Nav>?) {
    val out = ArrayList<Seg>()
    private val consumed = HashSet<Element>()
    private fun plainEnd(): String = out.lastOrNull()?.text ?: ""
    private fun empty() = out.isEmpty()
    fun endsWithBreak() = empty() || plainEnd().endsWith("\n") || plainEnd().endsWith(" ")
    fun newline() { if (!empty() && !plainEnd().endsWith("\n")) out += Seg("\n") }
    fun add(s: String, st: Seg) { out += st.copy(text = s) }

    fun render(node: Element, st: Seg) {
        for (child in node.childNodes()) renderNode(child, st)
    }

    private fun renderNode(child: Node, st: Seg) {
        when (child) {
            is Comment -> {}
            is TextNode -> {
                var s = WS.replace(child.wholeText, " ")
                if (endsWithBreak()) s = s.trimStart()
                if (s.isNotEmpty()) add(s, st)
            }
            is Element -> if (child.normalName() !in SKIP) tag(child, st)
        }
    }

    private fun bar(el: Element): Boolean {
        val inner = el.children().firstOrNull { it.normalName() == "div" } ?: return false
        val ow = Regex("width:\\s*(\\d+)px").find(el.attr("style"))?.groupValues?.get(1)?.toInt() ?: return false
        val iw = Regex("width:\\s*(\\d+)px").find(inner.attr("style"))?.groupValues?.get(1)?.toInt() ?: return false
        if (ow == 0) return false
        val filled = Math.round(10.0 * minOf(iw, ow) / ow).toInt()
        val col = Regex("background-color:\\s*#([0-9a-fA-F]{6})").find(inner.attr("style"))?.groupValues?.get(1)?.toLong(16)
        add("█".repeat(filled), Seg("", col ?: 0x69DB7C))
        add("░".repeat(10 - filled) + " ", Seg("", dim = true))
        return true
    }

    /** Name for a bare "[1]" link in a row (table row or div grid): the row's other cells, first and last. */
    private fun rowLabel(el: Element): String {
        var row = el.parent() ?: return ""
        if (row.normalName() in setOf("td", "th")) row = row.parents().firstOrNull { it.normalName() == "tr" } ?: return ""
        val cells = row.children().filter { it !== el && !it.parents().contains(el) && el.parents().none { p -> p === it } }
        if (cells.size > 8) return ""
        val texts = cells.map { clean(it.text()) }.filter { it.isNotEmpty() }
        if (texts.isEmpty()) return ""
        val name = if (texts.size == 1) texts[0] else "${texts[0]} – ${texts.last()}"
        return if (name.length <= 60) name else name.take(57) + "..."
    }

    /** Data tables (rankings, shop lists): align cells in columns. Tables holding another table are layout. */
    private fun gridTable(table: Element, st: Seg): Boolean {
        if (table.selectFirst("table table") != null || table.select("table").size > 1) return false
        val rows = table.select("tr").map { tr -> tr.children().filter { it.normalName() == "td" || it.normalName() == "th" } }
            .filter { it.isNotEmpty() }
        if (rows.isEmpty() || rows.maxOf { it.size } < 2) return false
        emitGrid(rows, st)
        return true
    }

    /** Modules lay rows out as sibling <div class="x-grid"> rows (the curio shop): align the whole run. */
    private fun divGrid(el: Element, st: Seg): Boolean {
        if (el in consumed) return true
        val run = arrayListOf(el)
        var n: Node? = el.nextSibling()
        while (n != null) {
            if (n is Element) { if (isGridDiv(n)) run += n else break }
            else if (n is TextNode && n.wholeText.isNotBlank()) break
            n = n.nextSibling()
        }
        val rows = run.map { it.children().toList() }
        if (rows.maxOf { it.size } < 2) return false
        consumed.addAll(run)
        emitGrid(rows, st)
        return true
    }

    private fun emitGrid(rows: List<List<Element>>, st: Seg) {
        class Cell(val segs: List<Seg>, val span: Int) { val len get() = segs.sumOf { it.text.length }; val plain get() = segs.joinToString("") { it.text } }
        val grid = rows.map { cells ->
            cells.map { td ->
                val sub = Renderer(navs)
                var cst = st
                Colors.forClasses(td.classNames())?.let { cst = cst.copy(color = it) }
                if (td.normalName() == "td" || td.normalName() == "th") sub.render(td, cst) else sub.tag(td, cst)
                val flat = sub.out.map { it.copy(text = it.text.replace(Regex("\\s*\n\\s*"), " ")) }.filter { it.text.isNotEmpty() }.toMutableList()
                if (flat.isNotEmpty()) flat[0] = flat[0].copy(text = flat[0].text.trimStart())
                if (flat.isNotEmpty()) flat[flat.lastIndex] = flat.last().copy(text = flat.last().text.trimEnd())
                Cell(flat.filter { it.text.isNotEmpty() }, td.attr("colspan").toIntOrNull() ?: 1)
            }
        }
        val widths = HashMap<Int, Int>()
        val numeric = HashMap<Int, Boolean>()
        grid.forEachIndexed { ri, line ->
            var col = 0
            for (c in line) {
                if (c.span == 1) {
                    widths[col] = maxOf(widths[col] ?: 0, c.len)
                    if (ri > 0) numeric[col] = (numeric[col] ?: true) && (c.plain.isBlank() || NUMERIC.matches(c.plain.trim()))
                }
                col += c.span
            }
        }
        newline()
        grid.forEachIndexed { ri, line ->
            var col = 0
            val cur = ArrayList<Seg>()
            line.forEachIndexed { i, c ->
                val pad = if (c.span == 1) (widths[col] ?: 0) - c.len else 0
                val right = c.span == 1 && grid.size > 1 && numeric[col] == true && (ri == 0 || NUMERIC.matches(c.plain.trim()))
                if (right && pad > 0) cur += Seg(" ".repeat(pad))
                cur += c.segs
                if (i != line.lastIndex) cur += Seg(" ".repeat(if (right) 0 else maxOf(pad, 0)) + "  ")
                col += c.span
            }
            out += cur
            out += Seg("\n")
        }
    }

    private fun tag(el: Element, parent: Seg) {
        val name = el.normalName()
        var st = parent
        Colors.forClasses(el.classNames())?.let { st = st.copy(color = it) }
        if (name == "font") Regex("^#([0-9a-fA-F]{6})$").find(el.attr("color"))?.let { st = st.copy(color = it.groupValues[1].toLong(16)) }
        when (name) {
            "b", "strong" -> st = st.copy(bold = true)
            "i", "em" -> st = st.copy(italic = true)
            "u" -> st = st.copy(underline = true)
        }
        when {
            name == "br" -> { out += Seg("\n"); return }
            name == "img" -> return
        }
        if (name == "a" && navs != null && isGameLink(el)) {
            val label = clean(el.text())
            val hot = Regex("^\\[([A-Za-z0-9])\\]\\s*(.*)$").find(label)
            if (hot != null) {
                // a link carrying its own [1]/[H] hotkey is a menu entry, not a numbered in-text link
                val name = hot.groupValues[2].ifEmpty { rowLabel(el) }.ifEmpty { "option ${hot.groupValues[1]}" }
                navs += Nav("", hot.groupValues[1], name, el.attr("href").trim())
                st = st.copy(link = navs.size - 1, color = 0x66D9E8, underline = true)
            } else if (label.isNotEmpty()) {
                navs += Nav("", "", label, el.attr("href").trim(), inline = true)
                st = st.copy(link = navs.size - 1, color = 0x66D9E8, underline = true)
            }
        }
        if (name == "div" && bar(el)) return
        if (name == "table" && gridTable(el, st)) return
        if (name == "div" && isGridDiv(el) && divGrid(el, st)) return
        when (name) {
            "form" -> { newline(); render(el, st); newline(); return }
            "input" -> {
                val kind = el.attr("type").ifEmpty { "text" }.lowercase()
                if (navs != null) return
                if (kind in BUTTON_TYPES) add("<${el.attr("value").ifEmpty { el.attr("alt").ifEmpty { kind } }}> ", Seg("", 0x6C757D))
                else if (kind != "hidden") add("[${el.attr("name").ifEmpty { "?" }}] ", Seg("", 0x6C757D))
                return
            }
            "select", "textarea" -> { if (navs != null) return; add("[${el.attr("name").ifEmpty { "?" }}] ", Seg("", 0x6C757D)); return }
            "td", "th" -> { render(el, st); if (!endsWithBreak()) add("  ", Seg("")); return }
        }
        val block = name in BLOCK
        if (block) newline()
        if (name == "hr") { add("─".repeat(32) + "\n", Seg("", dim = true)); return }
        if (name == "li") add("• ", st)
        render(el, st)
        if (block) newline()
    }
}

/** Render an element to colored segments, squeezing runs of blank lines. */
fun renderText(el: Element, navs: MutableList<Nav>? = null): List<Seg> {
    val r = Renderer(navs)
    r.render(el, Seg(""))
    // squeeze blank-line runs
    val res = ArrayList<Seg>()
    var line = ArrayList<Seg>()
    var blank = false
    fun flush() {
        val text = line.joinToString("") { it.text }
        if (text.isBlank()) {
            if (res.isNotEmpty() && !blank) { res += Seg("\n"); blank = true }
        } else {
            blank = false
            // trim trailing spaces on the line
            while (line.isNotEmpty() && line.last().text.isBlank()) line.removeAt(line.lastIndex)
            if (line.isNotEmpty()) line[line.lastIndex] = line.last().copy(text = line.last().text.trimEnd())
            res += line; res += Seg("\n")
        }
        line = ArrayList()
    }
    for (seg in r.out) {
        val parts = seg.text.split("\n")
        parts.forEachIndexed { i, p ->
            if (i > 0) flush()
            if (p.isNotEmpty()) line += seg.copy(text = p)
        }
    }
    if (line.isNotEmpty()) flush()
    while (res.isNotEmpty() && res.last().text.isBlank()) res.removeAt(res.lastIndex)
    return res
}

fun parseNavs(doc: Element): MutableList<Nav> {
    val navs = ArrayList<Nav>()
    for (cell in doc.select("td.nav")) {
        if (cell.selectFirst("a.nav") == null) continue
        var section = ""
        for (el in cell.select("span, a")) {
            if (el.normalName() == "span" && el.hasClass("navhead")) {
                section = clean(el.text()).trim('—', '-', ' ')
            } else if (el.normalName() == "a" && el.hasClass("nav") && el.hasAttr("href")) {
                var key = el.attr("accesskey")
                if (key.isEmpty()) key = el.selectFirst("span.navhi")?.let { clean(it.text()) } ?: ""
                navs += Nav(section, key.take(1), clean(el.text()), el.attr("href"))
            }
        }
    }
    return navs
}

fun parseForms(root: Element): List<Form> = root.select("form").map { f ->
    val fields = ArrayList<Field>()
    val buttons = ArrayList<Button>()
    val radios = LinkedHashMap<String, Int>() // name -> index into fields
    for (el in f.select("input, select, textarea, button")) {
        val name = el.attr("name").ifEmpty { null }
        when (el.normalName()) {
            "button" -> if (el.attr("type").ifEmpty { "submit" }.lowercase() == "submit")
                buttons += Button(name, el.attr("value"), clean(el.text()).ifEmpty { el.attr("value").ifEmpty { "Submit" } })
            "input" -> {
                val kind = el.attr("type").ifEmpty { "text" }.lowercase()
                if (kind in BUTTON_TYPES) {
                    if (kind == "submit" || kind == "image")
                        buttons += Button(name, el.attr("value"), el.attr("value").ifEmpty { el.attr("alt").ifEmpty { "Submit" } })
                    continue
                }
                if (name == null) continue
                when (kind) {
                    "radio" -> {
                        val v = el.attr("value").ifEmpty { "on" }
                        val lbl = (el.nextSibling() as? TextNode)?.let { clean(it.text()) }.orEmpty().ifEmpty { v }
                        val idx = radios.getOrPut(name) { fields += Field(name, "radio"); fields.lastIndex }
                        val cur = fields[idx]
                        fields[idx] = cur.copy(options = cur.options + (v to lbl), value = if (el.hasAttr("checked")) v else cur.value)
                    }
                    "checkbox" -> {
                        val tr = el.parents().firstOrNull { it.normalName() == "tr" }
                        val row = if (tr != null && tr.parents().contains(f)) clean(tr.text()).take(60) else ""
                        val v = el.attr("value").ifEmpty { "on" }
                        fields += Field(name, "checkbox", if (el.hasAttr("checked")) v else "", listOf(v to "on"), row)
                    }
                    else -> fields += Field(name, if (kind == "hidden" || kind == "password") kind else "text", el.attr("value"))
                }
            }
            "select" -> if (name != null) {
                val opts = el.select("option").map { it.attr("value").ifEmpty { clean(it.text()) }.let { v -> if (it.hasAttr("value")) it.attr("value") else v } to clean(it.text()) }
                val sel = el.selectFirst("option[selected]")
                val v = sel?.let { if (it.hasAttr("value")) it.attr("value") else clean(it.text()) } ?: opts.firstOrNull()?.first ?: ""
                fields += Field(name, "select", v, opts)
            }
            "textarea" -> if (name != null) fields += Field(name, "textarea", el.wholeText())
        }
    }
    val labelled = fields.map { fld ->
        root.ownerDocument()?.selectFirst("label[for=${fld.name}]")?.let { fld.copy(label = clean(it.text())) } ?: fld
    }
    Form(f.attr("action"), f.attr("method").ifEmpty { "get" }.lowercase(), labelled, buttons.ifEmpty { listOf(Button(null, "", "Submit")) })
}

private fun num(s: String?): Int? = Regex("\\d[\\d,]*").find(s ?: "")?.value?.replace(",", "")?.toIntOrNull()

private fun parseBar(cell: Element): Bar? {
    val td = cell.selectFirst("table td[width]") ?: return null
    val m = Regex("^\\s*(\\d+)%\\s*$").find(td.attr("width")) ?: return null
    return Bar(m.groupValues[1].toInt(), td.attr("bgcolor").lowercase())
}

fun parseStats(cell: Element?, bars: MutableMap<String, Bar>): List<Stat> {
    val stats = ArrayList<Stat>()
    if (cell == null) return stats
    for (table in cell.select("table.charinfo")) {
        var pending: String? = null
        val rows = table.select("tr").filter { tr -> tr.parents().firstOrNull { it.normalName() == "table" } == table }
        for (tr in rows) {
            val tds = tr.children().filter { it.normalName() == "td" || it.normalName() == "th" }
            if (tds.isEmpty()) continue
            val first = tds[0]
            if (first.hasClass("charhead")) {
                pending = clean(first.text()).trimEnd(':')
                stats += Stat(pending, "")
            } else if (tds.size == 1) {
                val txt = clean(first.text())
                if (pending != null && txt.isNotEmpty() && stats.isNotEmpty() && stats.last() == Stat(pending, "")) {
                    stats[stats.lastIndex] = Stat(pending, txt)
                }
                pending = null
            } else {
                val label = clean(first.text()).trimEnd(':')
                val value = clean(tds[1].text())
                if (label.isNotEmpty()) {
                    stats += Stat(label, value)
                    parseBar(tds[1])?.let { bars[label] = it }
                }
                pending = null
            }
        }
    }
    if (stats.isNotEmpty()) return stats
    for (tr in cell.select("tr")) {
        val tds = tr.children().filter { it.normalName() == "td" }
        if (tds.size >= 2) {
            val label = clean(tds[0].text()).trimEnd(':')
            if (label.isNotEmpty()) stats += Stat(label, clean(tds[1].text()))
        }
    }
    if (stats.isEmpty()) clean(cell.text()).takeIf { it.isNotEmpty() }?.let { stats += Stat(it, "") }
    return stats
}

private fun readGear(main: Element): Map<String, Map<String, Int>> {
    val cols = mapOf("damage" to "weapon", "defense" to "armor")
    val gear = LinkedHashMap<String, MutableMap<String, Int>>()
    for (head in main.select("tr.trhead")) {
        val names = head.children().map { clean(it.text()).lowercase() }
        val vi = names.indexOfFirst { it in cols }
        val ni = names.indexOf("name")
        if (vi < 0 || ni < 0) continue
        val kind = cols.getValue(names[vi])
        var tr = head.nextElementSibling()
        while (tr != null) {
            val tds = tr.children()
            if (tds.size == names.size) {
                val n = clean(tds[ni].text()); val lv = num(tds[vi].text())
                if (n.isNotEmpty() && lv != null && lv > 0) gear.getOrPut(kind) { LinkedHashMap() }[n] = lv
            }
            tr = tr.nextElementSibling()
        }
    }
    return gear
}

private fun annotateShop(main: Element, stats: List<Stat>, url: String) {
    val gold = stats.firstOrNull { it.label.equals("gold", true) }?.let { num(it.value) } ?: return
    val m = Regex("give you\\s+([\\d,]+)").find(main.text())
    val trade = if (m != null) num(m.groupValues[1]) ?: 0
    else if (url.substringBefore('?').substringAfterLast('/') in setOf("weapons.php", "armor.php")) 0 else return
    val budget = gold + trade
    for (head in main.select("tr.trhead")) {
        val cells = head.children()
        if (cells.isEmpty() || clean(cells.last()!!.text()).lowercase() != "cost") continue
        var tr = head.nextElementSibling()
        while (tr != null) {
            val tds = tr.children()
            val cost = if (tds.size == cells.size) num(tds.last()!!.text()) else null
            if (cost != null && cost > budget) {
                tds.last()!!.appendElement("span").addClass("colLtRed").text(" (need ${"%,d".format(cost - budget)} more)")
            }
            tr = tr.nextElementSibling()
        }
    }
}

private fun readMail(doc: Element): Pair<Int, Int>? {
    val a = doc.selectFirst("a[href^=mail.php]") ?: return null
    val m = Regex("(\\d+)\\D+?(\\d+)").find(a.text()) ?: return null
    return m.groupValues[1].toInt() to m.groupValues[2].toInt()
}

fun parsePage(html: String, url: String = ""): Page {
    val doc = Jsoup.parse(html, url)
    val title = clean(doc.title())
    val head = doc.selectFirst("td.headrow")
    val side = head?.children()?.let { _ -> head.select("td[width=120]").firstOrNull() }
    val main: Element = (if (side != null) head.select("td[width=100%]").firstOrNull() else head) ?: doc.body()
    main.select("div.debug").forEach { d ->
        (d.previousElementSibling()?.takeIf { it.normalName() == "button" })?.remove()
        d.remove()
    }
    main.select("select[name=template]").forEach { s -> s.parents().firstOrNull { it.normalName() == "form" }?.remove() }
    val sideCell = side?.selectFirst("td.nav")
    sideCell?.select("form")?.remove()
    val bars = LinkedHashMap<String, Bar>()
    val stats = parseStats(sideCell, bars)
    val gear = readGear(main)
    annotateShop(main, stats, url)
    val navs = parseNavs(doc)
    val body = renderText(main, navs)
    return Page(url, title, body, navs, parseForms(main), stats, bars, readMail(doc), gear)
}
