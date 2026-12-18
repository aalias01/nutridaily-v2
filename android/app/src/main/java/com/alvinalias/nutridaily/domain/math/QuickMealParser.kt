package com.alvinalias.nutridaily.domain.math

import com.alvinalias.nutridaily.data.repository.FoodItem
import kotlin.math.min
import kotlin.math.roundToInt

data class ParsedFoodSegment(
    val id: String,
    val rawText: String,
    val spokenLabel: String,
    val qty: Double?,
    val unit: String? // "g" | "oz" | "lb" | "kg" | "piece" | "serving" | null
)

data class ParsedUtteranceResult(
    val ok: Boolean,
    val segments: List<ParsedFoodSegment>,
    val warnings: List<String> = emptyList()
)

data class FoodMatchCandidate(
    val food: FoodItem,
    val isPersonal: Boolean,
    val score: Double
)

data class ResolvedQuickQuantity(
    val displayQty: Double,
    val unitMode: String, // "piece" | "g"
    val grams: Double,
    val usedDefaultFallback: Boolean
)

/**
 * Deterministic offline parser and closest-food matcher for quick meal logging
 * (typed or speech-to-text lists such as "200g chicken, 2 pieces of eggs, banana").
 */
object QuickMealParser {

    private val ONES = mapOf(
        "zero" to 0.0, "oh" to 0.0, "a" to 1.0, "an" to 1.0, "one" to 1.0, "half" to 0.5,
        "two" to 2.0, "three" to 3.0, "four" to 4.0, "five" to 5.0,
        "six" to 6.0, "seven" to 7.0, "eight" to 8.0, "nine" to 9.0, "ten" to 10.0,
        "eleven" to 11.0, "twelve" to 12.0, "thirteen" to 13.0, "fourteen" to 14.0,
        "fifteen" to 15.0, "sixteen" to 16.0, "seventeen" to 17.0, "eighteen" to 18.0,
        "nineteen" to 19.0
    )

    private val TENS = mapOf(
        "twenty" to 20.0, "thirty" to 30.0, "forty" to 40.0, "fifty" to 50.0,
        "sixty" to 60.0, "seventy" to 70.0, "eighty" to 80.0, "ninety" to 90.0
    )

    private val MASS_UNITS = mapOf(
        "g" to 1.0, "gram" to 1.0, "grams" to 1.0, "gm" to 1.0, "gms" to 1.0,
        "kg" to 1000.0, "kilogram" to 1000.0, "kilograms" to 1000.0,
        "oz" to 28.3495, "ounce" to 28.3495, "ounces" to 28.3495,
        "lb" to 453.592, "lbs" to 453.592, "pound" to 453.592, "pounds" to 453.592
    )

    private val COUNT_NOUNS = listOf(
        "chapati", "roti", "paratha", "naan", "tortilla", "dosa", "idli",
        "egg", "banana", "apple", "orange", "bagel", "wrap", "slice", "bar", "cookie", "samosa"
    )

    private val UNIT_SYNONYMS = mapOf(
        "pc" to "piece", "pcs" to "piece", "piece" to "piece", "pieces" to "piece",
        "unit" to "piece", "units" to "piece", "whole" to "piece", "count" to "piece",
        "chapati" to "piece", "chapatis" to "piece", "roti" to "piece", "rotis" to "piece",
        "slice" to "piece", "slices" to "piece", "serving" to "piece", "servings" to "piece",
        "egg" to "piece", "eggs" to "piece", "banana" to "piece", "bananas" to "piece",
        "apple" to "piece", "apples" to "piece", "orange" to "piece", "oranges" to "piece",
        "bar" to "piece", "bars" to "piece", "bagel" to "piece", "bagels" to "piece",
        "cookie" to "piece", "cookies" to "piece", "tortilla" to "piece", "tortillas" to "piece",
        "wrap" to "piece", "wraps" to "piece", "idli" to "piece", "idlis" to "piece",
        "dosa" to "piece", "dosas" to "piece", "paratha" to "piece", "parathas" to "piece",
        "naan" to "piece", "naans" to "piece", "samosa" to "piece", "samosas" to "piece"
    )

    private const val MASS_ALT = "g|grams?|gm|gms|kg|kilograms?|oz|ounces?|lbs?|pounds?"
    private const val COUNT_ALT = "pieces?|pcs?|units?|servings?|eggs?|bananas?|apples?|oranges?|slices?|bars?|chapatis?|rotis?|bagels?|cookies?|tortillas?|wraps?|idlis?|dosas?|parathas?|naans?|samosas?"
    private const val SPOKEN_NUM = "(?:half|a|an|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen|twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety|hundred)(?:[\\s-]+(?:half|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen|twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety|hundred|and))*"

    private val CONNECTOR_REGEX = Regex("\\s+(?:and|plus|with|then|also)\\s+", RegexOption.IGNORE_CASE)
    private val MATCH_STOPWORDS = setOf("of", "the", "a", "an", "some", "my", "with", "and", "cooked", "raw", "fresh", "plain")

    fun preprocess(raw: String, keepNewlines: Boolean = false): String {
        var s = raw
            .replace('\u2018', '\'')
            .replace('\u2019', '\'')
            .replace('\u201C', '"')
            .replace('\u201D', '"')
            .replace('\u2013', '-')
            .replace('\u2014', '-')
            .replace('\u00A0', ' ')
            .replace(Regex("\\.+$"), "")
        s = s.replace(Regex("(\\d)\\s*[Gg](?=\\s|$)"), "$1 g")
        s = s.replace(Regex("(\\d)\\s*[Gg][Mm][Ss]?(?=\\s|$)"), "$1 g")
        return if (keepNewlines) {
            s.replace(Regex("[^\\S\\n]+"), " ").replace(Regex("\\n+"), "\n").trim()
        } else {
            s.replace(Regex("\\s+"), " ").trim()
        }
    }

    fun parseNumberWords(text: String): Double? {
        val raw = text.lowercase().trim()
        if (raw.isEmpty()) return null
        raw.toDoubleOrNull()?.let { return it }
        val tokens = raw.replace("-", " ").split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return null
        var total = 0.0
        var current = 0.0
        var saw = false
        for (t in tokens) {
            if (t == "and") continue
            val numeric = t.toDoubleOrNull()
            if (numeric != null) {
                current += numeric
                saw = true
                continue
            }
            val oneVal = ONES[t]
            if (oneVal != null) {
                current += oneVal
                saw = true
                continue
            }
            val tenVal = TENS[t]
            if (tenVal != null) {
                current += tenVal
                saw = true
                continue
            }
            if (t == "hundred") {
                current = (if (current == 0.0) 1.0 else current) * 100.0
                saw = true
                continue
            }
            if (t == "thousand") {
                total += (if (current == 0.0) 1.0 else current) * 1000.0
                current = 0.0
                saw = true
                continue
            }
            return null
        }
        val n = total + current
        return if (saw && n.isFinite() && n > 0.0) n else null
    }

    private fun normalizeUnitToken(tok: String?): String? {
        val t = (tok ?: "").lowercase().replace(Regex("[^a-z]"), "")
        if (t.isEmpty()) return null
        if (t in MASS_UNITS) {
            return when (t) {
                "gram", "grams", "gm", "gms" -> "g"
                "ounce", "ounces" -> "oz"
                "lb", "lbs", "pound", "pounds" -> "lb"
                "kilogram", "kilograms" -> "kg"
                else -> t
            }
        }
        return UNIT_SYNONYMS[t]
    }

    private fun isCountNoun(tok: String?): Boolean {
        val t = (tok ?: "").lowercase().replace(Regex("[^a-z]"), "")
        if (t.isEmpty()) return false
        if (t in COUNT_NOUNS) return true
        if (UNIT_SYNONYMS[t] == "piece") return true
        if (t.endsWith("s") && t.dropLast(1) in COUNT_NOUNS) return true
        if (t.endsWith("es") && t.dropLast(2) in COUNT_NOUNS) return true
        return false
    }

    private fun singularCountLabel(tok: String): String {
        val t = tok.lowercase().replace(Regex("[^a-z]"), "")
        return when {
            t.startsWith("chapat") -> "chapati"
            t.startsWith("roti") -> "roti"
            t == "egg" || t == "eggs" -> "egg"
            t == "banana" || t == "bananas" -> "banana"
            t == "apple" || t == "apples" -> "apple"
            t == "orange" || t == "oranges" -> "orange"
            t.endsWith("ies") && t.length > 3 -> "${t.dropLast(3)}y"
            t.endsWith("oes") && t.length > 3 -> t.dropLast(2)
            (t.endsWith("ses") || t.endsWith("xes") || t.endsWith("zes")) && t.length > 3 -> t.dropLast(2)
            t.endsWith("s") && !t.endsWith("ss") && t.length > 1 -> t.dropLast(1)
            else -> t.ifEmpty { tok }
        }
    }

    private fun looksLikeQtyStart(s: String): Boolean {
        val t = s.trim()
        if (t.isEmpty()) return false
        if (Regex("^\\d+(?:\\.\\d+)?\\s*(?:$MASS_ALT)\\b", RegexOption.IGNORE_CASE).containsMatchIn(t)) return true
        if (Regex("^\\d+(?:\\.\\d+)?\\s+(?:$COUNT_ALT)\\b", RegexOption.IGNORE_CASE).containsMatchIn(t)) return true
        if (Regex("^\\d+(?:\\.\\d+)?\\s+[a-z]", RegexOption.IGNORE_CASE).containsMatchIn(t)) return true
        if (Regex("^$SPOKEN_NUM\\s+(?:$MASS_ALT|$COUNT_ALT)\\b", RegexOption.IGNORE_CASE).containsMatchIn(t)) return true
        val words = t.split(Regex("\\s+"))
        if (words.size >= 2 && words[0].lowercase() in setOf("a", "an", "one") && isCountNoun(words[1])) return true
        return false
    }

    private fun softSplitConnectors(part: String): List<String> {
        val bits = part.split(CONNECTOR_REGEX)
        if (bits.size == 1) return listOf(part)
        val out = mutableListOf<String>()
        var buf = bits[0]
        val numberTailRegex = Regex("(?:\\d|\\b(?:one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen|twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety|hundred)\\b)\\s*$", RegexOption.IGNORE_CASE)
        val numberContinuationRegex = Regex("^(?:twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety|one|two|three|four|five|six|seven|eight|nine)\\b", RegexOption.IGNORE_CASE)
        for (i in 1 until bits.size) {
            val next = bits[i]
            if (Regex("\\bhundred\\s*$", RegexOption.IGNORE_CASE).containsMatchIn(buf) && numberContinuationRegex.containsMatchIn(next)) {
                buf = "$buf and $next"
                continue
            }
            if (numberTailRegex.containsMatchIn(buf) && numberContinuationRegex.containsMatchIn(next) && !looksLikeQtyStart(next)) {
                buf = "$buf and $next"
            } else {
                if (buf.isNotBlank()) out.add(buf.trim())
                buf = next
            }
        }
        if (buf.isNotBlank()) out.add(buf.trim())
        return out
    }

    private fun splitOnQtyStarts(chunk: String): List<String> {
        val trimmed = chunk.trim()
        if (trimmed.isEmpty() || !trimmed[0].isDigit()) return listOf(chunk)
        val re = Regex(
            "\\s+(?=(?:\\d+(?:\\.\\d+)?\\s*(?:$MASS_ALT)\\b)|(?:\\d+(?:\\.\\d+)?\\s+(?:$COUNT_ALT)\\b)|(?:\\d+(?:\\.\\d+)?\\s+[a-z]))",
            RegexOption.IGNORE_CASE
        )
        val parts = trimmed.split(re).map { it.trim() }.filter { it.isNotEmpty() }
        return parts.ifEmpty { listOf(chunk) }
    }

    fun splitUtterance(rawText: String): List<String> {
        val cleaned = preprocess(rawText, keepNewlines = true)
        if (cleaned.isEmpty()) return emptyList()
        val hard = cleaned.split(Regex("[\\n,;+]+")).map { it.trim() }.filter { it.isNotEmpty() }
        val out = mutableListOf<String>()
        for (part in hard) {
            for (soft in softSplitConnectors(part)) {
                for (q in splitOnQtyStarts(soft)) {
                    if (q.isNotBlank()) out.add(q.trim())
                }
            }
        }
        return out
    }

    fun parseSegment(raw: String, index: Int = 0): ParsedFoodSegment {
        val text = preprocess(raw)
        val id = "seg_$index"
        if (text.isEmpty()) {
            return ParsedFoodSegment(id, text, "", null, null)
        }

        // Pattern A: "200g chicken" / "200 g of chicken breast"
        Regex("^(\\d+(?:\\.\\d+)?)\\s*($MASS_ALT)\\s+(?:of\\s+)?(.+)$", RegexOption.IGNORE_CASE)
            .find(text)?.let { m ->
                val qty = m.groupValues[1].toDoubleOrNull()
                val unit = normalizeUnitToken(m.groupValues[2]) ?: "g"
                val label = m.groupValues[3].trim()
                if (label.isNotEmpty()) return ParsedFoodSegment(id, text, label, qty, unit)
            }

        // Pattern B: "2 eggs" / "2 pieces of tofu" / "3 chapatis"
        Regex("^(\\d+(?:\\.\\d+)?)\\s+($COUNT_ALT)\\s*(?:of\\s+)?(.*)$", RegexOption.IGNORE_CASE)
            .find(text)?.let { m ->
                val qty = m.groupValues[1].toDoubleOrNull()
                val unitTok = m.groupValues[2]
                val rest = m.groupValues[3].trim()
                val label = if (rest.isNotEmpty()) rest else singularCountLabel(unitTok)
                return ParsedFoodSegment(id, text, label, qty, "piece")
            }

        // Pattern C: spoken number + mass/count + optional food ("two eggs", "thirty grams of rice")
        Regex("^($SPOKEN_NUM)\\s+($MASS_ALT|$COUNT_ALT)\\s*(?:of\\s+)?(.*)$", RegexOption.IGNORE_CASE)
            .find(text)?.let { m ->
                val qty = parseNumberWords(m.groupValues[1])
                if (qty != null) {
                    val unitTok = m.groupValues[2]
                    val rest = m.groupValues[3].trim()
                    val unit = normalizeUnitToken(unitTok) ?: if (isCountNoun(unitTok)) "piece" else "g"
                    val label = if (rest.isNotEmpty()) rest else if (isCountNoun(unitTok)) singularCountLabel(unitTok) else ""
                    if (label.isNotEmpty()) return ParsedFoodSegment(id, text, label, qty, unit)
                }
            }

        // Pattern D: food then qty ("chicken breast 200g")
        Regex("^(.+?)\\s+(\\d+(?:\\.\\d+)?)\\s*($MASS_ALT)\\s*$", RegexOption.IGNORE_CASE)
            .find(text)?.let { m ->
                val label = m.groupValues[1].trim().replace(Regex("^of\\s+", RegexOption.IGNORE_CASE), "")
                val qty = m.groupValues[2].toDoubleOrNull()
                val unit = normalizeUnitToken(m.groupValues[3]) ?: "g"
                if (label.isNotEmpty() && !label[0].isDigit()) {
                    return ParsedFoodSegment(id, text, label, qty, unit)
                }
            }

        // Pattern E: food then count noun qty ("chicken tacos 2", "eggs 2")
        Regex("^(.+?)\\s+(\\d+(?:\\.\\d+)?)\\s*$", RegexOption.IGNORE_CASE)
            .find(text)?.let { m ->
                val label = m.groupValues[1].trim()
                val qty = m.groupValues[2].toDoubleOrNull()
                val lastWord = label.split(Regex("\\s+")).lastOrNull()
                if (label.isNotEmpty() && !label[0].isDigit() && (isCountNoun(lastWord) || isCountNoun(label))) {
                    return ParsedFoodSegment(id, text, label, qty, "piece")
                }
            }

        // Pattern F: "a banana" / "an egg" / "one apple"
        Regex("^(?:a|an|one)\\s+(.+)$", RegexOption.IGNORE_CASE)
            .find(text)?.let { m ->
                val label = m.groupValues[1].trim()
                val lastWord = label.split(Regex("\\s+")).lastOrNull()
                if (isCountNoun(lastWord) || isCountNoun(label)) {
                    return ParsedFoodSegment(id, text, label, 1.0, "piece")
                }
            }

        // Pattern G: leading digits + food ("100 orange" -> 100g, "2 idli" -> 2 piece)
        Regex("^(\\d+(?:\\.\\d+)?)\\s+(.+)$")
            .find(text)?.let { m ->
                val qty = m.groupValues[1].toDoubleOrNull()
                val rest = m.groupValues[2].trim()
                val words = rest.split(Regex("\\s+"))
                val firstUnit = normalizeUnitToken(words.firstOrNull())
                if (firstUnit != null && words.size > 1) {
                    val label = words.drop(1).joinToString(" ").replace(Regex("^of\\s+", RegexOption.IGNORE_CASE), "").trim()
                    if (label.isNotEmpty()) return ParsedFoodSegment(id, text, label, qty, firstUnit)
                }
                if (words.size == 1 && isCountNoun(words[0])) {
                    return ParsedFoodSegment(id, text, singularCountLabel(words[0]), qty, "piece")
                }
                val cleanLabel = rest.replace(Regex("^of\\s+", RegexOption.IGNORE_CASE), "").trim()
                return ParsedFoodSegment(id, text, cleanLabel, qty, "g")
            }

        return ParsedFoodSegment(id, text, text, null, null)
    }

    fun parseUtterance(raw: String): ParsedUtteranceResult {
        val parts = splitUtterance(raw)
        if (parts.isEmpty()) {
            return ParsedUtteranceResult(ok = false, segments = emptyList(), warnings = listOf("Enter or dictate foods to match"))
        }
        val segments = parts.mapIndexed { idx, part -> parseSegment(part, idx) }
            .filter { it.spokenLabel.isNotBlank() }
        if (segments.isEmpty()) {
            return ParsedUtteranceResult(ok = false, segments = emptyList(), warnings = listOf("Could not split that into foods"))
        }
        val warnings = segments.filter { it.qty == null }.map {
            "No amount for \"${it.spokenLabel}\" (defaulted to 1 pc / 100g)"
        }
        return ParsedUtteranceResult(ok = true, segments = segments, warnings = warnings)
    }

    private fun normalizeForMatch(s: String): String =
        s.lowercase().replace(Regex("[^a-z0-9\\s%]"), " ").replace(Regex("\\s+"), " ").trim()

    private fun tokensForMatch(s: String): List<String> =
        normalizeForMatch(s).split(" ").filter { it.isNotEmpty() && it !in MATCH_STOPWORDS }

    fun scoreMatch(query: String, candidate: String): Double {
        val q = normalizeForMatch(query)
        val c = normalizeForMatch(candidate)
        if (q.isEmpty() || c.isEmpty()) return 0.0
        if (q == c) return 1.0
        if (q.length >= 2 && c.startsWith(q)) return 0.92
        val qt = tokensForMatch(q).toSet()
        val ct = tokensForMatch(c).toSet()
        if (qt.isEmpty() || ct.isEmpty()) return 0.0

        var hit = 0
        var prefixHits = 0
        for (t in qt) {
            if (t in ct) {
                hit += 1
                continue
            }
            var matched = false
            for (u in ct) {
                if (u == "${t}s" || t == "${u}s") {
                    hit += 1
                    matched = true
                    break
                }
                if (t.length >= 2 && u.startsWith(t)) {
                    prefixHits += 1
                    matched = true
                    break
                }
            }
            if (!matched && t.length >= 2 && c.contains(t)) {
                prefixHits += 1
            }
        }
        val dice = (2.0 * hit) / (qt.size + ct.size).toDouble()
        var score = if (hit == qt.size) maxOf(dice, 0.75) else dice
        if (prefixHits > 0 && hit == 0) {
            score = maxOf(score, 0.55 + 0.1 * min(prefixHits, 3))
        } else if (prefixHits > 0) {
            score = maxOf(score, 0.70)
        }
        if (q.length >= 2 && c.contains(q)) {
            score = maxOf(score, 0.72)
        }
        return score
    }

    /**
     * Ranks closest matches across loggable foods (personal My Foods + USDA catalog).
     * Excludes unimported Family Pool items owned by other household members and strips
     * internal `__`-prefixed provenance aliases before scoring.
     */
    fun rankCandidates(
        query: String,
        allFoods: List<FoodItem>,
        currentUserId: String,
        limit: Int = 6
    ): List<FoodMatchCandidate> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val scored = mutableListOf<FoodMatchCandidate>()
        for (food in allFoods) {
            val isPersonal = food.ownerUserId == currentUserId && food.visibility != "reference"
            val isCatalog = food.visibility == "reference"
            if (!isPersonal && !isCatalog) continue

            val humanAliases = food.aliases.filterNot { it.startsWith("__") }
            val searchable = listOf(food.name) + humanAliases
            val multiplier = if (isPersonal) 1.05 else 1.0
            val minThreshold = if (isPersonal) 0.35 else 0.40
            val bestScore = searchable.maxOfOrNull { scoreMatch(q, it) * multiplier } ?: 0.0
            if (bestScore >= minThreshold) {
                scored.add(FoodMatchCandidate(food = food, isPersonal = isPersonal, score = bestScore))
            }
        }
        return scored
            .sortedWith(
                compareByDescending<FoodMatchCandidate> { it.score }
                    .thenByDescending { it.isPersonal }
                    .thenBy { it.food.name.lowercase() }
            )
            .take(limit)
    }

    fun isAmbiguous(candidates: List<FoodMatchCandidate>): Boolean {
        if (candidates.size < 2) return false
        val best = candidates[0].score
        val second = candidates[1].score
        return best >= 0.55 && second >= 0.55 && (best - second) < 0.08
    }

    /**
     * Resolves display quantity, unit mode, and final grams for a picked food.
     * When quantity was omitted (`qty == null`), defaults to 1 pc if the food has `pieceGrams`,
     * otherwise 100g.
     */
    fun resolveQuantity(food: FoodItem, qty: Double?, unit: String?): ResolvedQuickQuantity {
        val pg = food.pieceGrams()
        if (qty == null || qty <= 0.0) {
            return if (pg != null) {
                ResolvedQuickQuantity(displayQty = 1.0, unitMode = "piece", grams = pg, usedDefaultFallback = true)
            } else {
                ResolvedQuickQuantity(displayQty = 100.0, unitMode = "g", grams = 100.0, usedDefaultFallback = true)
            }
        }
        val normalizedUnit = (unit ?: "g").lowercase()
        return when (normalizedUnit) {
            "piece" -> if (pg != null) {
                ResolvedQuickQuantity(displayQty = qty, unitMode = "piece", grams = qty * pg, usedDefaultFallback = false)
            } else {
                // Food lacks piece weight: default cleanly to 100g * count? Safer: 100g flagged fallback so user sets g
                ResolvedQuickQuantity(displayQty = 100.0, unitMode = "g", grams = 100.0, usedDefaultFallback = true)
            }
            "oz" -> {
                val g = (qty * 28.3495 * 10.0).roundToInt() / 10.0
                ResolvedQuickQuantity(displayQty = g, unitMode = "g", grams = g, usedDefaultFallback = false)
            }
            "lb" -> {
                val g = (qty * 453.592 * 10.0).roundToInt() / 10.0
                ResolvedQuickQuantity(displayQty = g, unitMode = "g", grams = g, usedDefaultFallback = false)
            }
            "kg" -> {
                val g = (qty * 1000.0 * 10.0).roundToInt() / 10.0
                ResolvedQuickQuantity(displayQty = g, unitMode = "g", grams = g, usedDefaultFallback = false)
            }
            else -> ResolvedQuickQuantity(displayQty = qty, unitMode = "g", grams = qty, usedDefaultFallback = false)
        }
    }
}
