package cc.jagger.lotgd

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.util.concurrent.TimeUnit

/** No default server: the user types the URL on the login screen. */
const val DEFAULT_URL = ""
/** Stand-in so a Client can exist before a server is chosen; the login screen blocks requests until one is. */
const val NO_SERVER = "https://localhost/"
private const val SKIN = "legacy:jade.htm" // parser is written against this skin's layout

class LotgdException(msg: String) : Exception(msg)

/** HTTP session against a LoTGD server. Call from a background dispatcher. */
class Client(base: String = DEFAULT_URL) {
    val base: HttpUrl = (if (base.endsWith("/")) base else "$base/").toHttpUrl()
    private val jar = object : CookieJar {
        val store = ArrayList<Cookie>()
        @Synchronized override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            cookies.forEach { c -> store.removeAll { it.name == c.name && it.domain == c.domain && it.path == c.path }; store += c }
        }
        @Synchronized override fun loadForRequest(url: HttpUrl) = store.filter { it.matches(url) }
    }
    // Redirects handled by hand: some servers (e.g. behind Cloudflare) redirect to http:// after
    // login, which would send the session cookie in the clear.
    private val http = OkHttpClient.Builder()
        .cookieJar(jar).followRedirects(false).followSslRedirects(false)
        .connectTimeout(30, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()

    var page: Page? = null; private set
    var loggedIn = false; private set
    var fromPost = false; private set

    init {
        jar.saveFromResponse(this.base, listOf(
            Cookie.Builder().name("template").value(SKIN).domain(this.base.host).path("/").build()))
    }

    private fun secure(u: HttpUrl) = if (base.isHttps && !u.isHttps && u.host == base.host) u.newBuilder().scheme("https").build() else u

    fun resolve(href: String): HttpUrl {
        val ref = page?.url?.toHttpUrl() ?: base
        return secure(ref.resolve(href) ?: throw LotgdException("Bad link: $href"))
    }

    private fun execute(first: Request): Pair<Response, Boolean> {
        var req = first
        var wasPost = first.method == "POST"
        repeat(10) {
            val resp = http.newCall(req).execute()
            if (!resp.isRedirect) return resp to wasPost
            val loc = resp.header("Location") ?: return resp to wasPost
            val next = secure(resp.request.url.resolve(loc) ?: throw LotgdException("Bad redirect"))
            resp.close()
            req = Request.Builder().url(next).get().header("User-Agent", UA).build()
        }
        throw LotgdException("Too many redirects")
    }

    private fun load(req: Request): Page {
        val (resp, post) = execute(req)
        resp.use {
            if (!it.isSuccessful) throw LotgdException("Server answered ${it.code}")
            val html = it.body?.string().orEmpty()
            fromPost = post
            return parsePage(html, it.request.url.toString()).also { p -> page = p }
        }
    }

    private fun get(url: HttpUrl) = Request.Builder().url(url).get().header("User-Agent", UA).build()

    fun home() = load(get(base.resolve("home.php")!!))
    fun mail() = load(get(base.resolve("mail.php")!!))
    fun go(href: String) = load(get(resolve(href)))

    fun submit(form: Form, values: Map<String, List<String>>, button: Button? = null): Page {
        val data = LinkedHashMap(values)
        if (button?.name != null) data[button.name] = listOf(button.value)
        val target = resolve(form.action.ifEmpty { page?.url ?: base.toString() })
        return if (form.method == "post") {
            val b = FormBody.Builder()
            data.forEach { (k, vs) -> vs.forEach { v -> b.add(k, v) } }
            load(Request.Builder().url(target).post(b.build()).header("User-Agent", UA).build())
        } else {
            val u = target.newBuilder()
            data.forEach { (k, vs) -> vs.forEach { v -> u.addQueryParameter(k, v) } }
            load(get(u.build()))
        }
    }

    fun login(name: String, password: String): Page {
        if (page == null) home()
        val body = FormBody.Builder().add("name", name).add("password", password).build()
        val p = load(Request.Builder().url(base.resolve("login.php")!!).post(body).header("User-Agent", UA).build())
        loggedIn = !isLoggedOut(p)
        return p
    }

    companion object {
        const val UA = "lotgd-android/0.1"
        fun isLoggedOut(p: Page): Boolean {
            val path = p.url.substringBefore('?').substringAfterLast('/')
            return path in setOf("", "home.php", "index.php")
        }
    }
}
