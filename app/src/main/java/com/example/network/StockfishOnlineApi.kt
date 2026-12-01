package com.example.network

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.HEAD
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class StockfishResponse(
    @Json(name = "success") val success: Boolean = false,
    @Json(name = "evaluation") val evaluation: Double? = null,
    @Json(name = "mate") val mate: Int? = null,
    @Json(name = "bestmove") val bestmove: String? = null,
    @Json(name = "continuation") val continuation: String? = null,
    @Json(name = "data") val data: String? = null
)

interface StockfishOnlineApi {
    @GET("api/s/v2.php")
    suspend fun getBestMove(
        @Query("fen") fen: String,
        @Query("depth") depth: Int = 10
    ): Response<StockfishResponse>

    @HEAD("api/s/v2.php")
    suspend fun ping(): Response<Void>
}
