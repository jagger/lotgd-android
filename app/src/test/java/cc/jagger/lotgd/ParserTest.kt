package cc.jagger.lotgd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Counts come from the Python parser (lotgdcli) run over the same saved pages. */
class ParserTest {
    private fun load(name: String) =
        parsePage(javaClass.getResource("/pages/$name.html")!!.readText(), "https://lotgd.example/$name.php")

    private fun check(name: String, navs: Int, forms: Int, stats: Int, title: String) {
        val p = load(name)
        assertEquals("$name navs", navs, p.navs.size)
        assertEquals("$name forms", forms, p.forms.size)
        assertEquals("$name stats", stats, p.stats.size)
        assertEquals("$name title", title, p.title)
        assertTrue("$name body", p.body.isNotEmpty())
    }

    @Test fun forest() = check("forest", 6, 0, 29, "The Forest")
    @Test fun village() = check("village", 32, 1, 29, "Kinhaven Square")
    @Test fun healer() = check("healer", 12, 0, 29, "Healer's Hut")
    @Test fun armor() = check("armor", 15, 0, 29, "Pegasus Armor")

    @Test fun shopNotesMissingGold() {
        val p = load("armor")
        assertTrue(p.gear["armor"]?.isNotEmpty() == true)
        assertTrue(p.body.any { it.text.contains("more)") } || p.gear["armor"]!!.size > 3)
    }

    @Test fun bodyHasColor() = assertTrue(load("village").body.any { it.color != null })
}
