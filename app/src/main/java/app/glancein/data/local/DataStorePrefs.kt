package app.glancein.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.glancein.kiosk.domain.kiosk.CooldownStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

private val Context.glanceInDataStore: DataStore<Preferences> by preferencesDataStore(name = "glancein_prefs")

class DataStorePrefs(
    private val context: Context,
) : CooldownStore {
    suspend fun getAdminPinHash(): String? =
        context.glanceInDataStore.data.first()[KEY_ADMIN_PIN_HASH]

    suspend fun setAdminPinHash(hash: String) {
        context.glanceInDataStore.edit { prefs ->
            prefs[KEY_ADMIN_PIN_HASH] = hash
        }
    }

    suspend fun getWebhookUrl(): String =
        context.glanceInDataStore.data.first()[KEY_WEBHOOK_URL].orEmpty()

    suspend fun setWebhookUrl(url: String) {
        context.glanceInDataStore.edit { prefs ->
            prefs[KEY_WEBHOOK_URL] = url
        }
    }

    suspend fun getWebhookSecret(): String =
        context.glanceInDataStore.data.first()[KEY_WEBHOOK_SECRET].orEmpty()

    suspend fun setWebhookSecret(secret: String) {
        context.glanceInDataStore.edit { prefs ->
            prefs[KEY_WEBHOOK_SECRET] = secret
        }
    }

    override fun getCooldownUntilWallMs(employeeId: String): Long? = runBlocking {
        context.glanceInDataStore.data.first()[cooldownKey(employeeId)]
    }

    override fun setCooldownUntilWallMs(
        employeeId: String,
        untilWallMs: Long,
    ) {
        runBlocking {
            context.glanceInDataStore.edit { prefs ->
                prefs[cooldownKey(employeeId)] = untilWallMs
            }
        }
    }

    private fun cooldownKey(employeeId: String): Preferences.Key<Long> =
        longPreferencesKey("cooldown_$employeeId")

    private companion object {
        val KEY_ADMIN_PIN_HASH = stringPreferencesKey("admin_pin_hash")
        val KEY_WEBHOOK_URL = stringPreferencesKey("webhook_url")
        val KEY_WEBHOOK_SECRET = stringPreferencesKey("webhook_secret")
    }
}
