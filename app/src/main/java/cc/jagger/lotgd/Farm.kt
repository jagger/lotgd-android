package cc.jagger.lotgd

/** Port of lotgd_farm from lotgdcli's MCP server: the forest-fight loop. */

data class FarmOpts(
    val kills: Int = 20,
    val mode: String = "look",      // look | thrill | mix
    val fairy: String = "auto",     // decline | accept | auto
    val healBelowPct: Int = 60,
    val skillBelowPct: Int = 50,    // in a fight below this HP%, use the lowest-level special ability on offer
    val maxRequests: Int = 300,
    val keepGems: Int = 1,
    val bankOver: Int? = null,      // gold on hand that triggers a bank trip; null = auto (twice the keep, min 100), 0 = never bank
    val bankKeep: Int? = null,      // gold kept for heals; null = auto (see healReserve)
    val goldGoal: Int = 0,          // stop once this much gold is earned this run (held + banked); 0 = off
    val graveyard: Boolean = false, // torment souls in the graveyard instead of the forest
    val restorePct: Int = 35,       // graveyard: restore soul (costs favor) below this % of max before a torment
)

data class FarmProgress(
    val kills: Int = 0, val fairies: Int = 0, val heals: Int = 0, val thrills: Int = 0,
    val requests: Int = 0, val banked: Int = 0, val skills: Int = 0,
    val status: String = "",       // e.g. waiting to retry after a timeout
    val stop: String? = null,       // null while running
    val summary: String = "",
)

data class Status(
    val hp: Int?, val maxHp: Int?, val gold: Int?, val gems: Int?, val xp: Int?, val turns: Int?,
    val soul: Int? = null, val level: Int? = null, val favor: Int? = null, val torments: Int? = null,
)

internal fun farmNum(text: String?): Int? =
    Regex("-?\\d[\\d,]*").find(text ?: "")?.value?.replace(",", "")?.toIntOrNull()

fun statusOf(p: Page): Status {
    val st = HashMap<String, String>()
    p.stats.forEach { st.putIfAbsent(it.label, it.value) }
    val hp = Regex("\\s*(\\d[\\d,]*)\\s*/\\s*(\\d[\\d,]*)").find(st["Hitpoints"] ?: "")
    return Status(
        hp?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull(),
        hp?.groupValues?.get(2)?.replace(",", "")?.toIntOrNull(),
        farmNum(st["Gold"]), farmNum(st["Gems"]), farmNum(st["Experience"]), farmNum(st["Turns"]),
        farmNum(st["Soulpoints"]), farmNum(st["Level"]), farmNum(st["Favor"]), farmNum(st["Torments"]),
    )
}

private fun navBy(p: Page, pattern: String): Nav? {
    val re = Regex(pattern, RegexOption.IGNORE_CASE)
    return p.navs.firstOrNull { re.containsMatchIn(it.href) }
}

private fun label(n: Nav) = n.label.replace(Regex("^\\(.\\)\\s*"), "").trim()

/** The cheapest special ability offered in a fight (href `op=fight&skill=XX&l=N`, lowest N), or null. */
fun lowestSkill(p: Page): Nav? {
    val re = Regex("op=fight&skill=\\w+&l=(\\d+)")
    return p.navs.mapNotNull { n -> re.find(n.href)?.let { n to it.groupValues[1].toInt() } }.minByOrNull { it.second }?.first
}

/** Gold for a full heal: stock LoTGD charges ln(level) * (missing HP + 10). */
fun healCost(level: Int, missingHp: Int): Int = Math.round(kotlin.math.ln(maxOf(level, 1).toDouble()) * (maxOf(missingHp, 0) + 10)).toInt().coerceAtLeast(0)

/** Gold to keep on hand so a full heal stays affordable even from 75% of max HP gone, or null if level/HP are unknown. */
fun healReserve(level: Int?, maxHp: Int?): Int? =
    if (level == null || level < 1 || maxHp == null || maxHp < 1) null else healCost(level, Math.ceil(maxHp * 0.75).toInt())

sealed interface GraveStep {
    data class Fight(val nav: Nav) : GraveStep
    data class Menu(val search: Nav) : GraveStep
    data class Back(val nav: Nav) : GraveStep
    data object Empty : GraveStep
    data object Unknown : GraveStep
}

/** What the graveyard loop should do on this page. Matched on hrefs, which don't change with the skin. */
fun graveAction(p: Page): GraveStep {
    val fight = navBy(p, "graveyard\\.php\\?op=fight\\b")
    if (fight != null && navBy(p, "graveyard\\.php\\?op=run\\b") != null) return GraveStep.Fight(fight)
    navBy(p, "graveyard\\.php\\?op=search\\b")?.let { return GraveStep.Menu(it) }
    if (navBy(p, "graveyard\\.php\\?op=enter\\b") != null && navBy(p, "^list\\.php|shades\\.php") != null) return GraveStep.Empty
    navBy(p, "^graveyard\\.php(\\?c=[\\d-]+)?$")?.let { return GraveStep.Back(it) }
    return GraveStep.Unknown
}

sealed interface FarmStep {
    data class Fairy(val nav: Nav) : FarmStep
    data class Fight(val nav: Nav) : FarmStep
    data class Forest(val look: Nav, val thrill: Nav) : FarmStep
    data object Unknown : FarmStep
}

/** What the loop should do on this page. Only forest actions are ever chosen: no PvP, chat, mail or shopping. */
fun farmAction(p: Page, fairy: String): FarmStep {
    val labels = LinkedHashMap<String, Nav>()
    p.navs.forEach { labels.putIfAbsent(label(it).lowercase(), it) }
    labels[if (fairy == "accept") "give her a gem" else "don't give her a gem"]?.let { return FarmStep.Fairy(it) }
    val fight = labels["fight"]
    if (fight != null && "run" in labels) return FarmStep.Fight(fight)
    val look = labels.entries.firstOrNull { it.key.startsWith("look for something to kill") }?.value
    val thrill = labels.entries.firstOrNull { "thrillseeking" in it.key }?.value
    if (look != null && thrill != null) return FarmStep.Forest(look, thrill)
    return FarmStep.Unknown
}

class Farm(
    private val client: Client,
    private val opts: FarmOpts,
    private val cancelled: () -> Boolean,
    private val onProgress: (FarmProgress, Page) -> Unit,
) {
    private var last = 0L
    private var requests = 0
    private var won = 0; private var fairies = 0; private var accepted = 0
    private var skills = 0; private var heals = 0; private var thrills = 0; private var banked = 0

    private val page get() = client.page!!

    private var status = ""

    /** (bank over, bank keep) for this status: auto values come from the heal-cost formula. */
    private fun limits(st: Status): Pair<Int, Int> {
        val keep = opts.bankKeep ?: healReserve(st.level, st.maxHp) ?: 150
        return (opts.bankOver ?: maxOf(100, 2 * keep)) to keep
    }

    private fun report(stop: String? = null, summary: String = "") =
        onProgress(FarmProgress(won, fairies, heals, thrills, requests, banked, skills, status, stop, summary), page)

    private fun pause(ms: Long) {
        var left = ms
        while (left > 0 && !cancelled()) { Thread.sleep(minOf(left, 100)); left -= 100 }
    }

    private fun transient(e: Exception) =
        e is java.io.IOException || (e is LotgdException && e.message?.startsWith("Server answered 5") == true)

    /** One server request, spaced at least MIN_INTERVAL_MS after the previous one. Timeouts and 5xx
     *  answers are retried with growing waits (1, 2, 5, 10, 15, 30 s) before giving up. */
    private fun req(fn: () -> Page): Page {
        pause(last + MIN_INTERVAL_MS - System.currentTimeMillis())
        var attempt = 0
        while (true) {
            try {
                return fn().also { status = "" }
            } catch (e: Exception) {
                if (!transient(e) || attempt >= RETRY_WAITS_S.size || cancelled()) throw e
                val wait = RETRY_WAITS_S[attempt++]
                status = "Server problem (${e.message ?: e.javaClass.simpleName}); retry $attempt/${RETRY_WAITS_S.size} in ${wait}s"
                report(); pause(wait * 1000L)
                if (cancelled()) throw e
            } finally { requests++; last = System.currentTimeMillis() }
        }
    }

    private fun get(href: String): Page = req { client.go(href) }.also { report() }

    private fun bank(keep: Int): Pair<Int, String?> {
        val gold = statusOf(page).gold ?: 0
        val n = gold - maxOf(keep, 0)
        if (n <= 0) return 0 to null
        val village = navBy(page, "^village\\.php") ?: return 0 to "no village link to bank from"
        get(village.href)
        val bankNav = navBy(page, "^bank\\.php(\\?c=|$)") ?: return 0 to "no bank link in the village"
        get(bankNav.href)
        val dep = navBy(page, "bank\\.php\\?op=deposit") ?: return 0 to "bank has no deposit option"
        get(dep.href)
        val form = page.forms.firstOrNull { it.action.contains("bank.php") }
        val field = form?.fields?.firstOrNull { it.kind == "text" }
        if (form == null || field == null || form.buttons.isEmpty()) return 0 to "bank deposit form not found"
        req { client.submit(form, mapOf(field.name to listOf(n.toString())), form.buttons[0]) }.also { report() }
        val back = navBy(page, "^village\\.php") ?: return n to "deposited but no way back to the village"
        get(back.href)
        val forest = navBy(page, "^forest\\.php") ?: return n to "deposited but no forest link in the village"
        get(forest.href)
        return n to null
    }

    /** Graveyard loop: Look for Something to Torment, Fight to the end (never Run: it costs favor),
     *  restoring soul first when it is low. Stops when torments run out. */
    private fun runGrave(): FarmProgress {
        val start = statusOf(page)
        var stop = "finished"
        var restores = 0
        val goal = opts.kills.coerceIn(1, 200)
        var top = start.soul?.let { maxOf(it, (start.level ?: 0) * 5 + 50) } ?: 0
        try {
            while (won < goal) {
                val p = page
                val st = statusOf(p)
                if (cancelled()) { stop = "stopped by you"; break }
                if (requests >= opts.maxRequests) { stop = "request budget used up"; break }
                if (!client.loggedIn || Client.isLoggedOut(p)) { stop = "logged out"; break }
                top = maxOf(top, st.soul ?: 0)
                when (val a = graveAction(p)) {
                    is GraveStep.Fight -> {
                        val after = req { client.go(a.nav.href) }
                        val text = after.body.joinToString("") { it.text }
                        if (graveAction(after) !is GraveStep.Fight &&
                            Regex("you have tormented", RegexOption.IGNORE_CASE).containsMatchIn(text)) won++
                        report()
                    }
                    GraveStep.Empty -> { stop = "no torments left today"; break }
                    is GraveStep.Back -> get(a.nav.href)
                    is GraveStep.Menu -> {
                        if (st.torments == 0) { stop = "no torments left today"; break }
                        val soul = st.soul
                        if (opts.restorePct > 0 && soul != null && top > 0 && soul * 100 < opts.restorePct * top) {
                            // the restore link lives in the Mausoleum, one page in
                            var rs = navBy(p, "graveyard\\.php\\?op=restore\\b")
                            if (rs == null) navBy(p, "graveyard\\.php\\?op=enter\\b")?.let { get(it.href); rs = navBy(page, "graveyard\\.php\\?op=restore\\b") }
                            if (rs == null) { stop = "soul low ($soul/$top) and no restore option"; break }
                            get(rs!!.href); restores++
                            val now = statusOf(page)
                            if (now.favor == st.favor && (now.soul ?: 0) <= soul) { stop = "restore soul did nothing; take over"; break }
                            continue
                        }
                        get(a.search.href)
                    }
                    GraveStep.Unknown -> { stop = "unrecognised page '${p.title}'; take over"; break }
                }
            }
        } catch (e: Exception) {
            stop = "error: ${e.message ?: e.javaClass.simpleName}"
        }
        val end = statusOf(page)
        fun signed(n: Int) = if (n >= 0) "+$n" else "$n"
        val summary = "Graveyard farm $stop.\n" +
            "Torments won $won · soul restores $restores · requests $requests\n" +
            "Favor ${start.favor} → ${end.favor} (${signed((end.favor ?: 0) - (start.favor ?: 0))}) · soul ${start.soul} → ${end.soul} · torments left ${end.torments}"
        val fin = FarmProgress(won, 0, 0, 0, requests, 0, restores, status, stop, summary)
        onProgress(fin, page)
        return fin
    }

    /** Runs on a background thread. Always ends with a final report() carrying the stop reason. */
    fun run(): FarmProgress {
        if (opts.graveyard) return runGrave()
        val start = statusOf(page)
        var stop = "finished"
        val kills = if (opts.kills <= 0 && opts.goldGoal > 0) 500 else opts.kills.coerceIn(1, 500)  // 0 fights + a gold goal = run until the gold is earned
        val healBelow = opts.healBelowPct.coerceIn(10, 95)
        var step = 0
        try {
            while (won < kills) {
                val p = page
                val st = statusOf(p)
                if (cancelled()) { stop = "stopped by you"; break }
                if (requests >= opts.maxRequests) { stop = "request budget used up"; break }
                if (!client.loggedIn || Client.isLoggedOut(p)) { stop = "logged out"; break }
                val text = p.body.joinToString("") { it.text }
                if (Regex("you have been slain|you are dead", RegexOption.IGNORE_CASE).containsMatchIn(text)) { stop = "died"; break }
                if (opts.goldGoal > 0 && farmAction(p, "decline") is FarmStep.Forest &&
                    (st.gold ?: 0) + banked - (start.gold ?: 0) >= opts.goldGoal) { stop = "gold goal of ${opts.goldGoal} reached"; break }
                val hp = st.hp; val mx = st.maxHp
                val (bankOver, bankKeep) = limits(st)
                val use = if (opts.fairy == "auto") (if ((st.gems ?: 0) > opts.keepGems) "accept" else "decline") else opts.fairy
                when (val a = farmAction(p, use)) {
                    is FarmStep.Fairy -> { fairies++; if (use == "accept") accepted++; get(a.nav.href) }
                    is FarmStep.Fight -> {
                        if (hp != null && mx != null && mx > 0 && hp * 100 < 25 * mx) { stop = "HP low mid-fight ($hp/$mx); take over"; break }
                        val skill = if (hp != null && mx != null && mx > 0 && hp * 100 < opts.skillBelowPct * mx) lowestSkill(p) else null
                        if (skill != null) skills++
                        val after = req { client.go((skill ?: a.nav).href) }
                        if (Regex("you have slain", RegexOption.IGNORE_CASE).containsMatchIn(after.body.joinToString("") { it.text })) won++
                        report()
                    }
                    is FarmStep.Forest -> {
                        if (hp != null && mx != null && mx > 0 && hp * 100 < healBelow * mx) {
                            val go = navBy(p, "^healer\\.php(\\?c=|$)")
                            if (go == null) { stop = "hurt but no healer link on this page"; break }
                            get(go.href)
                            val buy = navBy(page, "healer\\.php\\?op=buy&pct=100\\b")
                            if (buy == null) { stop = "no full-heal option"; break }
                            val cost = if ("gold" in buy.label) farmNum(buy.label.replace(Regex("^.*?-"), "")) else null
                            if (cost != null && st.gold != null && cost > st.gold) { stop = "full heal costs $cost, have ${st.gold}"; break }
                            get(buy.href)
                            val hpAfter = statusOf(page).hp
                            if (hpAfter == null || hpAfter <= hp) {
                                navBy(page, "^forest\\.php")?.let { get(it.href) }
                                stop = "heal failed at HP $hp/$mx with ${st.gold} gold (raise bank keep or lower bank over)"
                                break
                            }
                            heals++
                            // the healer's page has no fight menu; head back to the forest
                            if (farmAction(page, use) is FarmStep.Unknown) navBy(page, "^forest\\.php")?.let { get(it.href) }
                            continue
                        }
                        if (bankOver > 0 && (st.gold ?: 0) > maxOf(bankOver, bankKeep)) {
                            val (n, err) = bank(bankKeep)
                            banked += n
                            if (err != null) { stop = "bank trip failed: $err"; break }
                            continue
                        }
                        step++
                        val thrill = opts.mode == "thrill" || (opts.mode == "mix" && step % 3 == 0)
                        if (thrill) thrills++
                        get((if (thrill) a.thrill else a.look).href)
                    }
                    FarmStep.Unknown -> { stop = "unrecognised page '${p.title}'; take over"; break }
                }
            }
            val (finalOver, finalKeep) = limits(statusOf(page))
            if (finalOver > 0 && (stop == "finished" || stop == "request budget used up")
                && farmAction(page, "decline") is FarmStep.Forest && (statusOf(page).gold ?: 0) > finalKeep) {
                val (n, err) = bank(0)
                banked += n
                if (err != null) stop += "; final bank failed: $err"
            }
        } catch (e: Exception) {
            stop = "error: ${e.message ?: e.javaClass.simpleName}"
        }
        val end = statusOf(page)
        fun d(a: Int?, b: Int?) = (b ?: 0) - (a ?: 0)
        fun signed(n: Int) = if (n >= 0) "+$n" else "$n"
        val summary = "Farm $stop.\n" +
            "Kills $won · skills $skills · fairies $fairies ($accepted accepted) · heals $heals · thrills $thrills · requests $requests\n" +
            "Gold ${start.gold} → ${end.gold} (${signed(d(start.gold, end.gold))}) · banked $banked · gems ${signed(d(start.gems, end.gems))}\n" +
            "XP ${signed(d(start.xp, end.xp))} · HP ${end.hp}/${end.maxHp} · turns ${end.turns}"
        val fin = FarmProgress(won, fairies, heals, thrills, requests, banked, skills, status, stop, summary)
        onProgress(fin, page)
        return fin
    }

    companion object {
        const val MIN_INTERVAL_MS = 1500L
        val RETRY_WAITS_S = listOf(1, 2, 5, 10, 15, 30)
    }
}
