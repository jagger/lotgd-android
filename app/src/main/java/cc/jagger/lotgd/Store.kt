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
    fun forget(user: String) {
        prefs.edit().putStringSet("chars", characters().toSet() - user).remove("pw:$user").apply()
    }
}
