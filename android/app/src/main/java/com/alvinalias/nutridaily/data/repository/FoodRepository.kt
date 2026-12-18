package com.alvinalias.nutridaily.data.repository

import com.alvinalias.nutridaily.data.local.NutriDailyDatabase
import com.alvinalias.nutridaily.data.local.entity.FoodEntity
import com.alvinalias.nutridaily.domain.model.FoodRecipe
import com.alvinalias.nutridaily.domain.model.FoodSnapshot
import com.alvinalias.nutridaily.domain.model.Per100
import com.alvinalias.nutridaily.domain.util.TimeUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

data class FoodImportProvenance(
    val sourceFoodId: String,
    val sourceOwnerId: String,
    val importedVersion: Int,
    val localModified: Boolean,
    val acknowledgedVersion: Int = 0
)

data class FoodItem(
    val id: String,
    val ownerUserId: String,
    val householdId: String?,
    val visibility: String, // "private" | "household"
    val name: String,
    val brand: String?,
    val per100: Per100,
    val version: Int = 1,
    val units: List<String> = emptyList(),
    val aliases: List<String> = emptyList(),
    val updatedAt: String,
    val recipe: FoodRecipe? = null
) {
    fun pieceGrams(): Double? = units.firstNotNullOfOrNull { unit ->
        if (unit.startsWith("piece:")) unit.removePrefix("piece:").toDoubleOrNull()?.takeIf { it > 0.0 }
        else null
    }

    fun importProvenance(): FoodImportProvenance? {
        val srcId = aliases.firstOrNull { it.startsWith(PREFIX_SRC_ID) }?.removePrefix(PREFIX_SRC_ID)
            ?.takeIf { it.isNotBlank() } ?: return null
        val srcOwner = aliases.firstOrNull { it.startsWith(PREFIX_SRC_OWNER) }?.removePrefix(PREFIX_SRC_OWNER)
            ?.takeIf { it.isNotBlank() } ?: return null
        val srcVer = aliases.firstOrNull { it.startsWith(PREFIX_SRC_VER) }?.removePrefix(PREFIX_SRC_VER)
            ?.toIntOrNull() ?: 1
        val ackVer = aliases.firstOrNull { it.startsWith(PREFIX_ACK_VER) }?.removePrefix(PREFIX_ACK_VER)
            ?.toIntOrNull() ?: 0
        val modified = aliases.any { it == FLAG_LOCAL_MODIFIED }
        return FoodImportProvenance(
            sourceFoodId = srcId,
            sourceOwnerId = srcOwner,
            importedVersion = srcVer,
            localModified = modified,
            acknowledgedVersion = ackVer
        )
    }

    companion object {
        const val PREFIX_SRC_ID = "__src_id:"
        const val PREFIX_SRC_OWNER = "__src_owner:"
        const val PREFIX_SRC_VER = "__src_ver:"
        const val PREFIX_ACK_VER = "__ack_ver:"
        const val FLAG_LOCAL_MODIFIED = "__local_modified"

        fun buildImportAliases(
            existingAliases: List<String> = emptyList(),
            sourceFoodId: String,
            sourceOwnerId: String,
            sourceVersion: Int,
            localModified: Boolean,
            acknowledgedVersion: Int = 0
        ): List<String> {
            val cleaned = existingAliases.filterNot {
                it.startsWith(PREFIX_SRC_ID) ||
                    it.startsWith(PREFIX_SRC_OWNER) ||
                    it.startsWith(PREFIX_SRC_VER) ||
                    it.startsWith(PREFIX_ACK_VER) ||
                    it == FLAG_LOCAL_MODIFIED
            }
            return buildList {
                addAll(cleaned)
                add("$PREFIX_SRC_ID$sourceFoodId")
                add("$PREFIX_SRC_OWNER$sourceOwnerId")
                add("$PREFIX_SRC_VER$sourceVersion")
                if (acknowledgedVersion > 0) add("$PREFIX_ACK_VER$acknowledgedVersion")
                if (localModified) add(FLAG_LOCAL_MODIFIED)
            }
        }
    }
}

class FoodRepository(
    private val db: NutriDailyDatabase
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun getAvailableFoods(userId: String, householdId: String? = null): List<FoodItem> = withContext(Dispatchers.IO) {
        val entities = db.foodDao().getAvailableFoods(userId, householdId)
        entities.map { entityToModel(it) }
    }

    suspend fun saveFood(
        userId: String,
        householdId: String?,
        name: String,
        brand: String?,
        per100: Per100,
        visibility: String = "private",
        units: List<String> = emptyList(),
        recipe: FoodRecipe? = null,
        aliases: List<String> = emptyList()
    ): FoodItem = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val nowIso = TimeUtil.nowUtcIso()

        val entity = FoodEntity(
            id = id,
            ownerUserId = userId,
            householdId = if (visibility == "household") householdId else null,
            visibility = visibility,
            name = name,
            brand = brand,
            version = 1,
            per100Json = json.encodeToString(per100),
            unitsJson = json.encodeToString(units),
            aliasesJson = json.encodeToString(aliases),
            updatedAt = nowIso,
            deletedAt = null,
            synced = false,
            recipeJson = recipe?.takeIf { it.isNotEmpty() }?.let { json.encodeToString(it) }
        )

        db.foodDao().upsertFood(entity)
        entityToModel(entity)
    }

    suspend fun updateFood(
        foodId: String,
        actingUserId: String,
        name: String,
        brand: String?,
        per100: Per100,
        visibility: String,
        householdId: String?,
        units: List<String> = emptyList(),
        recipe: FoodRecipe? = null
    ): Result<FoodItem> = withContext(Dispatchers.IO) {
        val existing = db.foodDao().getFoodById(foodId)
            ?: return@withContext Result.failure(IllegalArgumentException("Food not found"))
        if (existing.ownerUserId != actingUserId) {
            return@withContext Result.failure(SecurityException("Only the owner can edit this food"))
        }

        val currentModel = entityToModel(existing)
        val prov = currentModel.importProvenance()
        val nextAliases = if (prov != null && !prov.localModified) {
            FoodItem.buildImportAliases(
                existingAliases = currentModel.aliases,
                sourceFoodId = prov.sourceFoodId,
                sourceOwnerId = prov.sourceOwnerId,
                sourceVersion = prov.importedVersion,
                localModified = true,
                acknowledgedVersion = prov.acknowledgedVersion
            )
        } else {
            currentModel.aliases
        }

        val updated = existing.copy(
            name = name,
            brand = brand,
            per100Json = json.encodeToString(per100),
            unitsJson = json.encodeToString(units),
            aliasesJson = json.encodeToString(nextAliases),
            visibility = visibility,
            householdId = if (visibility == "household") householdId else null,
            version = existing.version + 1,
            updatedAt = TimeUtil.nowUtcIso(),
            synced = false,
            recipeJson = recipe?.takeIf { it.isNotEmpty() }?.let { json.encodeToString(it) }
        )
        db.foodDao().upsertFood(updated)
        Result.success(entityToModel(updated))
    }

    suspend fun setFoodVisibility(
        foodId: String,
        actingUserId: String,
        visibility: String,
        householdId: String?
    ): Result<FoodItem> = withContext(Dispatchers.IO) {
        val existing = db.foodDao().getFoodById(foodId)
            ?: return@withContext Result.failure(IllegalArgumentException("Food not found"))
        if (existing.ownerUserId != actingUserId) {
            return@withContext Result.failure(SecurityException("Only the owner can share or unshare this food"))
        }
        val updated = existing.copy(
            visibility = visibility,
            householdId = if (visibility == "household") householdId else null,
            version = existing.version + 1,
            updatedAt = TimeUtil.nowUtcIso(),
            synced = false
        )
        db.foodDao().upsertFood(updated)
        Result.success(entityToModel(updated))
    }

    suspend fun duplicateToMyFoods(food: FoodItem, newOwnerUserId: String): FoodItem = withContext(Dispatchers.IO) {
        val ownedNames = db.foodDao().getAvailableFoods(newOwnerUserId, null)
            .filter { it.ownerUserId == newOwnerUserId }
            .map { it.name.lowercase() }
            .toSet()
        val copyName = if (food.ownerUserId != newOwnerUserId && food.name.lowercase() !in ownedNames) {
            food.name
        } else {
            "${food.name} (Copy)"
        }
        val importAliases = if (food.visibility == "household" && food.ownerUserId != newOwnerUserId) {
            FoodItem.buildImportAliases(
                sourceFoodId = food.id,
                sourceOwnerId = food.ownerUserId,
                sourceVersion = food.version,
                localModified = false
            )
        } else emptyList()

        saveFood(
            userId = newOwnerUserId,
            householdId = null,
            name = copyName,
            brand = food.brand,
            per100 = food.per100,
            visibility = "private",
            units = food.units,
            recipe = food.recipe,
            aliases = importAliases
        )
    }

    suspend fun overwriteImportedFromPool(
        targetFoodId: String,
        sourceFood: FoodItem,
        actingUserId: String
    ): Result<FoodItem> = withContext(Dispatchers.IO) {
        val existing = db.foodDao().getFoodById(targetFoodId)
            ?: return@withContext Result.failure(IllegalArgumentException("Imported food not found"))
        if (existing.ownerUserId != actingUserId) {
            return@withContext Result.failure(SecurityException("Only the owner can update this food"))
        }
        val currentModel = entityToModel(existing)
        val refreshedAliases = FoodItem.buildImportAliases(
            existingAliases = currentModel.aliases,
            sourceFoodId = sourceFood.id,
            sourceOwnerId = sourceFood.ownerUserId,
            sourceVersion = sourceFood.version,
            localModified = false,
            acknowledgedVersion = sourceFood.version
        )
        val updated = existing.copy(
            name = sourceFood.name,
            brand = sourceFood.brand,
            per100Json = json.encodeToString(sourceFood.per100),
            unitsJson = json.encodeToString(sourceFood.units),
            aliasesJson = json.encodeToString(refreshedAliases),
            version = existing.version + 1,
            updatedAt = TimeUtil.nowUtcIso(),
            synced = false,
            recipeJson = sourceFood.recipe?.takeIf { it.isNotEmpty() }?.let { json.encodeToString(it) }
        )
        db.foodDao().upsertFood(updated)
        Result.success(entityToModel(updated))
    }

    suspend fun dismissImportDeviation(
        foodId: String,
        actingUserId: String,
        acknowledgedPoolVersion: Int?
    ): Result<FoodItem> = withContext(Dispatchers.IO) {
        val existing = db.foodDao().getFoodById(foodId)
            ?: return@withContext Result.failure(IllegalArgumentException("Food not found"))
        if (existing.ownerUserId != actingUserId) {
            return@withContext Result.failure(SecurityException("Only the owner can update this food"))
        }
        val currentModel = entityToModel(existing)
        val prov = currentModel.importProvenance()
            ?: return@withContext Result.success(currentModel)
        val nextAckVer = maxOf(prov.acknowledgedVersion, acknowledgedPoolVersion ?: prov.importedVersion)
        val nextAliases = FoodItem.buildImportAliases(
            existingAliases = currentModel.aliases,
            sourceFoodId = prov.sourceFoodId,
            sourceOwnerId = prov.sourceOwnerId,
            sourceVersion = prov.importedVersion,
            localModified = false,
            acknowledgedVersion = nextAckVer
        )
        val updated = existing.copy(
            aliasesJson = json.encodeToString(nextAliases),
            version = existing.version + 1,
            updatedAt = TimeUtil.nowUtcIso(),
            synced = false
        )
        db.foodDao().upsertFood(updated)
        Result.success(entityToModel(updated))
    }

    suspend fun deleteFood(foodId: String, actingUserId: String): Boolean = withContext(Dispatchers.IO) {
        val rows = db.foodDao().softDeleteFood(foodId, actingUserId, TimeUtil.nowUtcIso())
        rows > 0
    }

    /**
     * Local deterministic duplicate detection for My Foods / Family items (excludes read-only USDA catalog).
     */
    fun findPotentialDuplicates(
        candidateName: String,
        existingFoods: List<FoodItem>,
        excludeFoodId: String? = null
    ): List<FoodItem> {
        val normCandidate = normalizeName(candidateName)
        if (normCandidate.length < 2) return emptyList()
        val candidateTokens = tokenizeName(normCandidate)

        return existingFoods.filter { item ->
            if (item.id == excludeFoodId || item.visibility == "reference") return@filter false
            val normExisting = normalizeName(item.name)
            if (normExisting.length < 2) return@filter false
            if (normCandidate == normExisting) return@filter true
            if (normCandidate.length >= 4 && normExisting.length >= 4 &&
                (normCandidate.contains(normExisting) || normExisting.contains(normCandidate))
            ) {
                return@filter true
            }
            val existingTokens = tokenizeName(normExisting)
            if (candidateTokens.isEmpty() || existingTokens.isEmpty()) return@filter false
            val overlap = candidateTokens.intersect(existingTokens).size
            val minSize = minOf(candidateTokens.size, existingTokens.size)
            overlap > 0 && overlap.toDouble() / minSize.toDouble() >= 0.6
        }
    }

    private fun normalizeName(raw: String): String =
        raw.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

    private fun tokenizeName(normalized: String): Set<String> {
        val stopWords = setOf("and", "with", "the", "of", "in", "for", "style", "copy", "homemade", "home")
        return normalized.split(" ")
            .filter { it.length >= 2 && it !in stopWords }
            .toSet()
    }

    fun snapshotFromFood(food: FoodItem, grams: Double): FoodSnapshot {
        val scale = grams / 100.0
        val p100 = food.per100
        return FoodSnapshot(
            name = food.name,
            brand = food.brand,
            kcal = p100.kcal * scale,
            proteinG = p100.proteinG?.times(scale),
            carbsG = p100.carbsG?.times(scale),
            fatG = p100.fatG?.times(scale),
            fiberG = p100.fiberG?.times(scale),
            sodiumMg = p100.sodiumMg?.times(scale),
            potassiumMg = p100.potassiumMg?.times(scale),
            servingUnit = "g",
            grams = grams
        )
    }

    private fun entityToModel(entity: FoodEntity): FoodItem {
        val per100 = try {
            json.decodeFromString<Per100>(entity.per100Json)
        } catch (_: Exception) {
            Per100(kcal = 0.0)
        }
        val units = try {
            json.decodeFromString<List<String>>(entity.unitsJson)
        } catch (_: Exception) {
            emptyList()
        }
        val aliases = try {
            json.decodeFromString<List<String>>(entity.aliasesJson)
        } catch (_: Exception) {
            emptyList()
        }
        val recipe = entity.recipeJson?.let { raw ->
            try {
                json.decodeFromString<FoodRecipe>(raw)
            } catch (_: Exception) {
                null
            }
        }
        return FoodItem(
            id = entity.id,
            ownerUserId = entity.ownerUserId,
            householdId = entity.householdId,
            visibility = entity.visibility,
            name = entity.name,
            brand = entity.brand,
            per100 = per100,
            version = entity.version,
            units = units,
            aliases = aliases,
            updatedAt = entity.updatedAt,
            recipe = recipe
        )
    }
}
