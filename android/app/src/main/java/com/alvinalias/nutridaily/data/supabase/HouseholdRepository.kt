package com.alvinalias.nutridaily.data.supabase

import com.alvinalias.nutridaily.data.keystore.KeystoreManager
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID

@Serializable
data class HouseholdDto(
    val id: String,
    @SerialName("owner_user_id") val ownerUserId: String,
    val name: String
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class HouseholdMemberDto(
    val id: String,
    @SerialName("household_id") val householdId: String,
    @SerialName("user_id") val userId: String,
    val role: String = "member",
    @EncodeDefault @SerialName("display_name") val displayName: String = ""
)

@Serializable
data class HouseholdInviteDto(
    val id: String,
    @SerialName("household_id") val householdId: String,
    @SerialName("invited_by_user_id") val invitedByUserId: String,
    @SerialName("invite_email") val inviteEmail: String,
    val token: String,
    val status: String = "pending"
)

class HouseholdRepository(
    private val keystoreManager: KeystoreManager,
    private val supabaseProvider: () -> SupabaseClient? = { SupabaseClientManager.getClient() }
) {
    suspend fun fetchCurrentHouseholdId(userId: String): String? = withContext(Dispatchers.IO) {
        val client = supabaseProvider() ?: return@withContext keystoreManager.getActiveHouseholdId()
        if (userId == "local-user") return@withContext null
        try {
            client.auth.awaitInitialization()
            if (client.auth.currentSessionOrNull()?.user?.id != userId) {
                return@withContext keystoreManager.getActiveHouseholdId()
            }
            val members = client.from("household_members").select {
                filter { eq("user_id", userId) }
            }.decodeList<HouseholdMemberDto>()
            val hid = members.firstOrNull()?.householdId
            keystoreManager.saveActiveHouseholdId(hid)
            hid
        } catch (_: Exception) {
            keystoreManager.getActiveHouseholdId()
        }
    }

    suspend fun createHousehold(ownerUserId: String, name: String): Result<String> = withContext(Dispatchers.IO) {
        val client = supabaseProvider() ?: return@withContext Result.failure(IllegalStateException("Offline"))
        try {
            val householdId = UUID.randomUUID().toString()
            client.from("households").insert(
                HouseholdDto(id = householdId, ownerUserId = ownerUserId, name = name.ifBlank { "My Family" })
            )
            client.from("household_members").insert(
                HouseholdMemberDto(
                    id = UUID.randomUUID().toString(),
                    householdId = householdId,
                    userId = ownerUserId,
                    role = "owner"
                )
            )
            keystoreManager.saveActiveHouseholdId(householdId)
            Result.success(householdId)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun inviteMember(householdId: String, invitedByUserId: String, inviteEmail: String): Result<String> =
        withContext(Dispatchers.IO) {
            val client = supabaseProvider() ?: return@withContext Result.failure(IllegalStateException("Offline"))
            try {
                val token = UUID.randomUUID().toString().replace("-", "").take(12)
                client.from("household_invites").insert(
                    HouseholdInviteDto(
                        id = UUID.randomUUID().toString(),
                        householdId = householdId,
                        invitedByUserId = invitedByUserId,
                        inviteEmail = inviteEmail.trim().lowercase(),
                        token = token,
                        status = "pending"
                    )
                )
                Result.success(token)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun acceptInvite(token: String): Result<String> = withContext(Dispatchers.IO) {
        val client = supabaseProvider() ?: return@withContext Result.failure(IllegalStateException("Offline"))
        try {
            val result = client.postgrest.rpc(
                function = "accept_household_invite",
                parameters = buildJsonObject { put("invite_token", token.trim()) }
            ).decodeAs<String>()
            keystoreManager.saveActiveHouseholdId(result)
            Result.success(result)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun listMembers(householdId: String): List<HouseholdMemberDto> = withContext(Dispatchers.IO) {
        val client = supabaseProvider() ?: return@withContext emptyList()
        client.from("household_members").select {
            filter { eq("household_id", householdId) }
        }.decodeList<HouseholdMemberDto>()
    }

    suspend fun updateMemberDisplayName(
        householdId: String,
        targetUserId: String,
        displayName: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val client = supabaseProvider() ?: return@withContext Result.failure(IllegalStateException("Offline"))
        try {
            client.postgrest.rpc(
                function = "update_household_member_name",
                parameters = buildJsonObject {
                    put("p_household_id", householdId)
                    put("p_target_user_id", targetUserId)
                    put("p_display_name", displayName.trim())
                }
            )
            keystoreManager.saveMemberAlias(targetUserId, displayName)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun removeOrLeaveMember(
        householdId: String,
        userId: String,
        actorUserId: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val client = supabaseProvider() ?: return@withContext Result.failure(IllegalStateException("Offline"))
        try {
            client.from("household_members").delete {
                filter {
                    eq("household_id", householdId)
                    eq("user_id", userId)
                }
            }
            val currentActorId = actorUserId ?: client.auth.currentUserOrNull()?.id
            if (shouldClearActiveHousehold(householdId, userId, currentActorId)) {
                keystoreManager.saveActiveHouseholdId(null)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun shouldClearActiveHousehold(
        householdId: String,
        removedUserId: String,
        currentActorId: String?
    ): Boolean {
        return currentActorId != null &&
            removedUserId == currentActorId &&
            keystoreManager.getActiveHouseholdId() == householdId
    }
}
