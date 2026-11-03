package com.player1.app.vault

import android.content.SharedPreferences

/** [LegacyVaultPrefs] over the real `vault_prefs` file. A value of an unexpected type reads as the default. */
class SharedPreferencesVaultPrefs(private val prefs: SharedPreferences) : LegacyVaultPrefs {
    override fun getString(key: String): String? = try { prefs.getString(key, null) } catch (_: ClassCastException) { null }
    override fun getLong(key: String, default: Long): Long = try { prefs.getLong(key, default) } catch (_: ClassCastException) { default }
    override fun getInt(key: String, default: Int): Int = try { prefs.getInt(key, default) } catch (_: ClassCastException) { default }
    override fun allKeys(): Set<String> = prefs.all.keys.toSet()

    override fun remove(keys: Collection<String>) {
        val editor = prefs.edit()
        keys.forEach { editor.remove(it) }
        editor.commit()
    }
}
