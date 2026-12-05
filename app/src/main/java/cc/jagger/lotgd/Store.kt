package cc.jagger.lotgd

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** Saved characters and the server URL, encrypted with an Android Keystore key. */
class Store(ctx: Context) {
    private val prefs = EncryptedSharedPreferences.create(
        ctx, "lotgd_secure",
        MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )
    var server: String
        get() = prefs.getString("server", DEFAULT_URL) ?: DEFAULT_URL
        set(v) = prefs.edit().putString("server", v).apply()
    var lastUser: String?
        get() = prefs.getString("last", null)
        set(v) = prefs.edit().putString("last", v).apply()
    fun characters(): List<String> = prefs.getStringSet("chars", emptySet())!!.sorted()
    fun password(user: String): String? = prefs.getString("pw:$user", null)
    fun save(user: String, password: String) {
        prefs.edit().putStringSet("chars", characters().toSet() + user).putString("pw:$user", password).putString("last", user).apply()
    }
    /** The last farm options used (forest or graveyard), so the dialog opens with them. null = auto. */
    fun farmOpts(graveyard: Boolean): FarmOpts {
        val m = (prefs.getString(if (graveyard) "farm:grave" else "farm:forest", "") ?: "")
            .split(';').mapNotNull { it.split('=', limit = 2).takeIf { p -> p.size == 2 }?.let { p -> p[0] to p[1] } }.toMap()
        val d = FarmOpts(graveyard = graveyard)
        fun i(k: String, def: Int) = m[k]?.toIntOrNull() ?: def
        fun n(k: String, def: Int?) = if (m[k] == "auto") null else m[k]?.toIntOrNull() ?: def
        return d.copy(
            kills = i("kills", if (graveyard) 10 else d.kills), mode = m["mode"] ?: d.mode, fairy = m["fairy"] ?: d.fairy,
            healBelowPct = i("heal", d.healBelowPct), skillBelowPct = i("skill", d.skillBelowPct), keepGems = i("gems", d.keepGems),
            bankOver = n("over", d.bankOver), bankKeep = n("keep", d.bankKeep), restorePct = i("restore", d.restorePct), goldGoal = i("goal", d.goldGoal),
        )
    }
    fun saveFarmOpts(o: FarmOpts) {
        val v = "kills=${o.kills};mode=${o.mode};fairy=${o.fairy};heal=${o.healBelowPct};skill=${o.skillBelowPct};gems=${o.keepGems};" +
            "over=${o.bankOver ?: "auto"};keep=${o.bankKeep ?: "auto"};restore=${o.restorePct};goal=${o.goldGoal}"
        prefs.edit().putString(if (o.graveyard) "farm:grave" else "farm:forest", v).apply()
    }
    fun forget(user: String) {
        prefs.edit().putStringSet("chars", characters().toSet() - user).remove("pw:$user").apply()
    }
}
