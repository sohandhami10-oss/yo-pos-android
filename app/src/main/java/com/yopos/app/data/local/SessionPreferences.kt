package com.yopos.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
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

data class SavedPrinterConfig(
    val mode: String = "BLUETOOTH", // BLUETOOTH or NETWORK
    val name: String = "",
    val address: String = "", // BT MAC or IP
    val port: Int = 9100,
    val paperWidth: String = "80mm", // 58mm or 80mm
    val autoPrintBill: Boolean = false,
    val autoPrintKot: Boolean = false
) {
    val isConfigured: Boolean
        get() = address.isNotBlank()
}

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

        val PRINTER_MODE = stringPreferencesKey("printer_mode")
        val PRINTER_NAME = stringPreferencesKey("printer_name")
        val PRINTER_ADDRESS = stringPreferencesKey("printer_address")
        val PRINTER_PORT = intPreferencesKey("printer_port")
        val PRINTER_PAPER_WIDTH = stringPreferencesKey("printer_paper_width")
        val AUTO_PRINT_BILL = booleanPreferencesKey("auto_print_bill")
        val AUTO_PRINT_KOT = booleanPreferencesKey("auto_print_kot")
        val APP_LANGUAGE = stringPreferencesKey("app_language")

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
    val appLanguageFlow: Flow<String> = context.dataStore.data.map { it[Keys.APP_LANGUAGE] ?: "en" }

    val savedPrinterFlow: Flow<SavedPrinterConfig> = context.dataStore.data.map { prefs ->
        SavedPrinterConfig(
            mode = prefs[Keys.PRINTER_MODE] ?: "BLUETOOTH",
            name = prefs[Keys.PRINTER_NAME] ?: "",
            address = prefs[Keys.PRINTER_ADDRESS] ?: "",
            port = prefs[Keys.PRINTER_PORT] ?: 9100,
            paperWidth = prefs[Keys.PRINTER_PAPER_WIDTH] ?: "80mm",
            autoPrintBill = prefs[Keys.AUTO_PRINT_BILL] ?: false,
            autoPrintKot = prefs[Keys.AUTO_PRINT_KOT] ?: false
        )
    }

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

    suspend fun savePrinterConfig(cfg: SavedPrinterConfig) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PRINTER_MODE] = cfg.mode
            prefs[Keys.PRINTER_NAME] = cfg.name
            prefs[Keys.PRINTER_ADDRESS] = cfg.address
            prefs[Keys.PRINTER_PORT] = cfg.port
            prefs[Keys.PRINTER_PAPER_WIDTH] = cfg.paperWidth
            prefs[Keys.AUTO_PRINT_BILL] = cfg.autoPrintBill
            prefs[Keys.AUTO_PRINT_KOT] = cfg.autoPrintKot
        }
    }

    suspend fun setAppLanguage(langCode: String) {
        context.dataStore.edit { it[Keys.APP_LANGUAGE] = langCode }
    }
}
