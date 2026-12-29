package com.yopos.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.yopos.app.domain.model.ThemeModeOption
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "yopos_session_prefs")

@Singleton
class SessionPreferences @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val ORG_ID = stringPreferencesKey("org_id")
        val LAST_ACTIVE_OUTLET = stringPreferencesKey("last_active_outlet")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val QUICK_LOCK_PIN = stringPreferencesKey("quick_lock_pin")
        val PIN_LOCKOUT_UNTIL_MS = longPreferencesKey("pin_lockout_until_ms")
        val PRIVACY_MODE = booleanPreferencesKey("privacy_mode")
        fun userLastOutletKey(orgId: String, uid: String) =
            stringPreferencesKey("last_outlet_${orgId}_${uid}")
    }

    val orgIdFlow: Flow<String> = context.dataStore.data.map { it[Keys.ORG_ID] ?: "default_org" }
    val lastActiveOutletFlow: Flow<String?> = context.dataStore.data.map { it[Keys.LAST_ACTIVE_OUTLET] }
    val themeModeFlow: Flow<ThemeModeOption> = context.dataStore.data.map {
        ThemeModeOption.fromKey(it[Keys.THEME_MODE] ?: "dark")
    }
    val privacyModeFlow: Flow<Boolean> = context.dataStore.data.map { it[Keys.PRIVACY_MODE] ?: false }
    val quickLockPinFlow: Flow<String> = context.dataStore.data.map { it[Keys.QUICK_LOCK_PIN] ?: "0000" }
    val pinLockoutUntilFlow: Flow<Long> = context.dataStore.data.map { it[Keys.PIN_LOCKOUT_UNTIL_MS] ?: 0L }

    suspend fun getOrgId(): String = orgIdFlow.first()

    suspend fun setOrgId(orgId: String) {
        context.dataStore.edit { it[Keys.ORG_ID] = orgId }
    }

    suspend fun getLastOutletForUser(orgId: String, uid: String): String? =
        context.dataStore.data.map {
            it[Keys.userLastOutletKey(orgId, uid)] ?: it[Keys.LAST_ACTIVE_OUTLET]
        }.first()

    suspend fun setLastActiveOutlet(orgId: String, uid: String?, outletId: String?) {
        context.dataStore.edit { prefs ->
            if (outletId == null) {
                prefs.remove(Keys.LAST_ACTIVE_OUTLET)
            } else {
                prefs[Keys.LAST_ACTIVE_OUTLET] = outletId
                if (!uid.isNullOrBlank()) {
                    prefs[Keys.userLastOutletKey(orgId, uid)] = outletId
                }
            }
        }
    }

    suspend fun setThemeMode(mode: ThemeModeOption) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.key }
    }

    suspend fun setPrivacyMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PRIVACY_MODE] = enabled }
    }

    suspend fun setQuickLockPin(pin: String) {
        context.dataStore.edit { it[Keys.QUICK_LOCK_PIN] = pin }
    }

    suspend fun setPinLockoutUntil(untilMs: Long) {
        context.dataStore.edit {
            if (untilMs <= 0L) it.remove(Keys.PIN_LOCKOUT_UNTIL_MS)
            else it[Keys.PIN_LOCKOUT_UNTIL_MS] = untilMs
        }
    }
}
