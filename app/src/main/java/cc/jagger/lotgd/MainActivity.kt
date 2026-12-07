package cc.jagger.lotgd

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Bg = Color(0xFF101114)
private val Panel = Color(0xFF1A1C21)
private val Fg = Color(0xFFD8DBE0)
private val Muted = Color(0xFF8A8F98)
private val Accent = Color(0xFF69DB7C)
private val Scheme = darkColorScheme(
    primary = Accent, onPrimary = Color(0xFF0B1F10), background = Bg, onBackground = Fg,
    surface = Panel, onSurface = Fg, surfaceVariant = Color(0xFF23262D), onSurfaceVariant = Fg,
    error = Color(0xFFFF6B6B),
)

class MainActivity : ComponentActivity() {
    private val vm: GameViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = Scheme) { Surface(color = Bg, modifier = Modifier.fillMaxSize()) { App(vm) } } }
    }
}

@Composable
fun App(vm: GameViewModel) {
    val page = vm.page
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        if (page == null) LoginScreen(vm) else GameScreen(vm, page)
        vm.farmResult?.let { msg ->
            AlertDialog(
                onDismissRequest = vm::dismissFarmResult,
                confirmButton = { TextButton(onClick = vm::dismissFarmResult) { Text("OK") } },
                title = { Text("Farm finished") }, text = { Text(msg, fontFamily = FontFamily.Monospace, fontSize = 13.sp) },
            )
        }
        vm.error?.let { msg ->
            AlertDialog(
                onDismissRequest = vm::dismissError,
                confirmButton = { TextButton(onClick = vm::dismissError) { Text("Dismiss") } },
                title = { Text("Something went wrong") }, text = { Text(msg) },
            )
        }
    }
}

@Composable
fun LoginScreen(vm: GameViewModel) {
    var name by remember { mutableStateOf(vm.store.lastUser ?: "") }
    var pw by remember { mutableStateOf("") }
    var remember by remember { mutableStateOf(true) }
    var server by remember { mutableStateOf(vm.server) }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.height(24.dp))
        Text("Legend of the Green Dragon", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        if (vm.characters.isNotEmpty()) {
            Text("Saved characters", color = Muted, fontSize = 13.sp)
            vm.characters.forEach { c ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { if (server != vm.server) vm.changeServer(server); vm.loginSaved(c) }, enabled = !vm.busy && server.isNotBlank(), modifier = Modifier.weight(1f)) { Text("Play as $c") }
                    TextButton(onClick = { vm.forget(c) }) { Text("Forget $c") }
                }
            }
            HorizontalDivider()
        }
        OutlinedTextField(name, { name = it }, label = { Text("Character name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(pw, { pw = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(server, { server = it }, label = { Text("Server URL") }, placeholder = { Text("https://your-lotgd-server.example") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(remember, { remember = it }); Text("Save this character on this device")
        }
        Button(
            onClick = { if (server != vm.server) vm.changeServer(server); vm.login(name.trim(), pw, remember) },
            enabled = !vm.busy && server.isNotBlank() && name.isNotBlank() && pw.isNotEmpty(), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { if (vm.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text("Log in") }
        TextButton(onClick = { if (server != vm.server) vm.changeServer(server); vm.refresh() }, enabled = !vm.busy && server.isNotBlank()) { Text("Browse without logging in") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GameScreen(vm: GameViewModel, page: Page) {
    var statsOpen by remember { mutableStateOf(false) }
    var farmOpen by remember { mutableStateOf(false) }
    if (farmOpen) FarmDialog(graveAction(page) !is GraveStep.Unknown, vm::farmDefaults, { farmOpen = false }) { farmOpen = false; vm.farm(it) }
    val scroll = rememberScrollState()
    LaunchedEffect(page) { scroll.scrollTo(0) }
    BackHandler { if (vm.inMail) vm.closeMail() else vm.logout() }
    Column(Modifier.fillMaxSize()) {
        TopBar(vm, page, statsOpen) { statsOpen = !statsOpen }
        if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (statsOpen) StatsPanel(page)
            if (page.title.isNotBlank()) Text(page.title, fontWeight = FontWeight.SemiBold, color = Accent, fontSize = 13.sp)
            Text(annotated(page.body) { i -> page.navs.getOrNull(i)?.let { n -> { if (!vm.busy) vm.nav(n) } } }, fontFamily = FontFamily.Monospace, fontSize = 14.sp, lineHeight = 20.sp)
            FarmCard(vm, page)
            page.forms.forEachIndexed { i, f -> FormView(vm, f, page, key = "${page.url}#$i") }
            val sections = page.navs.filter { !it.inline }.groupBy { it.section }
            sections.forEach { (section, items) ->
                if (section.isNotBlank()) Text(section, color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items.forEach { n -> NavChip(navIcon(n)?.let { "$it ${n.label}" } ?: n.label, vm.busy) { vm.nav(n) } }
                    val grave = graveAction(page) is GraveStep.Menu
                    if (grave && items.any { it.href.contains("op=search") }) NavChip("Farm torments…", vm.busy) { farmOpen = true }
                    else if (farmAction(page, "decline") is FarmStep.Forest && items.any { label -> label.label.contains("look for something", true) })
                        NavChip("Farm…", vm.busy) { farmOpen = true }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun TopBar(vm: GameViewModel, page: Page, open: Boolean, toggle: () -> Unit) {
    val hp = page.stats.firstOrNull { Regex("(?i)(hit ?points|hp|health)\\b").containsMatchIn(it.label) }?.value
    val turns = page.stats.firstOrNull { it.label.equals("Turns", true) || it.label.equals("Turns Left", true) }?.value
    val gold = page.stats.firstOrNull { it.label.equals("Gold", true) }?.value
    Row(Modifier.fillMaxWidth().background(Panel).padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clickable(onClick = toggle).padding(8.dp)) {
            val summary = listOfNotNull(hp?.let { "HP $it" }, turns?.let { "Turns $it" }, gold?.let { "Gold $it" }).joinToString(" · ")
            Text(summary.ifEmpty { "Not logged in" }, fontSize = 13.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
            Text(if (open) "Hide character" else "Show character", fontSize = 11.sp, color = Muted)
        }
        if (vm.inMail) TextButton(onClick = vm::closeMail, enabled = !vm.busy) { Text("Close mail", color = Accent) }
        else page.mail?.let { (new, old) ->
            TextButton(onClick = vm::mail, enabled = !vm.busy) {
                Text(if (new > 0) "Mail ($new new)" else "Mail ($old)", color = if (new > 0) Color(0xFFFFE066) else Muted)
            }
        }
        TextButton(onClick = vm::refresh, enabled = !vm.busy) { Text("Refresh") }
        TextButton(onClick = vm::logout) { Text("Log out") }
    }
}

@Composable
private fun StatsPanel(page: Page) {
    Column(Modifier.fillMaxWidth().background(Panel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        var seen = HashSet<Pair<String, String>>()
        page.stats.forEach { s ->
            if (s.value.isEmpty()) Text(s.label, color = Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
            else if (seen.add(s.label to s.value)) {
                Row(Modifier.fillMaxWidth()) {
                    Text(s.label, color = Muted, fontSize = 13.sp, modifier = Modifier.weight(0.4f))
                    Column(Modifier.weight(0.6f)) {
                        Text(s.value, fontSize = 13.sp)
                        page.bars[s.label]?.let { LinearProgressIndicator(progress = { it.percent / 100f }, Modifier.fillMaxWidth().padding(top = 2.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun NavChip(label: String, busy: Boolean, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = !busy, modifier = Modifier.heightIn(min = 40.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) { Text(label, fontSize = 14.sp) }
}

@Composable
private fun FormView(vm: GameViewModel, form: Form, page: Page, key: String) {
    val values = remember(key) { mutableStateMapOf<String, String>().apply { form.fields.forEach { put(it.name, it.value) } } }
    val visible = form.fields.filter { it.kind != "hidden" }
    Column(Modifier.fillMaxWidth().background(Panel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        visible.forEach { f ->
            val label = f.label.ifBlank { f.name }
            when (f.kind) {
                "checkbox" -> Row(verticalAlignment = Alignment.CenterVertically) {
                    val on = values[f.name].orEmpty().isNotEmpty()
                    Checkbox(on, { values[f.name] = if (it) f.options.first().first else "" }); Text(label, fontSize = 14.sp)
                }
                "radio" -> Column {
                    Text(label, color = Muted, fontSize = 13.sp)
                    f.options.forEach { (v, l) -> Row(Modifier.clickable { values[f.name] = v }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(values[f.name] == v, { values[f.name] = v }); Text(l, fontSize = 14.sp) } }
                }
                "select" -> {
                    var open by remember { mutableStateOf(false) }
                    Column {
                        Text(label, color = Muted, fontSize = 13.sp)
                        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(f.options.firstOrNull { it.first == values[f.name] }?.second ?: values[f.name].orEmpty(), modifier = Modifier.weight(1f))
                        }
                        DropdownMenu(open, { open = false }) {
                            f.options.forEach { (v, l) -> DropdownMenuItem(text = { Text(l) }, onClick = { values[f.name] = v; open = false }) }
                        }
                    }
                }
                else -> OutlinedTextField(
                    values[f.name].orEmpty(), { values[f.name] = it }, label = { Text(label) },
                    singleLine = f.kind != "textarea", modifier = Modifier.fillMaxWidth(),
                    visualTransformation = if (f.kind == "password") PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                )
            }
        }
        bankAllButtons(form, page)?.let { all ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                all.forEach { (b, field, n) ->
                    Button(onClick = {
                        vm.submit(form, values.mapValues { listOf(it.value) }.filter { (k, v) -> v[0].isNotEmpty() || form.fields.any { f -> f.name == k && f.kind != "checkbox" } } + (field to listOf(n.toString())), b)
                    }, enabled = !vm.busy, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("${if (b.label.contains("deposit", true)) "🏦 Deposit" else "💰 Withdraw"} all ($n)")
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            form.buttons.forEach { b ->
                Button(onClick = {
                    vm.submit(form, values.mapValues { listOf(it.value) }.filter { (k, v) -> v[0].isNotEmpty() || form.fields.any { f -> f.name == k && f.kind != "checkbox" } }, b)
                }, enabled = !vm.busy, modifier = Modifier.heightIn(min = 48.dp)) { Text(b.label) }
            }
        }
    }
}

private fun annotated(segs: List<Seg>, onLink: (Int) -> (() -> Unit)?): AnnotatedString = buildAnnotatedString {
    for (s in segs) {
        val color = when {
            s.dim -> Muted
            s.color != null -> Color(0xFF000000 or s.color)
            else -> Color.Unspecified
        }
        val style = SpanStyle(
            color = color,
            fontWeight = if (s.bold) FontWeight.Bold else null,
            fontStyle = if (s.italic) FontStyle.Italic else null,
            textDecoration = if (s.underline) TextDecoration.Underline else null,
        )
        val act = s.link?.let(onLink)
        if (act != null) withLink(LinkAnnotation.Clickable("nav${s.link}", TextLinkStyles(style)) { act() }) { append(s.text) }
        else { pushStyle(style); append(s.text); pop() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FarmCard(vm: GameViewModel, page: Page) {
    val run = vm.farming
    if (run == null) return
    // keep the screen on (no dimming or lock) for as long as the farm runs
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    Column(Modifier.fillMaxWidth().background(Panel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        run.let {
            Text("Farming… ${statusOf(page).let { if (it.soul != null && it.turns == null) "torments left ${it.torments ?: "?"}" else "turns left ${it.turns ?: "?"}" }} · kills ${run.kills} · skills ${run.skills} · heals ${run.heals} · fairies ${run.fairies} · requests ${run.requests}", fontSize = 13.sp, fontFamily = FontFamily.Monospace)
            if (run.status.isNotEmpty()) Text(run.status, color = Color(0xFFFFE066), fontSize = 12.sp)
            Button(onClick = vm::stopFarm, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Stop after this request") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FarmDialog(graveyard: Boolean, defaults: (Boolean) -> FarmOpts, onDismiss: () -> Unit, onStart: (FarmOpts) -> Unit) {
    val d = remember { defaults(graveyard) }  // what you used last time
    var kills by rememberSaveable { mutableStateOf(d.kills.toString()) }
    var mode by rememberSaveable { mutableStateOf(d.mode) }
    var fairy by rememberSaveable { mutableStateOf(d.fairy) }
    var keepGems by rememberSaveable { mutableStateOf(d.keepGems.toString()) }
    var heal by rememberSaveable { mutableStateOf(d.healBelowPct.toString()) }
    var skill by rememberSaveable { mutableStateOf(d.skillBelowPct.toString()) }
    var keep by rememberSaveable { mutableStateOf(d.bankKeep?.toString() ?: "") }  // blank = auto
    var over by rememberSaveable { mutableStateOf(d.bankOver?.toString() ?: "") }
    var goal by rememberSaveable { mutableStateOf(d.goldGoal.toString()) }
    var restore by rememberSaveable { mutableStateOf(d.restorePct.toString()) }
    @Composable fun num(value: String, onChange: (String) -> Unit, label: String, hint: String? = null) =
        OutlinedTextField(value, { onChange(it.filter(Char::isDigit).take(6)) }, label = { Text(label) }, singleLine = true,
            supportingText = hint?.let { { Text(it) } }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (graveyard) "Torment souls" else "Farm the forest") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                num(kills, { kills = it.take(3) }, if (graveyard) "Torments to win" else "Fights to win (0 = until gold goal)")
                if (graveyard) {
                    num(restore, { restore = it.take(3) }, "Restore soul below % of max", "Costs favor. 0 = never restore.")
                    Text("Never flees, resurrects or leaves the graveyard. Stops when torments run out.", color = Muted, fontSize = 12.sp)
                } else {
                    Text("Search", color = Muted, fontSize = 12.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("look" to "Look", "thrill" to "Thrillseek", "mix" to "Mix").forEach { (v, l) -> FilterChip(mode == v, { mode = v }, { Text(l) }) }
                    }
                    Text("Gem fairy", color = Muted, fontSize = 12.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("decline" to "Decline", "accept" to "Accept", "auto" to "Accept above…").forEach { (v, l) -> FilterChip(fairy == v, { fairy = v }, { Text(l) }) }
                    }
                    if (fairy == "auto") num(keepGems, { keepGems = it.take(3) }, "Gems to keep", "Gives the fairy a gem only while you hold more than this.")
                    num(goal, { goal = it }, "Stop after earning this much gold", "Held + banked, checked between fights. 0 = no gold limit.")
                    num(heal, { heal = it.take(3) }, "Heal when HP is below %")
                    num(skill, { skill = it.take(3) }, "Use cheapest special ability below HP %", "0 = never.")
                    num(keep, { keep = it }, "Gold to keep for heals", "Blank = auto: a full heal's price (ln(level) × (missing HP + 10)) from 75% HP gone.")
                    num(over, { over = it }, "Bank when gold on hand passes", "Blank = auto (twice the keep, min 100). 0 = never bank.")
                    Text("Heals before any bank trip. Never runs, shops or attacks players.", color = Muted, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = kills.isNotEmpty(), onClick = {
                onStart(FarmOpts(
                    kills = kills.toIntOrNull() ?: d.kills, mode = mode, fairy = fairy, graveyard = graveyard,
                    keepGems = keepGems.toIntOrNull() ?: d.keepGems, healBelowPct = heal.toIntOrNull() ?: d.healBelowPct,
                    skillBelowPct = skill.toIntOrNull() ?: 0, bankKeep = keep.toIntOrNull(), bankOver = over.toIntOrNull(),
                    restorePct = restore.toIntOrNull() ?: d.restorePct, goldGoal = goal.toIntOrNull() ?: 0,
                ))
            }) { Text("Start farming") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** One emoji per major village area and per fight action, so the menu can be scanned by eye. */
internal fun navIcon(n: Nav): String? {
    val href = n.href
    when {
        Regex("op=fight&skill=").containsMatchIn(href) -> return "✨"
        Regex("op=fight&auto=").containsMatchIn(href) -> return "⏩"
        Regex("op=fight\\b").containsMatchIn(href) -> return "⚔️"
        Regex("op=run\\b").containsMatchIn(href) -> return "🏃"
    }
    if (n.label.contains("gem", true)) return "💎"
    return when (Regex("^([a-z]+)\\.php\\?c=[^&]*$").find(href)?.groupValues?.get(1)) {
        "bank" -> "🏦"
        "inn" -> "🍺"
        "forest" -> "🌲"
        "armor" -> "🛡️"
        "weapons" -> "🗡️"
        "stables" -> "🐴"
        "gypsy" -> "🔮"
        "pvp" -> "🤺"
        else -> null
    }
}

/** For a bank deposit/withdraw form: (button, amount field, gold) per button, to move everything in one tap. */
internal fun bankAllButtons(form: Form, page: Page): List<Triple<Button, String, Int>>? {
    if (!form.action.contains("bank.php")) return null
    val field = form.fields.firstOrNull { it.kind == "text" }?.name ?: return null
    val st = statusOf(page)
    val banked = farmNum(page.stats.firstOrNull { it.label == "Bankgold" }?.value)
    return form.buttons.mapNotNull { b ->
        val n = when {
            b.label.contains("deposit", true) -> st.gold
            b.label.contains("withdraw", true) -> banked
            else -> null
        }
        if (n != null && n > 0) Triple(b, field, n) else null
    }.ifEmpty { null }
}
