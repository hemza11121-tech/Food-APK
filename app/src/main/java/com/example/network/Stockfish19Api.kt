package com.example.network

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.HEAD
import retrofit2.http.POST
import kotlin.math.abs

@JsonClass(generateAdapter = true)
data class Stockfish19Request(
    @Json(name = "fen") val fen: String,
    @Json(name = "depth") val depth: Int = 12,
    @Json(name = "variants") val variants: Int = 1,
    @Json(name = "maxThinkingTime") val maxThinkingTime: Int = 80
)

data class Stockfish19Variant(
    val move: String,
    val san: String?,
    val evaluation: Double?,
    val mate: Int?,
    val depth: Int,
    val continuation: String,
    val winChance: Double?,
    val text: String?
)

data class Stockfish19ParseResult(
    val variants: List<Stockfish19Variant>,
    val errorMessage: String? = null
)

interface Stockfish19Api {
    @POST("v1")
    suspend fun analyzePosition(
        @Body request: Stockfish19Request
    ): Response<ResponseBody>

    @HEAD("v1")
    suspend fun ping(): Response<Void>
}

object Stockfish19Parser {

    private val anyAdapter = Moshi.Builder().build().adapter(Any::class.java)

    fun parseResponse(rawJson: String): Stockfish19ParseResult {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return Stockfish19ParseResult(emptyList(), "Empty Stockfish 19 response")
        }

        val root = runCatching { anyAdapter.fromJson(trimmed) }.getOrNull()
            ?: return Stockfish19ParseResult(emptyList(), "Malformed Stockfish 19 JSON")

        val objects: List<Map<*, *>> = when (root) {
            is Map<*, *> -> listOf(root)
            is List<*> -> root.filterIsInstance<Map<*, *>>()
            else -> return Stockfish19ParseResult(emptyList(), "Unexpected Stockfish 19 payload")
        }

        if (objects.isEmpty()) {
            return Stockfish19ParseResult(emptyList(), "No variants returned")
        }

        val firstError = objects.firstNotNullOfOrNull { obj ->
            obj["error"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        }
        if (firstError != null) {
            return Stockfish19ParseResult(emptyList(), firstError)
        }

        val parsed = objects.mapNotNull(::parseVariantMap)
        if (parsed.isEmpty()) {
            val fallbackMsg = objects.firstOrNull()?.get("text")?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            return Stockfish19ParseResult(emptyList(), fallbackMsg)
        }
        return Stockfish19ParseResult(parsed)
    }

    private fun parseVariantMap(obj: Map<*, *>): Stockfish19Variant? {
        val rawMove = (obj["move"]?.toString()?.trim().orEmpty())
            .ifBlank { obj["lan"]?.toString()?.trim().orEmpty() }
        if (rawMove.length < 4) return null

        val evalVal = parseDouble(obj["eval"])
            ?: parseDouble(obj["centipawns"])?.div(100.0)

        val rawMateInt = parseInt(obj["mate"])
        val text = obj["text"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedMate = when {
            rawMateInt == null -> null
            rawMateInt > 0 && (
                (evalVal != null && evalVal < 0.0) ||
                    (text?.contains("Black is winning", ignoreCase = true) == true)
                ) -> -abs(rawMateInt)
            else -> rawMateInt
        }

        val contList = (obj["continuationArr"] as? List<*>)
            ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
            .orEmpty()
        val continuation = if (contList.isNotEmpty()) {
            contList.joinToString(" ")
        } else {
            rawMove
        }

        val winChance = parseDouble(obj["winChance"])
        val san = obj["san"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        val depth = (parseInt(obj["depth"]) ?: 12).coerceAtLeast(1)

        return Stockfish19Variant(
            move = rawMove,
            san = san,
            evaluation = evalVal,
            mate = normalizedMate,
            depth = depth,
            continuation = continuation,
            winChance = winChance,
            text = text
        )
    }

    private fun parseDouble(value: Any?): Double? = when (value) {
        is Number -> value.toDouble().takeIf { !it.isNaN() && !it.isInfinite() }
        is String -> value.trim().toDoubleOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() }
        else -> null
    }

    private fun parseInt(value: Any?): Int? = when (value) {
        is Number -> value.toInt()
        is String -> value.trim().toIntOrNull()
        else -> null
    }
}
