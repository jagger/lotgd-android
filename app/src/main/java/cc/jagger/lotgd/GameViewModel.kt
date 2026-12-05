package cc.jagger.lotgd

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GameViewModel(app: Application) : AndroidViewModel(app) {
    val store = Store(app)
    private var client = Client(store.server.ifBlank { NO_SERVER })

    var page by mutableStateOf<Page?>(null); private set
    var busy by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var characters by mutableStateOf(store.characters()); private set
    var server by mutableStateOf(store.server); private set

    val loggedIn get() = client.loggedIn

    var farming by mutableStateOf<FarmProgress?>(null); private set
    var farmResult by mutableStateOf<String?>(null); private set
    @Volatile private var farmStop = false

    fun farmDefaults(graveyard: Boolean) = store.farmOpts(graveyard)

    fun farm(opts: FarmOpts) {
        if (busy) return
        store.saveFarmOpts(opts)
        busy = true; error = null; farmStop = false; farmResult = null
        farming = FarmProgress()
        viewModelScope.launch {
            try {
                val fin = withContext(Dispatchers.IO) {
                    Farm(client, opts, { farmStop }) { prog, p -> farming = prog; page = p }.run()
                }
                farmResult = fin.summary
            } catch (e: Exception) { error = e.message ?: e.javaClass.simpleName }
            finally { busy = false; farming = null }
        }
    }
    fun stopFarm() { farmStop = true }
    fun dismissFarmResult() { farmResult = null }

    private fun run(block: () -> Page) {
        if (busy) return
        busy = true; error = null
        viewModelScope.launch {
            try { page = withContext(Dispatchers.IO) { block() } }
            catch (e: Exception) { error = e.message ?: e.javaClass.simpleName }
            finally { busy = false }
        }
    }

    fun changeServer(url: String) {
        var u = url.trim()
        if (u.isNotEmpty() && !u.contains("://")) u = "https://$u"
        try { client = Client(u.ifBlank { NO_SERVER }) }
        catch (e: Exception) { error = "That doesn't look like a valid server URL."; return }
        store.server = u; server = store.server; page = null
    }

    fun login(name: String, password: String, remember: Boolean) = run {
        val p = client.login(name, password)
        if (client.loggedIn) {
            if (remember) store.save(name, password) else store.lastUser = name
            characters = store.characters()
        } else throw LotgdException("Login failed. Check the character name and password.")
        p
    }

    fun loginSaved(name: String) {
        val pw = store.password(name)
        if (pw == null) error = "No saved password for $name" else login(name, pw, remember = true)
    }

    fun forget(name: String) { store.forget(name); characters = store.characters() }
    fun nav(n: Nav) = run { client.go(n.href) }
    fun submit(f: Form, values: Map<String, List<String>>, b: Button?) = run { client.submit(f, values, b) }
    private var beforeMail: String? = null
    val inMail get() = page?.url?.substringBefore('?')?.endsWith("mail.php") == true
    fun mail() { if (!inMail) beforeMail = page?.url; run { client.mail() } }
    fun closeMail() = run { beforeMail?.let { client.go(it) } ?: client.home() }
    fun refresh() = run { client.page?.let { client.go(it.url) } ?: client.home() }
    fun logout() {
        client = Client(store.server.ifBlank { NO_SERVER }); page = null; error = null
    }
    fun dismissError() { error = null }
}
