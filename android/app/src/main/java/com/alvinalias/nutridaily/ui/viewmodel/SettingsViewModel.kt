package com.alvinalias.nutridaily.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alvinalias.nutridaily.data.keystore.KeystoreManager
import com.alvinalias.nutridaily.data.local.entity.PhaseTargetEntity
import com.alvinalias.nutridaily.data.repository.DiaryRepository
import com.alvinalias.nutridaily.data.supabase.AuthRepository
import com.alvinalias.nutridaily.data.supabase.AuthState
import com.alvinalias.nutridaily.data.supabase.HouseholdMemberDto
import com.alvinalias.nutridaily.data.supabase.HouseholdRepository
import com.alvinalias.nutridaily.domain.util.TimeUtil
import com.alvinalias.nutridaily.ui.HealthConnectUtil
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SettingsUiState(
    val isHealthConnectAvailable: Boolean = false,
    val isHealthConnectOptedIn: Boolean = false,
    val themeMode: String = "system", // "system" | "light" | "dark"
    val authState: AuthState = AuthState.SignedOut,
    val emailInput: String = "",
    val otpInput: String = "",
    val authError: String? = null,
    val isSyncing: Boolean = false,
    val syncMessage: String? = null,
    val syncNoticeId: Long = 0L,
    val activeHouseholdId: String? = null,
    val householdMembers: List<HouseholdMemberDto> = emptyList(),
    val memberAliases: Map<String, String> = emptyMap(),
    val lastInviteToken: String? = null,
    val householdStatusMessage: String? = null,
    val activeTodayTarget: PhaseTargetEntity? = null,
    val upcomingTarget: PhaseTargetEntity? = null,
    val phaseTargetHistory: List<PhaseTargetEntity> = emptyList(),
    val hasAddEventsToday: Boolean = false,
    val lastSyncText: String? = null
)

class SettingsViewModel(
    private val keystoreManager: KeystoreManager,
    private val authRepository: AuthRepository,
    private val householdRepository: HouseholdRepository? = null,
    private val diaryRepository: DiaryRepository? = null,
    private val onTargetsMutated: () -> Unit = {}
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()
    private var syncAutoClearJob: Job? = null

    init {
        val lastTs = keystoreManager.getLastSyncTimestamp()
        _uiState.value = _uiState.value.copy(
            isHealthConnectOptedIn = keystoreManager.isHealthConnectOptedIn(),
            themeMode = keystoreManager.getThemeMode(),
            authState = authRepository.authState.value,
            activeHouseholdId = keystoreManager.getActiveHouseholdId(),
            lastSyncText = formatLastSyncText(lastTs)
        )

        viewModelScope.launch {
            authRepository.authState.collect { state ->
                _uiState.value = _uiState.value.copy(authState = state)
                if (state is AuthState.SignedIn) {
                    refreshHousehold()
                }
                refreshPhaseTargets()
            }
        }
        refreshPhaseTargets()
    }

    private suspend fun reloadPhaseTargets(uid: String = authRepository.getCurrentUserId()) {
        val repo = diaryRepository ?: return
        val today = TimeUtil.todayLocalDayKey()
        val history = repo.getPhaseTargetHistory(uid)
        val activeToday = repo.getCurrentPhaseTarget(uid, today)
        val upcoming = history.firstOrNull { it.effectiveFromDay > today }
        val hasAddToday = repo.hasAddEventsOnDay(uid, today)
        _uiState.value = _uiState.value.copy(
            activeTodayTarget = activeToday,
            upcomingTarget = upcoming,
            phaseTargetHistory = history,
            hasAddEventsToday = hasAddToday
        )
    }

    fun refreshPhaseTargets() {
        val uid = authRepository.getCurrentUserId()
        viewModelScope.launch {
            reloadPhaseTargets(uid)
        }
    }

    fun savePhaseTarget(
        kcal: Double,
        proteinG: Double,
        carbsG: Double,
        fatG: Double,
        fiberG: Double,
        sodiumMg: Double,
        potassiumMg: Double,
        applyToday: Boolean = true,
        onSaved: () -> Unit = {}
    ) {
        val repo = diaryRepository ?: return
        val uid = authRepository.getCurrentUserId()
        viewModelScope.launch {
            repo.savePhaseTarget(
                userId = uid,
                kcal = kcal,
                proteinG = proteinG,
                carbsG = carbsG,
                fatG = fatG,
                fiberG = fiberG,
                sodiumMg = sodiumMg,
                potassiumMg = potassiumMg,
                applyToday = applyToday
            )
            reloadPhaseTargets(uid)
            onTargetsMutated()
            onSaved()
        }
    }

    fun checkHealthConnect(context: Context) {
        val available = HealthConnectUtil.isHealthConnectAvailable(context)
        _uiState.value = _uiState.value.copy(isHealthConnectAvailable = available)
    }

    fun setHealthConnectOptIn(optIn: Boolean) {
        keystoreManager.saveHealthConnectOptIn(optIn)
        _uiState.value = _uiState.value.copy(isHealthConnectOptedIn = optIn)
    }

    fun setThemeMode(mode: String) {
        val normalized = when (mode) {
            "light", "dark" -> mode
            else -> "system"
        }
        keystoreManager.saveThemeMode(normalized)
        _uiState.value = _uiState.value.copy(themeMode = normalized)
    }

    fun setEmailInput(email: String) {
        _uiState.value = _uiState.value.copy(emailInput = email)
    }

    fun setOtpInput(otp: String) {
        _uiState.value = _uiState.value.copy(otpInput = otp)
    }

    fun sendEmailOtp() {
        val email = _uiState.value.emailInput.trim()
        if (email.isEmpty()) return
        viewModelScope.launch {
            authRepository.sendEmailOtp(email)
        }
    }

    fun updateLastSyncTimestamp(tsMs: Long = System.currentTimeMillis()) {
        keystoreManager.saveLastSyncTimestamp(tsMs)
        _uiState.value = _uiState.value.copy(lastSyncText = formatLastSyncText(tsMs))
    }

    private fun formatLastSyncText(tsMs: Long): String? {
        if (tsMs <= 0L) return null
        val nowMs = System.currentTimeMillis()
        val diffSec = (nowMs - tsMs) / 1000
        return when {
            diffSec < 60 -> "Last synced: Just now"
            diffSec < 3600 -> "Last synced: ${diffSec / 60}m ago"
            else -> {
                val sdf = java.text.SimpleDateFormat("h:mm a", java.util.Locale.US)
                "Last synced: Today at ${sdf.format(java.util.Date(tsMs))}"
            }
        }
    }

    fun verifyEmailOtp() {
        val email = _uiState.value.emailInput.trim()
        val otp = _uiState.value.otpInput.trim()
        if (email.isEmpty() || otp.isEmpty()) return
        viewModelScope.launch {
            authRepository.verifyEmailOtp(email, otp)
        }
    }

    fun signOut() {
        viewModelScope.launch {
            authRepository.signOut()
            _uiState.value = _uiState.value.copy(
                activeHouseholdId = null,
                householdMembers = emptyList(),
                lastInviteToken = null
            )
        }
    }

    fun setSyncing(syncing: Boolean) {
        _uiState.value = _uiState.value.copy(isSyncing = syncing)
    }

    fun setSyncMessage(msg: String?) {
        _uiState.value = _uiState.value.copy(syncMessage = msg)
    }

    fun notifySyncResult(msg: String, autoDismissMs: Long = 4000L) {
        syncAutoClearJob?.cancel()
        val nextId = _uiState.value.syncNoticeId + 1L
        _uiState.value = _uiState.value.copy(
            syncMessage = msg,
            syncNoticeId = nextId
        )
        if (autoDismissMs > 0L) {
            syncAutoClearJob = viewModelScope.launch {
                delay(autoDismissMs)
                if (_uiState.value.syncNoticeId == nextId && !_uiState.value.isSyncing) {
                    _uiState.value = _uiState.value.copy(syncMessage = null)
                }
            }
        }
    }

    fun refreshHousehold() {
        val repo = householdRepository ?: return
        val uid = authRepository.getCurrentUserId()
        if (uid == "local-user") return
        viewModelScope.launch {
            val hid = try { repo.fetchCurrentHouseholdId(uid) } catch (_: Exception) { null }
            val members = if (hid != null) {
                try { repo.listMembers(hid) } catch (_: Exception) { emptyList() }
            } else emptyList()
            val aliases = members.mapNotNull { m ->
                val serverName = m.displayName.trim().takeIf { it.isNotEmpty() }
                if (serverName != null) {
                    keystoreManager.saveMemberAlias(m.userId, serverName)
                }
                val resolved = serverName ?: keystoreManager.getMemberAlias(m.userId)
                resolved?.let { m.userId to it }
            }.toMap()
            _uiState.value = _uiState.value.copy(
                activeHouseholdId = hid,
                householdMembers = members,
                memberAliases = aliases
            )
        }
    }

    fun setMemberAlias(userId: String, alias: String) {
        val trimmed = alias.trim()
        keystoreManager.saveMemberAlias(userId, trimmed)
        val updated = _uiState.value.memberAliases.toMutableMap()
        if (trimmed.isEmpty()) updated.remove(userId) else updated[userId] = trimmed
        _uiState.value = _uiState.value.copy(memberAliases = updated)

        val repo = householdRepository ?: return
        val hid = _uiState.value.activeHouseholdId ?: return
        if (authRepository.getCurrentUserId() == "local-user") return
        viewModelScope.launch {
            val res = repo.updateMemberDisplayName(hid, userId, trimmed)
            if (res.isFailure) {
                _uiState.value = _uiState.value.copy(
                    householdStatusMessage = "Saved locally; cloud member-name update deferred: ${res.exceptionOrNull()?.message ?: "offline"}"
                )
            } else {
                _uiState.value = _uiState.value.copy(householdStatusMessage = "Member name synced")
            }
        }
    }

    fun createHousehold(name: String) {
        val repo = householdRepository ?: return
        val uid = authRepository.getCurrentUserId()
        viewModelScope.launch {
            val res = repo.createHousehold(uid, name)
            if (res.isSuccess) {
                refreshHousehold()
                _uiState.value = _uiState.value.copy(householdStatusMessage = "Household created")
            } else {
                _uiState.value = _uiState.value.copy(householdStatusMessage = res.exceptionOrNull()?.message)
            }
        }
    }

    fun inviteMember(email: String) {
        val repo = householdRepository ?: return
        val hid = _uiState.value.activeHouseholdId ?: return
        val uid = authRepository.getCurrentUserId()
        viewModelScope.launch {
            val res = repo.inviteMember(hid, uid, email)
            if (res.isSuccess) {
                _uiState.value = _uiState.value.copy(
                    lastInviteToken = res.getOrNull(),
                    householdStatusMessage = "Invite created! Share token with your partner."
                )
            } else {
                _uiState.value = _uiState.value.copy(householdStatusMessage = res.exceptionOrNull()?.message)
            }
        }
    }

    fun acceptInvite(token: String) {
        val repo = householdRepository ?: return
        viewModelScope.launch {
            val res = repo.acceptInvite(token)
            if (res.isSuccess) {
                refreshHousehold()
                _uiState.value = _uiState.value.copy(householdStatusMessage = "Joined household!")
            } else {
                _uiState.value = _uiState.value.copy(householdStatusMessage = res.exceptionOrNull()?.message)
            }
        }
    }

    fun removeOrLeaveHousehold(targetUserId: String = authRepository.getCurrentUserId()) {
        val repo = householdRepository ?: return
        val hid = _uiState.value.activeHouseholdId ?: return
        val actorUserId = authRepository.getCurrentUserId()
        viewModelScope.launch {
            val res = repo.removeOrLeaveMember(hid, targetUserId, actorUserId)
            if (res.isSuccess) {
                refreshHousehold()
                _uiState.value = _uiState.value.copy(householdStatusMessage = "Membership updated")
            } else {
                _uiState.value = _uiState.value.copy(householdStatusMessage = res.exceptionOrNull()?.message)
            }
        }
    }
}
