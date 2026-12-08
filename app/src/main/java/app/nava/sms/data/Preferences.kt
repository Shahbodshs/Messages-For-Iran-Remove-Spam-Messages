package app.nava.sms.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.*

private val Context.preferences by preferencesDataStore("nava_preferences")
data class Preferences(val protection: Boolean = true, val appearance: String = "system", val dynamic: Boolean = false,
    val language: String = "system", val notifications: Boolean = true, val previews: Boolean = true,
    val historyScanComplete: Boolean = false)
class SettingsStore(private val context: Context) {
    val flow = context.preferences.data.map { p -> Preferences(
        p[booleanPreferencesKey("protection")] ?: true, p[stringPreferencesKey("appearance")] ?: "system",
        p[booleanPreferencesKey("dynamic")] ?: false, p[stringPreferencesKey("language")] ?: "system",
        p[booleanPreferencesKey("notifications")] ?: true, p[booleanPreferencesKey("previews")] ?: true,
        p[booleanPreferencesKey("history_scan_v5_complete")] ?: false) }
    suspend fun boolean(key: String, value: Boolean) { context.preferences.edit { it[booleanPreferencesKey(key)] = value } }
    suspend fun string(key: String, value: String) { context.preferences.edit { it[stringPreferencesKey(key)] = value } }
}
