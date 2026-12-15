package app.glancein.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.glancein.kiosk.domain.kiosk.CooldownStore
import com.glancein.kiosk.domain.kiosk.LastPunchInfo
import com.glancein.kiosk.domain.model.PunchType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

internal val Context.glanceInDataStore: DataStore<Preferences> by preferencesDataStore(name = "glancein_prefs")

class DataStorePrefs(private val context: Context) : CooldownStore {
    suspend fun getAdminPinHash(): String? = context.glanceInDataStore.data.first()[KEY_ADMIN_PIN_HASH]

    suspend fun setAdminPinHash(hash: String) {
        context.glanceInDataStore.edit { prefs ->
            prefs[KEY_ADMIN_PIN_HASH] = hash
        }
    }

    suspend fun getWebhookUrl(): String = context.glanceInDataStore.data.first()[KEY_WEBHOOK_URL].orEmpty()

    suspend fun setWebhookUrl(url: String) {
        context.glanceInDataStore.edit { prefs ->
            prefs[KEY_WEBHOOK_URL] = url
        }
    }

    suspend fun getWebhookSecret(): String = context.glanceInDataStore.data.first()[KEY_WEBHOOK_SECRET].orEmpty()

    suspend fun setWebhookSecret(secret: String) {
        context.glanceInDataStore.edit { prefs ->
            prefs[KEY_WEBHOOK_SECRET] = secret
        }
    }

    override fun getCooldownUntilWallMs(employeeId: String): Long? = runBlocking {
        context.glanceInDataStore.data.first()[cooldownKey(employeeId)]
    }

    override fun setCooldownUntilWallMs(employeeId: String, untilWallMs: Long) {
        runBlocking {
            context.glanceInDataStore.edit { prefs ->
                prefs[cooldownKey(employeeId)] = untilWallMs
            }
        }
    }

    override fun getLastPunch(employeeId: String): LastPunchInfo? = runBlocking {
        val prefs = context.glanceInDataStore.data.first()
        val typeName = prefs[lastPunchTypeKey(employeeId)] ?: return@runBlocking null
        val wallMs = prefs[lastPunchWallKey(employeeId)] ?: return@runBlocking null
        val type = runCatching { PunchType.valueOf(typeName) }.getOrNull() ?: return@runBlocking null
        LastPunchInfo(type = type, wallMs = wallMs)
    }

    override fun setLastPunch(employeeId: String, info: LastPunchInfo) {
        runBlocking {
            context.glanceInDataStore.edit { prefs ->
                prefs[lastPunchTypeKey(employeeId)] = info.type.name
                prefs[lastPunchWallKey(employeeId)] = info.wallMs
            }
        }
    }

    private fun cooldownKey(employeeId: String): Preferences.Key<Long> = longPreferencesKey("cooldown_$employeeId")

    private fun lastPunchTypeKey(employeeId: String): Preferences.Key<String> =
        stringPreferencesKey("last_punch_type_$employeeId")

    private fun lastPunchWallKey(employeeId: String): Preferences.Key<Long> =
        longPreferencesKey("last_punch_wall_$employeeId")

    private companion object {
        val KEY_ADMIN_PIN_HASH = stringPreferencesKey("admin_pin_hash")
        val KEY_WEBHOOK_URL = stringPreferencesKey("webhook_url")
        val KEY_WEBHOOK_SECRET = stringPreferencesKey("webhook_secret")
    }
}
