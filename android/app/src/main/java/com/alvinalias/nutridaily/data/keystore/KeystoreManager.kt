package com.alvinalias.nutridaily.data.keystore

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys

class KeystoreManager(
    context: Context,
    private val overridePrefs: SharedPreferences? = null
) {

    private val prefs: SharedPreferences by lazy {
        overridePrefs ?: try {
            val masterKeyAlias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)

            EncryptedSharedPreferences.create(
                PREFS_FILENAME,
                masterKeyAlias,
                context,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.values().first(),
                EncryptedSharedPreferences.PrefValueEncryptionScheme.values().first()
            )
        } catch (e: Exception) {
            // Secure fail closed: Never store credentials in unencrypted SharedPreferences
            throw SecurityException("Failed to initialize Android Keystore EncryptedSharedPreferences: ${e.message}", e)
        }
    }

    fun saveLastSyncTimestamp(timestampMs: Long) {
        prefs.edit().putLong("last_sync_timestamp_ms", timestampMs).apply()
    }

    fun getLastSyncTimestamp(): Long = prefs.getLong("last_sync_timestamp_ms", 0L)

    fun saveSupabaseSessionToken(token: String) {
        prefs.edit().putString(KEY_SUPABASE_SESSION, token).apply()
    }

    fun getSupabaseSessionToken(): String? = prefs.getString(KEY_SUPABASE_SESSION, null)

    fun saveSupabaseSessionJson(sessionJson: String) {
        prefs.edit().putString(KEY_SUPABASE_SESSION_JSON, sessionJson).apply()
    }

    fun getSupabaseSessionJson(): String? = prefs.getString(KEY_SUPABASE_SESSION_JSON, null)

    fun clearSession() {
        prefs.edit()
            .remove(KEY_SUPABASE_SESSION)
            .remove(KEY_SUPABASE_SESSION_JSON)
            .remove(KEY_HOUSEHOLD_ID)
            .apply()
    }

    fun saveHealthConnectOptIn(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HC_OPT_IN, enabled).apply()
    }

    fun isHealthConnectOptedIn(): Boolean = prefs.getBoolean(KEY_HC_OPT_IN, false)

    fun saveActiveHouseholdId(householdId: String?) {
        val editor = prefs.edit()
        if (householdId == null) editor.remove(KEY_HOUSEHOLD_ID) else editor.putString(KEY_HOUSEHOLD_ID, householdId)
        editor.apply()
    }

    fun getActiveHouseholdId(): String? = prefs.getString(KEY_HOUSEHOLD_ID, null)

    fun getStapleFoodIds(userId: String): Set<String> {
        val raw = prefs.getString("${KEY_STAPLE_FOOD_IDS_PREFIX}$userId", null) ?: return emptySet()
        return raw.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    fun setFoodStaple(userId: String, foodId: String, isStaple: Boolean): Set<String> {
        val updated = getStapleFoodIds(userId).toMutableSet()
        if (isStaple) updated.add(foodId) else updated.remove(foodId)
        prefs.edit().putString("${KEY_STAPLE_FOOD_IDS_PREFIX}$userId", updated.sorted().joinToString("\n")).apply()
        return updated
    }

    fun getWeightUnit(): String = prefs.getString(KEY_WEIGHT_UNIT, "kg") ?: "kg"

    fun saveWeightUnit(unit: String) {
        val normalized = if (unit == "lbs") "lbs" else "kg"
        prefs.edit().putString(KEY_WEIGHT_UNIT, normalized).apply()
    }

    fun getMemberAlias(userId: String): String? =
        prefs.getString("${KEY_MEMBER_ALIAS_PREFIX}$userId", null)?.takeIf { it.isNotBlank() }

    fun getAllMemberAliases(): Map<String, String> =
        prefs.all.entries.mapNotNull { (key, value) ->
            if (key.startsWith(KEY_MEMBER_ALIAS_PREFIX)) {
                val str = (value as? String)?.trim()
                if (!str.isNullOrEmpty()) key.removePrefix(KEY_MEMBER_ALIAS_PREFIX) to str else null
            } else null
        }.toMap()

    fun saveMemberAlias(userId: String, alias: String) {
        val trimmed = alias.trim()
        val editor = prefs.edit()
        if (trimmed.isEmpty()) editor.remove("${KEY_MEMBER_ALIAS_PREFIX}$userId")
        else editor.putString("${KEY_MEMBER_ALIAS_PREFIX}$userId", trimmed)
        editor.apply()
    }

    fun getThemeMode(): String = prefs.getString(KEY_THEME_MODE, "system") ?: "system"

    fun saveThemeMode(mode: String) {
        val normalized = when (mode) {
            "light", "dark" -> mode
            else -> "system"
        }
        prefs.edit().putString(KEY_THEME_MODE, normalized).apply()
    }

    companion object {
        private const val PREFS_FILENAME = "nutridaily_secure_prefs"
        private const val KEY_SUPABASE_SESSION = "supabase_session_token"
        private const val KEY_SUPABASE_SESSION_JSON = "supabase_session_json"
        private const val KEY_HC_OPT_IN = "hc_opt_in"
        private const val KEY_HOUSEHOLD_ID = "active_household_id"
        private const val KEY_STAPLE_FOOD_IDS_PREFIX = "staple_food_ids_"
        private const val KEY_WEIGHT_UNIT = "weight_unit"
        private const val KEY_MEMBER_ALIAS_PREFIX = "household_member_alias_"
        private const val KEY_THEME_MODE = "theme_mode"
    }
}
