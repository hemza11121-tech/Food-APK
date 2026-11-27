package com.example.network

import com.example.R
import com.example.chess.EngineAnalysis
import com.example.chess.EngineProvider
import com.example.chess.UciMove
import com.example.chess.UiText
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.Locale
import java.util.concurrent.TimeUnit

class EngineApiException(val uiText: UiText) : Exception()

class ChessEngineRepository {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .addInterceptor(
            HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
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

    suspend fun analyzePosition(
        fen: String,
        provider: EngineProvider,
        depth: Int
    ): Result<EngineAnalysis> = withContext(Dispatchers.IO) {
        val clampedDepth = depth.coerceIn(5, 15)
        when (provider) {
            EngineProvider.STOCKFISH_ONLINE -> queryStockfish(fen, clampedDepth)
            EngineProvider.LICHESS_CLOUD -> {
                val lichessResult = queryLichess(fen)
                if (lichessResult.isSuccess) {
                    lichessResult
                } else {
                    queryStockfish(fen, clampedDepth)
                }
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
                "${prefix}M${kotlin.math.abs(response.mate)}"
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

    private suspend fun queryLichess(fen: String): Result<EngineAnalysis> = runCatching {
        val response = lichessApi.getCloudEval(fen = fen, multiPv = 1)
        val topPv = response.pvs.firstOrNull()
            ?: throw EngineApiException(UiText.Resource(R.string.err_lichess_unavailable))
        val firstMoveStr = topPv.moves.trim().split(" ").firstOrNull()
            ?: throw EngineApiException(UiText.Resource(R.string.err_lichess_no_move))
        val parsedMove = UciMove.parse(firstMoveStr)
            ?: throw EngineApiException(UiText.Resource(R.string.err_invalid_move_format, firstMoveStr))

        val evalText = when {
            topPv.mate != null -> {
                val prefix = if (topPv.mate > 0) "+" else "-"
                "${prefix}M${kotlin.math.abs(topPv.mate)}"
            }
            topPv.cp != null -> {
                val pawns = topPv.cp / 100.0
                val sign = if (pawns >= 0) "+" else ""
                String.format(Locale.US, "%s%.2f", sign, pawns)
            }
            else -> "0.00"
        }

        EngineAnalysis(
            bestMove = parsedMove,
            evaluationText = evalText,
            mateIn = topPv.mate,
            continuation = topPv.moves,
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
}
