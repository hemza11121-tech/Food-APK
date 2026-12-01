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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

class EngineApiException(val uiText: UiText) : Exception()

/**
 * Shared high-speed Stockfish Online + Lichess Cloud repository.
 * Uses a process-wide HTTP/2 pooled client, TCP/TLS warmup, in-flight request deduplication,
 * hedged secondary engine racing for low tail latency, and an LRU FEN response cache.
 */
class ChessEngineRepository {

    fun warmUpConnections() {
        SharedEngineTransport.warmUp()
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

        SharedEngineTransport.getCached(cacheKey)?.let { cached ->
            return@withContext Result.success(cached.copy(latencyMs = 0L))
        }

        // Deduplicate concurrent identical queries so auto-scan and manual analyze share one call
        val existingDeferred = SharedEngineTransport.inFlight[cacheKey]
        if (existingDeferred != null && existingDeferred.isActive) {
            return@withContext existingDeferred.await()
        }

        val deferred = CompletableDeferred<Result<EngineAnalysis>>()
        val prior = SharedEngineTransport.inFlight.putIfAbsent(cacheKey, deferred)
        if (prior != null && prior.isActive) {
            return@withContext prior.await()
        }

        val startNs = System.nanoTime()
        try {
            val rawResult = when (provider) {
                EngineProvider.STOCKFISH_ONLINE -> queryStockfishFastWithHedgedFallback(
                    fen = fen,
                    depth = effectiveDepth,
                    targetElo = clampedElo
                )
                EngineProvider.LICHESS_CLOUD -> {
                    val lichessResult = queryLichess(fen, clampedElo)
                    if (lichessResult.isSuccess) {
                        lichessResult
                    } else {
                        queryStockfishWithRetry(fen, effectiveDepth)
                    }
                }
            }

            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            val finalResult = rawResult.map { it.copy(latencyMs = elapsedMs) }
            finalResult.onSuccess { analysis ->
                SharedEngineTransport.putCached(cacheKey, analysis)
            }
            deferred.complete(finalResult)
            finalResult
        } catch (t: Throwable) {
            val failure = Result.failure<EngineAnalysis>(t)
            deferred.complete(failure)
            failure
        } finally {
            SharedEngineTransport.inFlight.remove(cacheKey, deferred)
        }
    }

    /**
     * Queries Stockfish Online immediately; if Stockfish takes >650ms or fails, races Lichess Cloud
     * concurrently so the fastest valid engine response is returned with minimal tail latency.
     */
    private suspend fun queryStockfishFastWithHedgedFallback(
        fen: String,
        depth: Int,
        targetElo: Int
    ): Result<EngineAnalysis> = coroutineScope {
        val stockfishJob: Deferred<Result<EngineAnalysis>> = async {
            queryStockfishWithRetry(fen, depth)
        }
        val hedgeJob: Deferred<Result<EngineAnalysis>> = async {
            delay(HEDGED_FALLBACK_DELAY_MS)
            queryLichess(fen, targetElo)
        }

        val firstOutcome = select<Pair<Boolean, Result<EngineAnalysis>>> {
            stockfishJob.onAwait { res -> true to res }
            hedgeJob.onAwait { res -> false to res }
        }

        val (fromStockfish, firstResult) = firstOutcome
        if (firstResult.isSuccess) {
            if (fromStockfish) hedgeJob.cancel() else stockfishJob.cancel()
            return@coroutineScope firstResult
        }

        // First responder failed — await the sibling job
        val secondResult = if (fromStockfish) hedgeJob.await() else stockfishJob.await()
        if (secondResult.isSuccess) secondResult else firstResult
    }

    private suspend fun queryStockfishWithRetry(fen: String, depth: Int): Result<EngineAnalysis> {
        val first = queryStockfishOnce(fen, depth)
        if (first.isSuccess) return first

        val err = first.exceptionOrNull()
        val retryable = err is IOException || (err?.message?.contains("HTTP 5") == true)
        if (!retryable) return first

        delay(RETRY_BACKOFF_MS)
        return queryStockfishOnce(fen, depth)
    }

    private suspend fun queryStockfishOnce(fen: String, depth: Int): Result<EngineAnalysis> = runCatching {
        val httpResponse = SharedEngineTransport.stockfishApi.getBestMove(fen = fen, depth = depth)
        if (!httpResponse.isSuccessful) {
            throw IOException("Stockfish HTTP ${httpResponse.code()}")
        }
        val response = httpResponse.body()
            ?: throw EngineApiException(UiText.Resource(R.string.err_stockfish_failed))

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
        val httpResponse = SharedEngineTransport.lichessApi.getCloudEval(fen = fen, multiPv = requestedPvs)
        if (!httpResponse.isSuccessful) {
            throw EngineApiException(UiText.Resource(R.string.err_lichess_unavailable))
        }
        val response = httpResponse.body()
            ?: throw EngineApiException(UiText.Resource(R.string.err_lichess_unavailable))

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

    private object SharedEngineTransport {
        private val moshi: Moshi = Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()

        private val dispatcher = Dispatcher().apply {
            maxRequests = 24
            maxRequestsPerHost = 12
        }

        private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .connectionPool(ConnectionPool(8, 90, TimeUnit.SECONDS))
            .retryOnConnectionFailure(true)
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .writeTimeout(4, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("Accept", "application/json")
                    .header("User-Agent", "AIChessView/1.0 (Android)")
                    .build()
                chain.proceed(req)
            }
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

        val stockfishApi: StockfishOnlineApi = Retrofit.Builder()
            .baseUrl("https://stockfish.online/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(StockfishOnlineApi::class.java)

        val lichessApi: LichessCloudApi = Retrofit.Builder()
            .baseUrl("https://lichess.org/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(LichessCloudApi::class.java)

        val inFlight = ConcurrentHashMap<String, CompletableDeferred<Result<EngineAnalysis>>>()

        private val cacheLock = Any()
        private val analysisCache = object : LinkedHashMap<String, EngineAnalysis>(256, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, EngineAnalysis>?): Boolean {
                return size > 256
            }
        }

        private val warmupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val warmedUp = AtomicBoolean(false)

        fun getCached(key: String): EngineAnalysis? = synchronized(cacheLock) { analysisCache[key] }

        fun putCached(key: String, analysis: EngineAnalysis) {
            synchronized(cacheLock) {
                analysisCache[key] = analysis
            }
        }

        fun warmUp() {
            if (!warmedUp.compareAndSet(false, true)) return
            warmupScope.launch {
                launch { runCatching { stockfishApi.ping() } }
                launch { runCatching { lichessApi.ping() } }
            }
        }
    }

    companion object {
        private const val HEDGED_FALLBACK_DELAY_MS = 650L
        private const val RETRY_BACKOFF_MS = 140L

        fun calibrateDepthForElo(targetElo: Int, requestedDepth: Int): Int {
            val clampedDepth = requestedDepth.coerceIn(1, 15)
            return when {
                targetElo >= 2500 -> clampedDepth
                targetElo >= 2100 -> minOf(clampedDepth, 10).coerceIn(6, 10)
                targetElo >= 1700 -> minOf(clampedDepth, 7).coerceIn(4, 7)
                targetElo >= 1350 -> minOf(clampedDepth, 5).coerceIn(3, 5)
                targetElo >= 1000 -> minOf(clampedDepth, 3).coerceIn(2, 3)
                targetElo >= 750 -> 2
                else -> 1
            }
        }

        internal fun selectPvForElo(pvs: List<LichessPv>, targetElo: Int, fen: String): LichessPv {
            val topPv = pvs.first()
            if (pvs.size == 1 || targetElo >= 2400) return topPv

            val topMate = topPv.mate
            if (topMate != null && abs(topMate) <= 2) return topPv

            val topCp = topPv.cp ?: return topPv
            val maxCpDrop = when {
                targetElo >= 2000 -> 25
                targetElo >= 1700 -> 45
                targetElo >= 1350 -> 75
                targetElo >= 900 -> 130
                else -> 220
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
