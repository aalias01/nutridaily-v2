package com.alvinalias.nutridaily.data.supabase

import androidx.room.withTransaction
import com.alvinalias.nutridaily.data.keystore.KeystoreManager
import com.alvinalias.nutridaily.data.local.NutriDailyDatabase
import com.alvinalias.nutridaily.data.sync.SnapshotMergeUtil
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.OtpType
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.OTP
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed class AuthState {
    object SignedOut : AuthState()
    object LocalOffline : AuthState()
    object OtpSent : AuthState()
    data class SignedIn(val userId: String, val email: String) : AuthState()
    data class Error(val message: String) : AuthState()
}

class AuthRepository(
    private val keystoreManager: KeystoreManager,
    private val db: NutriDailyDatabase? = null,
    private val supabaseClientProvider: () -> SupabaseClient? = { SupabaseClientManager.getClient() }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _authState = MutableStateFlow<AuthState>(AuthState.SignedOut)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _currentUserIdFlow = MutableStateFlow("local-user")
    val currentUserIdFlow: StateFlow<String> = _currentUserIdFlow.asStateFlow()

    private var activeUserId: String
        get() = _currentUserIdFlow.value
        set(value) {
            _currentUserIdFlow.value = value
        }

    init {
        val client = supabaseClientProvider()
        if (client == null) {
            activeUserId = "local-user"
            _authState.value = AuthState.LocalOffline
        } else {
            // Observe supabase-kt SessionStatus so cold-launch keystore sessions restore asynchronously
            scope.launch {
                client.auth.sessionStatus.collect { status ->
                    when (status) {
                        is SessionStatus.Authenticated -> {
                            val user = status.session.user
                            val uid = user?.id
                            if (uid != null) {
                                try {
                                    migrateLocalUserDataIfNeeded(uid)
                                    activeUserId = uid
                                    _authState.value = AuthState.SignedIn(uid, user.email ?: "user@nutridaily.app")
                                } catch (e: Exception) {
                                    _authState.value = AuthState.Error(e.message ?: "Session migration failed")
                                }
                            }
                        }
                        is SessionStatus.NotAuthenticated -> {
                            if (_authState.value !is AuthState.OtpSent) {
                                activeUserId = "local-user"
                                _authState.value = AuthState.SignedOut
                            }
                        }
                        else -> {
                            // Initializing / RefreshFailure -> retain current state until resolved
                        }
                    }
                }
            }
        }
    }

    fun getCurrentUserId(): String = activeUserId

    suspend fun sendEmailOtp(email: String): Result<Unit> {
        val client = supabaseClientProvider()
            ?: return Result.failure(IllegalStateException("Supabase client not configured. Running in local mode."))

        return try {
            client.auth.signInWith(OTP) {
                this.email = email
            }
            _authState.value = AuthState.OtpSent
            Result.success(Unit)
        } catch (e: Exception) {
            _authState.value = AuthState.Error(e.message ?: "Failed to send OTP")
            Result.failure(e)
        }
    }

    suspend fun verifyEmailOtp(email: String, token: String): Result<String> {
        val client = supabaseClientProvider()
            ?: return Result.failure(IllegalStateException("Supabase client not configured. Running in local mode."))

        return try {
            client.auth.verifyEmailOtp(
                type = OtpType.Email.EMAIL,
                email = email,
                token = token
            )
            val session = client.auth.currentSessionOrNull()
            val userId = session?.user?.id
                ?: throw IllegalStateException("Verified OTP but no Supabase user session returned")
            val accessToken = session.accessToken

            keystoreManager.saveSupabaseSessionToken(accessToken)
            migrateLocalUserDataIfNeeded(userId)
            activeUserId = userId
            _authState.value = AuthState.SignedIn(userId, email)
            Result.success(userId)
        } catch (e: Exception) {
            _authState.value = AuthState.Error(e.message ?: "OTP verification failed")
            Result.failure(e)
        }
    }

    suspend fun signOut() {
        try {
            supabaseClientProvider()?.auth?.signOut()
        } catch (_: Exception) {
        }
        keystoreManager.clearSession()
        activeUserId = "local-user"
        _authState.value = if (supabaseClientProvider() != null) AuthState.SignedOut else AuthState.LocalOffline
    }

    /**
     * Migrates pre-sign-in "local-user" data in Room to the authenticated Supabase UUID once.
     * Merges weights and day_goals cleanly on (userId, dayKey) so re-signing in never throws SQLiteConstraintException.
     */
    suspend fun migrateLocalUserDataIfNeeded(realUserId: String) {
        val database = db ?: return
        if (realUserId == "local-user") return
        database.withTransaction {
            database.ledgerDao().migrateUserId("local-user", realUserId)
            database.foodDao().migrateUserId("local-user", realUserId)
            database.targetDao().migrateUserId("local-user", realUserId)
            database.hcSyncDao().migrateUserId("local-user", realUserId)

            for (stapleFoodId in keystoreManager.getStapleFoodIds("local-user")) {
                keystoreManager.setFoodStaple(realUserId, stapleFoodId, true)
                keystoreManager.setFoodStaple("local-user", stapleFoodId, false)
            }

            val localWeights = database.weightDao().getAllWeightsForUser("local-user")
            for (localWeight in localWeights) {
                val existingReal = database.weightDao().getWeightByDay(realUserId, localWeight.dayKey)
                if (existingReal == null) {
                    database.weightDao().upsertWeight(localWeight.copy(userId = realUserId, synced = false))
                } else {
                    val mergeResult = SnapshotMergeUtil.mergeWeights(
                        primary = existingReal,
                        secondary = localWeight,
                        canonicalId = existingReal.id,
                        canonicalUserId = realUserId,
                        synced = if (existingReal.synced) false else existingReal.synced
                    )
                    if (mergeResult.secondaryWon) {
                        database.weightDao().upsertWeight(mergeResult.merged.copy(synced = false))
                    }
                    database.weightDao().deleteWeightById(localWeight.id)
                }
            }

            val localGoals = database.goalDao().getDayGoalsForUser("local-user")
            for (localGoal in localGoals) {
                val existingReal = database.goalDao().getDayGoal(realUserId, localGoal.dayKey)
                if (existingReal == null) {
                    database.goalDao().upsertDayGoal(localGoal.copy(userId = realUserId, synced = false))
                } else {
                    val mergeResult = SnapshotMergeUtil.mergeDayGoals(
                        primary = existingReal,
                        secondary = localGoal,
                        canonicalId = existingReal.id,
                        canonicalUserId = realUserId,
                        synced = existingReal.synced
                    )
                    if (mergeResult.secondaryWonAny) {
                        database.goalDao().upsertDayGoal(mergeResult.merged.copy(synced = false))
                    }
                    database.goalDao().deleteDayGoalById(localGoal.id)
                }
            }
        }
    }
}
