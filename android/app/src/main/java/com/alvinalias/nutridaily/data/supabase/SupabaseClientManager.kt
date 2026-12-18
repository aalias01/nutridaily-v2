package com.alvinalias.nutridaily.data.supabase

import com.alvinalias.nutridaily.data.keystore.KeystoreManager
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.MemoryCodeVerifierCache
import io.github.jan.supabase.auth.MemorySessionManager
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.user.UserSession
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class KeystoreSessionManager(
    private val keystoreManager: KeystoreManager
) : SessionManager {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun saveSession(session: UserSession) {
        keystoreManager.saveSupabaseSessionJson(json.encodeToString(session))
        keystoreManager.saveSupabaseSessionToken(session.accessToken)
    }

    override suspend fun loadSession(): UserSession? {
        val raw = keystoreManager.getSupabaseSessionJson() ?: return null
        return try {
            json.decodeFromString<UserSession>(raw)
        } catch (e: Exception) {
            null
        }
    }

    override suspend fun deleteSession() {
        keystoreManager.clearSession()
    }
}

object SupabaseClientManager {
    private var client: SupabaseClient? = null

    fun normalizeSupabaseUrl(rawUrl: String): String {
        var cleaned = rawUrl.trim().trim('"', '\'')
        while (cleaned.endsWith("/")) {
            cleaned = cleaned.dropLast(1)
        }
        val restSuffix = "/rest/v1"
        val authSuffix = "/auth/v1"
        if (cleaned.endsWith(restSuffix, ignoreCase = true)) {
            cleaned = cleaned.dropLast(restSuffix.length)
        } else if (cleaned.endsWith(authSuffix, ignoreCase = true)) {
            cleaned = cleaned.dropLast(authSuffix.length)
        }
        while (cleaned.endsWith("/")) {
            cleaned = cleaned.dropLast(1)
        }
        return cleaned
    }

    fun initialize(url: String, apiKey: String, keystoreManager: KeystoreManager? = null): SupabaseClient {
        val normalizedUrl = normalizeSupabaseUrl(url)
        val c = createSupabaseClient(
            supabaseUrl = normalizedUrl,
            supabaseKey = apiKey.trim().trim('"', '\'')
        ) {
            install(Auth) {
                sessionManager = if (keystoreManager != null) {
                    KeystoreSessionManager(keystoreManager)
                } else {
                    MemorySessionManager()
                }
                codeVerifierCache = MemoryCodeVerifierCache()
            }
            install(Postgrest)
        }
        client = c
        return c
    }

    fun getClient(): SupabaseClient? = client

    fun isConfigured(): Boolean = client != null

    internal fun resetForTests() {
        client = null
    }
}
