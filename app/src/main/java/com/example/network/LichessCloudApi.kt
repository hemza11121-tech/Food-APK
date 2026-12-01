package com.example.network

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.HEAD
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class LichessPv(
    @Json(name = "moves") val moves: String = "",
    @Json(name = "cp") val cp: Int? = null,
    @Json(name = "mate") val mate: Int? = null
)

@JsonClass(generateAdapter = true)
data class LichessEvalResponse(
    @Json(name = "fen") val fen: String = "",
    @Json(name = "knodes") val knodes: Int = 0,
    @Json(name = "depth") val depth: Int = 0,
    @Json(name = "pvs") val pvs: List<LichessPv> = emptyList()
)

interface LichessCloudApi {
    @GET("api/cloud-eval")
    suspend fun getCloudEval(
        @Query("fen") fen: String,
        @Query("multiPv") multiPv: Int = 1
    ): Response<LichessEvalResponse>

    @HEAD("api/cloud-eval")
    suspend fun ping(): Response<Void>
}
