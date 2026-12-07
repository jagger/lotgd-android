package cc.jagger.lotgd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Counts come from the Python parser (lotgdcli) run over the same saved pages. */
class ParserTest {
    private fun load(name: String) =
        parsePage(javaClass.getResource("/pages/$name.html")!!.readText(), "https://lotgd.example.com/$name.php")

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

    private fun lines(name: String) = load(name).body.joinToString("") { it.text }.split("\n")

    @Test fun hallOfFameTableAligns() {
        val l = lines("hof")
        assertTrue(l.any { it == "   1  Mayor TurdFerguson      9      1      18           14" })
        assertTrue(l.any { it == "Rank  Name                Kills  Level    Days    Best Days" })
        assertEquals(10, load("hof").navs.size)
    }

    @Test fun curioDivGridAligns() {
        val l = lines("curio")
        assertTrue(l.any { it.startsWith("[1]  Box of Dog               Sealed shut") && it.endsWith("750 gold") })
        assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9"), load("curio").navs.map { it.key }.filter { it.length == 1 && it[0].isDigit() })
    }

    @Test fun bodyHasColor() = assertTrue(load("village").body.any { it.color != null })
}

class FarmTest {
    private fun page(vararg labels: String) = Page("u", "t", emptyList(),
        labels.mapIndexed { i, l -> Nav("", "", l, "x$i.php") }, emptyList(), emptyList(), emptyMap(), null, emptyMap())

    @Test fun forestMenu() {
        val a = farmAction(page("(L) Look for Something to Kill", "(T) Go Thrillseeking", "(H) Healer's Hut"), "decline")
        assertTrue(a is FarmStep.Forest)
    }
    @Test fun fightNeedsRun() {
        assertTrue(farmAction(page("(F) Fight", "(R) Run"), "decline") is FarmStep.Fight)
        assertTrue(farmAction(page("(F) Fight"), "decline") is FarmStep.Unknown)
    }
    @Test fun fairyChoice() {
        val p = page("(G) Give her a gem", "(N) Don't give her a gem")
        assertEquals("x1.php", (farmAction(p, "decline") as FarmStep.Fairy).nav.href)
        assertEquals("x0.php", (farmAction(p, "accept") as FarmStep.Fairy).nav.href)
    }
    @Test fun numParses() = assertEquals(1234, farmNum("1,234 gold"))
    @Test fun lowestSkillPicksSmallestLevel() {
        val p = Page("u", "t", emptyList(), listOf(
            Nav("", "", "(F) Fight", "forest.php?op=fight&c=1"),
            Nav("", "", "Poison Blade (2)", "forest.php?op=fight&skill=TS&l=2&c=1"),
            Nav("", "", "Insult (1)", "forest.php?op=fight&skill=TS&l=1&c=1"),
            Nav("", "", "Fancy (5)", "forest.php?op=fight&skill=TS&l=5&c=1")),
            emptyList(), emptyList(), emptyMap(), null, emptyMap())
        assertEquals("forest.php?op=fight&skill=TS&l=1&c=1", lowestSkill(p)!!.href)
    }
}

class NavIconTest {
    private fun icon(href: String, label: String = "x") = navIcon(Nav("", "", label, href))
    @org.junit.Test fun areasAndFightsGetDistinctIcons() {
        val areas = listOf("bank", "inn", "forest", "armor", "weapons", "stables", "pvp", "gypsy").map { icon("$it.php?c=1-2") }
        org.junit.Assert.assertTrue(areas.all { it != null })
        org.junit.Assert.assertEquals(areas.size, areas.toSet().size)
        val fight = listOf("forest.php?op=fight&c=1", "forest.php?op=run&c=1", "forest.php?op=fight&skill=MP&l=1&c=1").map { icon(it) }
        org.junit.Assert.assertEquals(3, fight.toSet().size)
        org.junit.Assert.assertFalse(fight.any { it in areas })
        org.junit.Assert.assertNull(icon("news.php?c=1-2"))
    }
}
