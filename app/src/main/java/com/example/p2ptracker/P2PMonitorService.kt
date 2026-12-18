package com.example.p2ptracker

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class PayOption(
    val label: String,
    val apiCodes: List<String>,
    val keywords: List<String>
)

data class P2PConfig(
    val tradeType: String,
    val minVes: String,
    val payIndices: Set<Int>,
    val loopSeconds: Int,
    val target: String,
    val wakeLockEnabled: Boolean,
    val tgEnabled: Boolean,
    val tgToken: String,
    val tgChat: String,
    val tgOnlyChange: Boolean,
    val tgTopCount: Int,
    val tgIncludeDetails: Boolean,
    val soundEnabled: Boolean,
    val soundTone: Int,
    val soundVolume: Int,
    val soundUseAlarmStream: Boolean,
    val vibrateEnabled: Boolean,
    val vibratePattern: Int
)

data class P2PFetchResult(
    val adsJson: String,
    val topPriceStr: String,
    val topMerchant: String,
    val timestamp: String,
    val filterSummary: String,
    val error: String
)

object P2PHelper {

    const val PREFS_NAME = "p2p_prefs"
    private const val BINANCE_P2P_URL = "https://p2p.binance.com/bapi/c2c/v2/friendly/c2c/adv/search"

    val payCatalog = listOf(
        PayOption(
            "Banco de Venezuela",
            listOf("BancoDeVenezuela", "BancoVenezuela", "Banco de Venezuela"),
            listOf("banco de venezuela", "bancodevenezuela", "bancovenezuela", "bdv")
        ),
        PayOption(
            "Pago Móvil",
            listOf("PagoMovil", "PagoMovilBanPlus"),
            listOf("pago movil", "pagomovil", "mobile payment")
        ),
        PayOption("Banesco", listOf("Banesco"), listOf("banesco")),
        PayOption("Mercantil", listOf("Mercantil"), listOf("mercantil")),
        PayOption("Provincial", listOf("Provincial", "BBVAProvincial"), listOf("provincial")),
        PayOption("BNC", listOf("BNC", "BancoNacionalDeCredito"), listOf("bnc", "nacional de credito")),
        PayOption("Bancamiga", listOf("Bancamiga"), listOf("bancamiga")),
        PayOption("Banco del Tesoro", listOf("BancoDelTesoro"), listOf("tesoro")),
        PayOption("Banco Exterior", listOf("BancoExterior"), listOf("exterior")),
        PayOption("Banco Plaza", listOf("BancoPlaza"), listOf("banco plaza", "plaza")),
        PayOption("Venezolano de Crédito", listOf("VenezolanoDeCredito", "BancoVenezolano"), listOf("venezolano de credito", "bvc")),
        PayOption("Banplus", listOf("Banplus"), listOf("banplus")),
        PayOption("Bancaribe", listOf("Bancaribe"), listOf("bancaribe")),
        PayOption("Zelle", listOf("Zelle"), listOf("zelle")),
        PayOption("Zinli", listOf("Zinli"), listOf("zinli")),
        PayOption("PayPal", listOf("PayPal"), listOf("paypal")),
        PayOption("AirTM", listOf("AirTM"), listOf("airtm")),
        PayOption("Reserve", listOf("Reserve"), listOf("reserve")),
        PayOption("Binance Pay", listOf("BinancePay"), listOf("binance pay", "binancepay")),
        PayOption("Wally Tech", listOf("WallyTech", "Wally"), listOf("wally"))
    )

    val toneLabels = arrayOf(
        "Doble pitido",
        "Pitido corto",
        "Alarma rápida",
        "Notificación del sistema",
        "Alarma del sistema"
    )

    val vibrateLabels = arrayOf(
        "Doble",
        "Corta",
        "Larga / Intensa"
    )

    val tgTopLabels = arrayOf(
        "Solo Top 1",
        "Top 3 ofertas",
        "Top 5 ofertas"
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val mainHandler = Handler(Looper.getMainLooper())

    fun prefs(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadConfig(context: Context): P2PConfig {
        val p = prefs(context)
        val savedPays = p.getStringSet("pays", setOf("0")) ?: setOf("0")
        val paySet = savedPays.mapNotNull { it.toIntOrNull() }
            .filter { it in payCatalog.indices }
            .toCollection(LinkedHashSet())

        val legacySound = p.getBoolean("sound", true)
        val legacyOnlyChange = p.getBoolean("only_change", true)

        return P2PConfig(
            tradeType = p.getString("side", "SELL") ?: "SELL",
            minVes = p.getString("min_ves", "100000") ?: "100000",
            payIndices = paySet,
            loopSeconds = p.getInt("loop_sec", 30).coerceIn(5, 3600),
            target = p.getString("target", "") ?: "",
            wakeLockEnabled = p.getBoolean("wake_lock", true),
            tgEnabled = p.getBoolean("tg_enabled", true),
            tgToken = p.getString("tg_token", "") ?: "",
            tgChat = p.getString("tg_chat", "") ?: "",
            tgOnlyChange = p.getBoolean("tg_only_change", legacyOnlyChange),
            tgTopCount = p.getInt("tg_top_count", 1).let { if (it == 3 || it == 5) it else 1 },
            tgIncludeDetails = p.getBoolean("tg_include_details", true),
            soundEnabled = p.getBoolean("sound_enabled", legacySound),
            soundTone = p.getInt("sound_tone", 0).coerceIn(0, toneLabels.lastIndex),
            soundVolume = p.getInt("sound_volume", 90).coerceIn(10, 100),
            soundUseAlarmStream = p.getBoolean("sound_use_alarm_stream", false),
            vibrateEnabled = p.getBoolean("vibrate_enabled", legacySound),
            vibratePattern = p.getInt("vibrate_pattern", 0).coerceIn(0, vibrateLabels.lastIndex)
        )
    }

    fun saveConfig(context: Context, cfg: P2PConfig, resetAlertIfFilterChanged: Boolean = true) {
        val p = prefs(context)
        val filterChanged = resetAlertIfFilterChanged && (
            p.getString("side", "SELL") != cfg.tradeType ||
                p.getString("min_ves", "100000") != cfg.minVes.trim() ||
                (p.getStringSet("pays", setOf("0")) ?: setOf("0")) != cfg.payIndices.map { it.toString() }.toSet() ||
                p.getString("target", "") != cfg.target.trim()
            )

        val editor = p.edit()
            .putString("side", cfg.tradeType)
            .putString("min_ves", cfg.minVes.trim())
            .putStringSet("pays", cfg.payIndices.map { it.toString() }.toSet())
            .putInt("loop_sec", cfg.loopSeconds.coerceIn(5, 3600))
            .putString("target", cfg.target.trim())
            .putBoolean("wake_lock", cfg.wakeLockEnabled)
            .putBoolean("tg_enabled", cfg.tgEnabled)
            .putString("tg_token", cfg.tgToken.trim())
            .putString("tg_chat", cfg.tgChat.trim())
            .putBoolean("tg_only_change", cfg.tgOnlyChange)
            .putInt("tg_top_count", cfg.tgTopCount)
            .putBoolean("tg_include_details", cfg.tgIncludeDetails)
            .putBoolean("sound_enabled", cfg.soundEnabled)
            .putInt("sound_tone", cfg.soundTone.coerceIn(0, toneLabels.lastIndex))
            .putInt("sound_volume", cfg.soundVolume.coerceIn(10, 100))
            .putBoolean("sound_use_alarm_stream", cfg.soundUseAlarmStream)
            .putBoolean("vibrate_enabled", cfg.vibrateEnabled)
            .putInt("vibrate_pattern", cfg.vibratePattern.coerceIn(0, vibrateLabels.lastIndex))

        if (filterChanged) {
            editor.remove("last_alerted_price")
        }
        editor.apply()
    }

    fun loadLastState(context: Context): P2PFetchResult {
        val p = prefs(context)
        return P2PFetchResult(
            adsJson = p.getString("last_ads_json", "[]") ?: "[]",
            topPriceStr = p.getString("last_top_price", "") ?: "",
            topMerchant = p.getString("last_top_merchant", "") ?: "",
            timestamp = p.getString("last_time", "") ?: "",
            filterSummary = p.getString("last_filter_summary", "") ?: "",
            error = p.getString("last_error", "") ?: ""
        )
    }

    fun selectedLabels(payIndices: Set<Int>): List<String> =
        payIndices.sorted().filter { it in payCatalog.indices }.map { payCatalog[it].label }

    fun normalizeText(input: String): String =
        input.lowercase(Locale.ROOT)
            .replace("á", "a")
            .replace("é", "e")
            .replace("í", "i")
            .replace("ó", "o")
            .replace("ú", "u")
            .replace("ü", "u")

    private fun extractMethodsText(row: JSONObject): String {
        val methods = row.optJSONObject("adv")?.optJSONArray("tradeMethods") ?: JSONArray()
        return buildString {
            for (m in 0 until methods.length()) {
                val obj = methods.optJSONObject(m) ?: continue
                append(obj.optString("tradeMethodName")).append(' ')
                append(obj.optString("tradeShortName")).append(' ')
                append(obj.optString("identifier")).append(' ')
                append(obj.optString("payType")).append(' ')
            }
        }.let { normalizeText(it) }
    }

    private fun matchesAtLeastOneMethod(row: JSONObject, chosen: List<PayOption>): Boolean {
        if (chosen.isEmpty()) return true
        val joined = extractMethodsText(row)
        return chosen.any { opt ->
            opt.keywords.any { kw -> joined.contains(normalizeText(kw)) }
        }
    }

    private fun queryBinance(tradeType: String, minAmount: Double, payCodes: List<String>, page: Int = 1): JSONArray {
        val payload = JSONObject().apply {
            put("fiat", "VES")
            put("asset", "USDT")
            put("tradeType", tradeType)
            put("page", page)
            put("rows", 20)
            put("payTypes", JSONArray().apply { payCodes.distinct().forEach { put(it) } })
            put("publisherType", JSONObject.NULL)
            if (minAmount > 0.0) {
                if (minAmount == minAmount.toLong().toDouble()) {
                    put("transAmount", minAmount.toLong())
                } else {
                    put("transAmount", minAmount)
                }
            }
        }

        val req = Request.Builder()
            .url(BINANCE_P2P_URL)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .addHeader("Accept", "application/json, text/plain, */*")
            .addHeader("Origin", "https://p2p.binance.com")
            .addHeader("Referer", "https://p2p.binance.com/en/trade/all-payments/USDT?fiat=VES")
            .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
            .build()

        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string() ?: ""
            if (!resp.isSuccessful) throw RuntimeException("HTTP ${resp.code}")
            return JSONObject(body).optJSONArray("data") ?: JSONArray()
        }
    }

    private fun fetchMatchingAds(cfg: P2PConfig): JSONArray {
        val minAmount = cfg.minVes.trim().replace(",", ".").toDoubleOrNull() ?: 0.0
        val chosen = cfg.payIndices.sorted().filter { it in payCatalog.indices }.map { payCatalog[it] }

        // 1) Consulta general sin payTypes para no perder ofertas por códigos internos distintos
        val generalAds = queryBinance(cfg.tradeType, minAmount, emptyList(), page = 1)
        if (chosen.isEmpty()) {
            return generalAds
        }

        val seenAdvNos = HashSet<String>()
        val collected = mutableListOf<JSONObject>()

        fun addIfMatches(arr: JSONArray) {
            for (i in 0 until arr.length()) {
                val row = arr.optJSONObject(i) ?: continue
                if (!matchesAtLeastOneMethod(row, chosen)) continue
                val advNo = row.optJSONObject("adv")?.optString("advNo") ?: "idx_${collected.size}_$i"
                if (seenAdvNos.add(advNo)) {
                    collected.add(row)
                }
            }
        }

        // Modo OR: acepta cualquier oferta que cumpla con AL MENOS UNO de los métodos elegidos
        addIfMatches(generalAds)

        // 2) Si hay menos de 5 coincidencias, complementa consultando con payTypes
        if (collected.size < 5) {
            val apiCodes = chosen.flatMap { it.apiCodes }.distinct()
            if (apiCodes.isNotEmpty()) {
                try {
                    val targetedAds = queryBinance(cfg.tradeType, minAmount, apiCodes, page = 1)
                    addIfMatches(targetedAds)
                } catch (_: Exception) {
                }
            }
        }

        // 3) Si aún no hay coincidencias, revisa página 2 de la lista general y aplica OR
        if (collected.isEmpty()) {
            try {
                val page2 = queryBinance(cfg.tradeType, minAmount, emptyList(), page = 2)
                addIfMatches(page2)
            } catch (_: Exception) {
            }
        }

        val isBuy = cfg.tradeType == "BUY"
        collected.sortWith { a, b ->
            val priceA = a.optJSONObject("adv")?.optString("price")?.toDoubleOrNull()
                ?: if (isBuy) Double.MAX_VALUE else 0.0
            val priceB = b.optJSONObject("adv")?.optString("price")?.toDoubleOrNull()
                ?: if (isBuy) Double.MAX_VALUE else 0.0
            if (isBuy) priceA.compareTo(priceB) else priceB.compareTo(priceA)
        }

        return JSONArray().apply {
            collected.forEach { put(it) }
        }
    }

    fun performFetchAndProcess(context: Context, cfg: P2PConfig, allowAlert: Boolean): P2PFetchResult {
        val now = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val labels = selectedLabels(cfg.payIndices)
        val filterSummary = if (labels.isEmpty()) "Todos" else labels.joinToString(" | ")

        return try {
            val ads = fetchMatchingAds(cfg)
            val savedTop = JSONArray()
            val topLimit = minOf(ads.length(), 5)
            for (i in 0 until topLimit) {
                savedTop.put(ads.getJSONObject(i))
            }

            if (savedTop.length() == 0) {
                val emptyResult = P2PFetchResult(
                    adsJson = "[]",
                    topPriceStr = "",
                    topMerchant = "",
                    timestamp = now,
                    filterSummary = filterSummary,
                    error = ""
                )
                saveLastState(context, emptyResult)
                return emptyResult
            }

            val top = savedTop.getJSONObject(0)
            val topPriceStr = top.getJSONObject("adv").optString("price")
            val topPrice = topPriceStr.toDoubleOrNull() ?: 0.0
            val topMerchant = top.getJSONObject("advertiser").optString("nickName")

            val result = P2PFetchResult(
                adsJson = savedTop.toString(),
                topPriceStr = topPriceStr,
                topMerchant = topMerchant,
                timestamp = now,
                filterSummary = filterSummary,
                error = ""
            )
            saveLastState(context, result)

            if (allowAlert && topPrice > 0.0) {
                val target = cfg.target.trim().replace(",", ".").toDoubleOrNull()
                val hitsTarget = target == null || (if (cfg.tradeType == "BUY") topPrice <= target else topPrice >= target)
                val lastAlerted = prefs(context).getString("last_alerted_price", "") ?: ""
                val priceChanged = !cfg.tgOnlyChange || topPriceStr != lastAlerted

                if (hitsTarget && priceChanged) {
                    if (cfg.soundEnabled || cfg.vibrateEnabled) {
                        triggerSoundAndVibration(context, cfg)
                    }
                    if (cfg.tgEnabled && cfg.tgToken.isNotBlank() && cfg.tgChat.isNotBlank()) {
                        val msg = buildTelegramMessage(cfg, savedTop, filterSummary, target, now)
                        sendTelegram(cfg.tgToken, cfg.tgChat, msg)
                    }
                    prefs(context).edit().putString("last_alerted_price", topPriceStr).apply()
                }
            }

            result
        } catch (e: Exception) {
            val errResult = P2PFetchResult(
                adsJson = prefs(context).getString("last_ads_json", "[]") ?: "[]",
                topPriceStr = prefs(context).getString("last_top_price", "") ?: "",
                topMerchant = prefs(context).getString("last_top_merchant", "") ?: "",
                timestamp = now,
                filterSummary = filterSummary,
                error = e.message ?: "Error de red"
            )
            saveLastState(context, errResult)
            errResult
        }
    }

    private fun saveLastState(context: Context, result: P2PFetchResult) {
        prefs(context).edit()
            .putString("last_ads_json", result.adsJson)
            .putString("last_top_price", result.topPriceStr)
            .putString("last_top_merchant", result.topMerchant)
            .putString("last_time", result.timestamp)
            .putString("last_filter_summary", result.filterSummary)
            .putString("last_error", result.error)
            .apply()
    }

    private fun buildTelegramMessage(
        cfg: P2PConfig,
        ads: JSONArray,
        filterSummary: String,
        target: Double?,
        timestamp: String
    ): String {
        val count = minOf(ads.length(), cfg.tgTopCount)
        val sb = StringBuilder()
        val sideLabel = if (cfg.tradeType == "BUY") "COMPRA (BUY)" else "VENTA (SELL)"
        sb.append("Binance P2P USDT/VES — ").append(sideLabel).append('\n')
        if (target != null) {
            sb.append("Objetivo cumplido: ").append(if (cfg.tradeType == "BUY") "<=" else ">=")
                .append(' ').append(target).append(" VES\n")
        }
        sb.append("Filtros (OR): ").append(filterSummary)
        if (cfg.minVes.isNotBlank()) {
            sb.append(" | Mín: ").append(cfg.minVes).append(" VES")
        }
        sb.append("\nHora: ").append(timestamp).append("\n\n")

        for (i in 0 until count) {
            val row = ads.getJSONObject(i)
            val adv = row.getJSONObject("adv")
            val merchant = row.getJSONObject("advertiser").optString("nickName")
            val price = adv.optString("price")
            sb.append(i + 1).append(". ").append(price).append(" VES — ").append(merchant).append('\n')

            if (cfg.tgIncludeDetails) {
                val minAmt = adv.optString("minSingleTransAmount")
                val maxAmt = adv.optString("maxSingleTransAmount")
                sb.append("   Límite: ").append(minAmt).append(" – ").append(maxAmt).append(" VES\n")

                val methodsArr = adv.optJSONArray("tradeMethods") ?: JSONArray()
                val methods = (0 until methodsArr.length()).mapNotNull { idx ->
                    val m = methodsArr.optJSONObject(idx) ?: return@mapNotNull null
                    m.optString("tradeShortName").ifBlank { m.optString("tradeMethodName") }.ifBlank { null }
                }.distinct().joinToString(", ")

                if (methods.isNotBlank()) {
                    sb.append("   Métodos: ").append(methods).append('\n')
                }
            }
        }
        return sb.toString().trim()
    }

    fun sendTelegram(token: String, chatId: String, message: String): Pair<Boolean, String> {
        val cleanToken = token.trim()
        val cleanChat = chatId.trim()
        if (cleanToken.isEmpty() || cleanChat.isEmpty()) {
            return false to "Falta Bot Token o Chat ID"
        }

        return try {
            val body = JSONObject().apply {
                put("chat_id", cleanChat)
                put("text", message)
                put("disable_web_page_preview", true)
            }.toString().toRequestBody("application/json".toMediaType())

            val req = Request.Builder()
                .url("https://api.telegram.org/bot$cleanToken/sendMessage")
                .post(body)
                .build()

            client.newCall(req).execute().use { resp ->
                val respStr = resp.body?.string() ?: ""
                if (resp.isSuccessful) {
                    true to "Enviado correctamente (HTTP ${resp.code})"
                } else {
                    val desc = try {
                        JSONObject(respStr).optString("description")
                    } catch (_: Exception) {
                        ""
                    }
                    false to "HTTP ${resp.code}${if (desc.isNotBlank()) ": $desc" else ""}"
                }
            }
        } catch (e: Exception) {
            false to (e.message ?: "Error al conectar con Telegram")
        }
    }

    fun triggerSoundAndVibration(context: Context, cfg: P2PConfig) {
        if (cfg.soundEnabled) {
            try {
                if (cfg.soundTone in 0..2) {
                    val stream = if (cfg.soundUseAlarmStream) {
                        AudioManager.STREAM_ALARM
                    } else {
                        AudioManager.STREAM_NOTIFICATION
                    }
                    val tone = when (cfg.soundTone) {
                        1 -> ToneGenerator.TONE_PROP_BEEP
                        2 -> ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD
                        else -> ToneGenerator.TONE_PROP_BEEP2
                    }
                    val duration = when (cfg.soundTone) {
                        1 -> 220
                        2 -> 600
                        else -> 380
                    }
                    val tg = ToneGenerator(stream, cfg.soundVolume.coerceIn(10, 100))
                    tg.startTone(tone, duration)
                    mainHandler.postDelayed({
                        try {
                            tg.release()
                        } catch (_: Exception) {
                        }
                    }, duration + 300L)
                } else {
                    val type = if (cfg.soundTone == 4) {
                        RingtoneManager.TYPE_ALARM
                    } else {
                        RingtoneManager.TYPE_NOTIFICATION
                    }
                    val uri = RingtoneManager.getDefaultUri(type)
                        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                    if (uri != null) {
                        val ringtone = RingtoneManager.getRingtone(context.applicationContext, uri)
                        ringtone?.let {
                            it.audioAttributes = AudioAttributes.Builder()
                                .setUsage(
                                    if (cfg.soundUseAlarmStream || cfg.soundTone == 4) {
                                        AudioAttributes.USAGE_ALARM
                                    } else {
                                        AudioAttributes.USAGE_NOTIFICATION
                                    }
                                )
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                it.volume = cfg.soundVolume.coerceIn(10, 100) / 100f
                            }
                            it.play()
                            mainHandler.postDelayed({
                                try {
                                    if (it.isPlaying) it.stop()
                                } catch (_: Exception) {
                                }
                            }, 3000L)
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        if (cfg.vibrateEnabled) {
            try {
                val pattern = when (cfg.vibratePattern) {
                    1 -> longArrayOf(0, 180)
                    2 -> longArrayOf(0, 500, 150, 500)
                    else -> longArrayOf(0, 220, 120, 220)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                    vm.defaultVibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
                } else {
                    @Suppress("DEPRECATION")
                    val v = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        v.vibrate(VibrationEffect.createWaveform(pattern, -1))
                    } else {
                        @Suppress("DEPRECATION")
                        v.vibrate(pattern, -1)
                    }
                }
            } catch (_: Exception) {
            }
        }
    }
}

class P2PMonitorService : Service() {

    companion object {
        const val CHANNEL_ID = "p2p_monitor_channel"
        const val NOTIFICATION_ID = 1001

        const val ACTION_START = "com.example.p2ptracker.action.START"
        const val ACTION_STOP = "com.example.p2ptracker.action.STOP"
        const val ACTION_RELOAD = "com.example.p2ptracker.action.RELOAD"
        const val ACTION_CHECK_NOW = "com.example.p2ptracker.action.CHECK_NOW"
        const val BROADCAST_UPDATE = "com.example.p2ptracker.broadcast.UPDATE"

        @Volatile
        var isRunning: Boolean = false
    }

    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val inFlight = AtomicBoolean(false)

    private var wakeLock: PowerManager.WakeLock? = null
    private lateinit var notificationManager: NotificationManager

    private val loopRunnable = Runnable { runFetchCycle() }

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannel()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "P2PTracker::MonitorWakeLock").apply {
            setReferenceCounted(false)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopMonitoring()
                return START_NOT_STICKY
            }
            ACTION_RELOAD -> {
                if (isRunning) {
                    val cfg = P2PHelper.loadConfig(this)
                    ensureForeground("Actualizando ajustes (${cfg.loopSeconds}s)...", "")
                    syncWakeLock(cfg)
                    handler.removeCallbacks(loopRunnable)
                    handler.post(loopRunnable)
                }
                return START_STICKY
            }
            ACTION_CHECK_NOW -> {
                if (isRunning) {
                    handler.removeCallbacks(loopRunnable)
                    handler.post(loopRunnable)
                }
                return START_STICKY
            }
            else -> {
                val cfg = P2PHelper.loadConfig(this)
                isRunning = true
                ensureForeground(
                    "Monitoreando USDT/VES (${cfg.tradeType})",
                    "Intervalo: ${cfg.loopSeconds}s • Iniciando..."
                )
                syncWakeLock(cfg)
                sendBroadcastUpdate()
                handler.removeCallbacks(loopRunnable)
                handler.post(loopRunnable)
                return START_STICKY
            }
        }
    }

    private fun runFetchCycle() {
        if (!isRunning) return
        if (!inFlight.compareAndSet(false, true)) return

        val cfg = P2PHelper.loadConfig(this)
        syncWakeLock(cfg)

        executor.execute {
            try {
                val result = P2PHelper.performFetchAndProcess(this, cfg, allowAlert = true)
                val notifTitle: String
                val notifBody: String

                if (result.error.isNotBlank()) {
                    notifTitle = "USDT/VES — Error de consulta"
                    notifBody = "${result.error} • Reintento en ${cfg.loopSeconds}s"
                } else if (result.topPriceStr.isBlank()) {
                    notifTitle = "USDT/VES (${cfg.tradeType}) — Sin ofertas"
                    notifBody = "${result.filterSummary} • ${result.timestamp}"
                } else {
                    notifTitle = "${result.topPriceStr} VES (${cfg.tradeType})"
                    notifBody = "${result.topMerchant} • ${result.filterSummary} • ${result.timestamp}"
                }

                if (isRunning) {
                    updateNotification(notifTitle, notifBody)
                }
                sendBroadcastUpdate()
            } finally {
                inFlight.set(false)
                handler.post {
                    if (isRunning) {
                        val nextCfg = P2PHelper.loadConfig(this)
                        handler.removeCallbacks(loopRunnable)
                        handler.postDelayed(loopRunnable, nextCfg.loopSeconds * 1000L)
                    }
                }
            }
        }
    }

    private fun syncWakeLock(cfg: P2PConfig) {
        val wl = wakeLock ?: return
        try {
            if (cfg.wakeLockEnabled) {
                if (!wl.isHeld) {
                    val timeoutMs = (cfg.loopSeconds * 3000L).coerceAtLeast(30 * 60_000L)
                    wl.acquire(timeoutMs)
                }
            } else {
                releaseWakeLock()
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
    }

    private fun stopMonitoring() {
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        releaseWakeLock()
        sendBroadcastUpdate()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun ensureForeground(title: String, body: String) {
        val notification = buildNotification(title, body)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
        } catch (_: Exception) {
        }
    }

    private fun updateNotification(title: String, body: String) {
        try {
            notificationManager.notify(NOTIFICATION_ID, buildNotification(title, body))
        } catch (_: Exception) {
        }
    }

    private fun buildNotification(title: String, body: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, P2PMonitorService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Detener", stopPending)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Monitoreo USDT/VES",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Mantiene activo el monitoreo P2P en segundo plano"
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun sendBroadcastUpdate() {
        val intent = Intent(BROADCAST_UPDATE).apply {
            setPackage(packageName)
        }
        sendBroadcast(intent)
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        releaseWakeLock()
        try {
            executor.shutdownNow()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
