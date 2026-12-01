package com.example.network

import com.example.BuildConfig
import com.example.R
import com.example.chess.EngineAnalysis
import com.example.chess.EngineProvider
import com.example.chess.UciMove
import com.example.chess.UiText
import com.example.data.UserSettings
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class EngineApiException(val uiText: UiText) : Exception()

class ChessEngineRepository {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(4, 30, TimeUnit.SECONDS))
        .retryOnConnectionFailure(true)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.SECONDS)
        .addInterceptor(
            HttpLoggingInterceptor().apply {
                level = if (BuildConfig.DEBUG) {
                    HttpLoggingInterceptor.Level.BASIC
                } else {
                    HttpLoggingInterceptor.Level.NONE
                }
            }
        )
        .build()

    private val stockfishApi: StockfishOnlineApi = Retrofit.Builder()
        .baseUrl("https://stockfish.online/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(StockfishOnlineApi::class.java)

    private val lichessApi: LichessCloudApi = Retrofit.Builder()
        .baseUrl("https://lichess.org/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(LichessCloudApi::class.java)

    private val cacheLock = Any()
    private val analysisCache = object : LinkedHashMap<String, EngineAnalysis>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, EngineAnalysis>?): Boolean {
            return size > 64
        }
    }

    suspend fun analyzePosition(
        fen: String,
        provider: EngineProvider,
        depth: Int,
        targetElo: Int = UserSettings.DEFAULT_TARGET_ELO
    ): Result<EngineAnalysis> = withContext(Dispatchers.IO) {
        val clampedElo = targetElo.coerceIn(UserSettings.MIN_ELO, UserSettings.MAX_ELO)
        val effectiveDepth = calibrateDepthForElo(clampedElo, depth)
        val cacheKey = "$fen|${provider.name}|$effectiveDepth|$clampedElo"

        synchronized(cacheLock) {
            analysisCache[cacheKey]
        }?.let { cached ->
            return@withContext Result.success(cached)
        }

        val result = when (provider) {
            EngineProvider.STOCKFISH_ONLINE -> queryStockfish(fen, effectiveDepth)
            EngineProvider.LICHESS_CLOUD -> {
                val lichessResult = queryLichess(fen, clampedElo)
                if (lichessResult.isSuccess) {
                    lichessResult
                } else {
                    queryStockfish(fen, effectiveDepth)
                }
            }
        }

        result.onSuccess { analysis ->
            synchronized(cacheLock) {
                analysisCache[cacheKey] = analysis
            }
        }
    }

    private suspend fun queryStockfish(fen: String, depth: Int): Result<EngineAnalysis> = runCatching {
        val response = stockfishApi.getBestMove(fen = fen, depth = depth)
        if (!response.success) {
            val detail = response.data
            if (!detail.isNullOrBlank()) {
                throw EngineApiException(UiText.Dynamic(detail))
            }
            throw EngineApiException(UiText.Resource(R.string.err_stockfish_failed))
        }
        val moveToken = extractBestMoveToken(response.bestmove)
            ?: throw EngineApiException(UiText.Resource(R.string.err_engine_no_move))
        val parsedMove = UciMove.parse(moveToken)
            ?: throw EngineApiException(UiText.Resource(R.string.err_invalid_move_format, moveToken))

        val evalText = when {
            response.mate != null -> {
                val prefix = if (response.mate > 0) "+" else "-"
                "${prefix}M${abs(response.mate)}"
            }
            response.evaluation != null -> {
                val sign = if (response.evaluation >= 0) "+" else ""
                String.format(Locale.US, "%s%.2f", sign, response.evaluation)
            }
            else -> "0.00"
        }

        EngineAnalysis(
            bestMove = parsedMove,
            evaluationText = evalText,
            mateIn = response.mate,
            continuation = response.continuation?.trim().orEmpty(),
            provider = EngineProvider.STOCKFISH_ONLINE,
            depth = depth,
            fen = fen
        )
    }

    private suspend fun queryLichess(fen: String, targetElo: Int): Result<EngineAnalysis> = runCatching {
        val requestedPvs = if (targetElo >= 2400) 1 else 3
        val response = lichessApi.getCloudEval(fen = fen, multiPv = requestedPvs)
        if (response.pvs.isEmpty()) {
            throw EngineApiException(UiText.Resource(R.string.err_lichess_unavailable))
        }
        val selectedPv = selectPvForElo(response.pvs, targetElo, fen)
        val firstMoveStr = selectedPv.moves.trim().split(" ").firstOrNull()
            ?: throw EngineApiException(UiText.Resource(R.string.err_lichess_no_move))
        val parsedMove = UciMove.parse(firstMoveStr)
            ?: throw EngineApiException(UiText.Resource(R.string.err_invalid_move_format, firstMoveStr))

        val evalText = when {
            selectedPv.mate != null -> {
                val prefix = if (selectedPv.mate > 0) "+" else "-"
                "${prefix}M${abs(selectedPv.mate)}"
            }
            selectedPv.cp != null -> {
                val pawns = selectedPv.cp / 100.0
                val sign = if (pawns >= 0) "+" else ""
                String.format(Locale.US, "%s%.2f", sign, pawns)
            }
            else -> "0.00"
        }

        EngineAnalysis(
            bestMove = parsedMove,
            evaluationText = evalText,
            mateIn = selectedPv.mate,
            continuation = selectedPv.moves,
            provider = EngineProvider.LICHESS_CLOUD,
            depth = response.depth,
            fen = fen
        )
    }

    private fun extractBestMoveToken(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val tokens = raw.trim().split(Regex("\\s+"))
        val idx = tokens.indexOf("bestmove")
        return if (idx != -1 && idx + 1 < tokens.size) {
            tokens[idx + 1]
        } else {
            tokens.firstOrNull()
        }
    }

    companion object {
        fun calibrateDepthForElo(targetElo: Int, requestedDepth: Int): Int {
            val clampedDepth = requestedDepth.coerceIn(1, 15)
            return when {
                targetElo >= 2500 -> clampedDepth
                targetElo >= 2100 -> minOf(clampedDepth, 10).coerceIn(6, 10)
                targetElo >= 1700 -> minOf(clampedDepth, 7).coerceIn(4, 7)
                targetElo >= 1350 -> minOf(clampedDepth, 5).coerceIn(3, 5)
                targetElo >= 1000 -> minOf(clampedDepth, 3).coerceIn(2, 3)
                targetElo >= 750 -> 2
                else -> 1 // 500..749 Elo beginner simulation
            }
        }

        internal fun selectPvForElo(pvs: List<LichessPv>, targetElo: Int, fen: String): LichessPv {
            val topPv = pvs.first()
            if (pvs.size == 1 || targetElo >= 2400) return topPv

            // Always play forced immediate mates so tactical finishes stay accurate
            val topMate = topPv.mate
            if (topMate != null && abs(topMate) <= 2) return topPv

            val topCp = topPv.cp ?: return topPv
            val maxCpDrop = when {
                targetElo >= 2000 -> 25
                targetElo >= 1700 -> 45
                targetElo >= 1350 -> 75
                targetElo >= 900 -> 130
                else -> 220 // 500..899 Elo beginner tolerance
            }

            val candidates = pvs.filter { pv ->
                pv.mate == null && pv.cp != null && abs(topCp - pv.cp) <= maxCpDrop
            }
            if (candidates.size <= 1) return topPv

            val bucket = abs(fen.hashCode()) % 100
            val playBestPercent = when {
                targetElo >= 2000 -> 82
                targetElo >= 1700 -> 70
                targetElo >= 1350 -> 58
                targetElo >= 900 -> 40
                else -> 28
            }
            return if (bucket < playBestPercent) {
                topPv
            } else {
                candidates[1 + (bucket % (candidates.size - 1))]
            }
        }
    }
}
