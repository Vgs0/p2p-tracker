package com.example.p2ptracker

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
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
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class PayOption(
    val label: String,
    val apiCodes: List<String>,
    val keywords: List<String>,
    val isPrimary: Boolean
)

data class P2PConfig(
    val tradeType: String,
    val minVes: String,
    val payIndices: Set<Int>,
    val loopSeconds: Int,
    val targetBuy: String,
    val targetSell: String,
    val tgEnabled: Boolean,
    val tgToken: String,
    val tgChat: String,
    val tgOnlyChange: Boolean,
    val tgDetailedTop3: Boolean,
    val soundEnabled: Boolean,
    val soundUseAlarmStream: Boolean,
    val vibrateEnabled: Boolean
) {
    fun activeTarget(): String = if (tradeType == "BUY") targetBuy else targetSell
}

data class P2PFetchResult(
    val adsJson: String,
    val side: String,
    val topPriceStr: String,
    val topMerchant: String,
    val timestamp: String,
    val filterSummary: String,
    val trend: String,
    val deltaStr: String,
    val error: String
)

object P2PHelper {

    const val PREFS_NAME = "p2p_prefs"
    private const val LEARNED_CODES_KEY = "learned_pay_codes"
    private const val BINANCE_P2P_URL = "https://p2p.binance.com/bapi/c2c/v2/friendly/c2c/adv/search"

    // Orden fijo para preservar compatibilidad con selecciones previas guardadas.
    // Índices 0..6: Principales en Venezuela | Índices 7..19: Otros bancos y billeteras
    val payCatalog = listOf(
        PayOption(
            "Banco de Venezuela",
            listOf("BancoDeVenezuela", "BancoVenezuela", "Banco de Venezuela"),
            listOf("banco de venezuela", "bancodevenezuela", "bancovenezuela", "bdv"),
            isPrimary = true
        ),
        PayOption(
            "Pago Móvil",
            listOf("PagoMovil", "PagoMovilBanPlus"),
            listOf("pago movil", "pagomovil", "mobile payment"),
            isPrimary = true
        ),
        PayOption("Banesco", listOf("Banesco"), listOf("banesco"), isPrimary = true),
        PayOption("Mercantil", listOf("Mercantil"), listOf("mercantil"), isPrimary = true),
        PayOption("Provincial", listOf("Provincial", "BBVAProvincial"), listOf("provincial"), isPrimary = true),
        PayOption("BNC", listOf("BNC", "BancoNacionalDeCredito"), listOf("bnc", "nacional de credito"), isPrimary = true),
        PayOption("Bancamiga", listOf("Bancamiga"), listOf("bancamiga"), isPrimary = true),

        PayOption("Banco del Tesoro", listOf("BancoDelTesoro"), listOf("tesoro"), isPrimary = false),
        PayOption("Banco Exterior", listOf("BancoExterior"), listOf("exterior"), isPrimary = false),
        PayOption("Banco Plaza", listOf("BancoPlaza"), listOf("banco plaza", "plaza"), isPrimary = false),
        PayOption("Venezolano de Crédito", listOf("VenezolanoDeCredito", "BancoVenezolano"), listOf("venezolano de credito", "bvc"), isPrimary = false),
        PayOption("Banplus", listOf("Banplus"), listOf("banplus"), isPrimary = false),
        PayOption("Bancaribe", listOf("Bancaribe"), listOf("bancaribe"), isPrimary = false),
        PayOption("Zelle", listOf("Zelle"), listOf("zelle"), isPrimary = false),
        PayOption("Zinli", listOf("Zinli"), listOf("zinli"), isPrimary = false),
        PayOption("PayPal", listOf("PayPal"), listOf("paypal"), isPrimary = false),
        PayOption("AirTM", listOf("AirTM"), listOf("airtm"), isPrimary = false),
        PayOption("Reserve", listOf("Reserve"), listOf("reserve"), isPrimary = false),
        PayOption("Binance Pay", listOf("BinancePay"), listOf("binance pay", "binancepay"), isPrimary = false),
        PayOption("Wally Tech", listOf("WallyTech", "Wally"), listOf("wally"), isPrimary = false)
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val mainHandler = Handler(Looper.getMainLooper())

    fun prefs(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadConfig(context: Context): P2PConfig {
        val p = prefs(context)
        val savedSide = p.getString("side", "SELL") ?: "SELL"
        val savedPays = p.getStringSet("pays", setOf("0")) ?: setOf("0")
        val paySet = savedPays.mapNotNull { it.toIntOrNull() }
            .filter { it in payCatalog.indices }
            .toCollection(LinkedHashSet())

        val legacyTarget = p.getString("target", "") ?: ""
        val targetBuy = if (p.contains("target_buy")) {
            p.getString("target_buy", "") ?: ""
        } else if (savedSide == "BUY") {
            legacyTarget
        } else {
            ""
        }
        val targetSell = if (p.contains("target_sell")) {
            p.getString("target_sell", "") ?: ""
        } else if (savedSide == "SELL") {
            legacyTarget
        } else {
            ""
        }

        val legacySound = p.getBoolean("sound", true)
        val legacyOnlyChange = p.getBoolean("only_change", true)
        val legacyDetailed = p.getInt("tg_top_count", 1) > 1 || p.getBoolean("tg_detailed_top3", false)

        return P2PConfig(
            tradeType = savedSide,
            minVes = p.getString("min_ves", "100000") ?: "100000",
            payIndices = paySet,
            loopSeconds = p.getInt("loop_sec", 30).coerceIn(5, 3600),
            targetBuy = targetBuy,
            targetSell = targetSell,
            tgEnabled = p.getBoolean("tg_enabled", true),
            tgToken = p.getString("tg_token", "") ?: "",
            tgChat = p.getString("tg_chat", "") ?: "",
            tgOnlyChange = p.getBoolean("tg_only_change", legacyOnlyChange),
            tgDetailedTop3 = p.getBoolean("tg_detailed_top3", legacyDetailed),
            soundEnabled = p.getBoolean("sound_enabled", legacySound),
            soundUseAlarmStream = p.getBoolean("sound_use_alarm_stream", false),
            vibrateEnabled = p.getBoolean("vibrate_enabled", legacySound)
        )
    }

    fun saveConfig(context: Context, cfg: P2PConfig) {
        val p = prefs(context)
        val oldMinVes = p.getString("min_ves", "100000") ?: "100000"
        val oldPays = p.getStringSet("pays", setOf("0")) ?: setOf("0")
        val newPays = cfg.payIndices.map { it.toString() }.toSet()
        val oldTargetBuy = p.getString("target_buy", "") ?: ""
        val oldTargetSell = p.getString("target_sell", "") ?: ""

        val commonChanged = oldMinVes != cfg.minVes.trim() || oldPays != newPays

        val editor = p.edit()
            .putString("side", cfg.tradeType)
            .putString("min_ves", cfg.minVes.trim())
            .putStringSet("pays", newPays)
            .putInt("loop_sec", cfg.loopSeconds.coerceIn(5, 3600))
            .putString("target_buy", cfg.targetBuy.trim())
            .putString("target_sell", cfg.targetSell.trim())
            .putBoolean("tg_enabled", cfg.tgEnabled)
            .putString("tg_token", cfg.tgToken.trim())
            .putString("tg_chat", cfg.tgChat.trim())
            .putBoolean("tg_only_change", cfg.tgOnlyChange)
            .putBoolean("tg_detailed_top3", cfg.tgDetailedTop3)
            .putBoolean("sound_enabled", cfg.soundEnabled)
            .putBoolean("sound_use_alarm_stream", cfg.soundUseAlarmStream)
            .putBoolean("vibrate_enabled", cfg.vibrateEnabled)

        if (commonChanged || oldTargetBuy != cfg.targetBuy.trim()) {
            editor.remove("last_alerted_price_BUY")
        }
        if (commonChanged || oldTargetSell != cfg.targetSell.trim()) {
            editor.remove("last_alerted_price_SELL")
        }
        editor.apply()
    }

    fun loadLastState(context: Context): P2PFetchResult {
        val p = prefs(context)
        return P2PFetchResult(
            adsJson = p.getString("last_ads_json", "[]") ?: "[]",
            side = p.getString("last_side", "") ?: "",
            topPriceStr = p.getString("last_top_price", "") ?: "",
            topMerchant = p.getString("last_top_merchant", "") ?: "",
            timestamp = p.getString("last_time", "") ?: "",
            filterSummary = p.getString("last_filter_summary", "") ?: "",
            trend = p.getString("last_trend", "") ?: "",
            deltaStr = p.getString("last_delta", "") ?: "",
            error = p.getString("last_error", "") ?: ""
        )
    }

    fun shortPaySummary(payIndices: Set<Int>): String {
        val labels = payIndices.sorted().filter { it in payCatalog.indices }.map { payCatalog[it].label }
        return when (labels.size) {
            0 -> "Todos los métodos"
            1 -> labels[0]
            else -> "${labels[0]} +${labels.size - 1}"
        }
    }

    fun fullPaySummary(payIndices: Set<Int>): String {
        val labels = payIndices.sorted().filter { it in payCatalog.indices }.map { payCatalog[it].label }
        return if (labels.isEmpty()) "Todos" else labels.joinToString(", ")
    }

    fun formatPrice(raw: String): String {
        val clean = raw.trim()
        val bd = clean.toBigDecimalOrNull() ?: return clean
        val parts = bd.toPlainString().split(".")
        val intPart = parts[0].toLongOrNull()?.let {
            NumberFormat.getIntegerInstance(Locale.US).format(it)
        } ?: parts[0]
        return if (parts.size > 1 && parts[1].isNotEmpty()) "$intPart.${parts[1]}" else intPart
    }

    fun formatVes(raw: String): String {
        val value = raw.trim().replace(",", ".").toDoubleOrNull() ?: return raw
        val fmt = NumberFormat.getNumberInstance(Locale.US).apply {
            maximumFractionDigits = if (value % 1.0 == 0.0) 0 else 2
            minimumFractionDigits = 0
        }
        return fmt.format(value)
    }

    fun formatUsdt(raw: String): String {
        val value = raw.trim().toDoubleOrNull() ?: return raw
        val fmt = NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
        return fmt.format(value)
    }

    fun formatFinishRate(raw: Double): String {
        if (raw.isNaN() || raw <= 0.0) return ""
        val pct = if (raw <= 1.0) raw * 100.0 else raw
        return String.format(Locale.US, "%.1f%%", pct)
    }

    fun formatInt(value: Int): String = NumberFormat.getIntegerInstance(Locale.US).format(value)

    private fun normalizeText(input: String): String =
        input.lowercase(Locale.ROOT)
            .replace("á", "a")
            .replace("é", "e")
            .replace("í", "i")
            .replace("ó", "o")
            .replace("ú", "u")
            .replace("ü", "u")

    private fun loadLearnedCodes(context: Context): MutableMap<Int, MutableSet<String>> {
        val map = mutableMapOf<Int, MutableSet<String>>()
        val raw = prefs(context).getString(LEARNED_CODES_KEY, "{}") ?: "{}"
        try {
            val json = JSONObject(raw)
            val keys = json.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val idx = key.toIntOrNull() ?: continue
                if (idx !in payCatalog.indices) continue
                val arr = json.optJSONArray(key) ?: continue
                val codes = mutableSetOf<String>()
                for (i in 0 until arr.length()) {
                    val code = arr.optString(i)
                    if (code.isNotBlank()) codes.add(code)
                }
                if (codes.isNotEmpty()) map[idx] = codes
            }
        } catch (_: Exception) {
        }
        return map
    }

    private fun learnPayIdentifiers(context: Context, ads: JSONArray) {
        val learned = loadLearnedCodes(context)
        var changed = false

        for (i in 0 until ads.length()) {
            val methods = ads.optJSONObject(i)?.optJSONObject("adv")?.optJSONArray("tradeMethods") ?: continue
            for (m in 0 until methods.length()) {
                val obj = methods.optJSONObject(m) ?: continue
                val identifier = obj.optString("identifier").trim()
                if (identifier.isEmpty()) continue
                val combined = normalizeText(
                    "${obj.optString("tradeMethodName")} ${obj.optString("tradeShortName")} $identifier ${obj.optString("payType")}"
                )
                payCatalog.forEachIndexed { idx, opt ->
                    if (opt.keywords.any { kw -> combined.contains(normalizeText(kw)) }) {
                        val set = learned.getOrPut(idx) { linkedSetOf() }
                        if (set.size < 4 && set.add(identifier)) {
                            changed = true
                        }
                    }
                }
            }
        }

        if (changed) {
            val json = JSONObject()
            learned.forEach { (idx, codes) ->
                json.put(idx.toString(), JSONArray().apply { codes.forEach { put(it) } })
            }
            prefs(context).edit().putString(LEARNED_CODES_KEY, json.toString()).apply()
        }
    }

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

    private fun fetchMatchingAds(context: Context, cfg: P2PConfig): JSONArray {
        val minAmount = cfg.minVes.trim().replace(",", ".").toDoubleOrNull() ?: 0.0
        val chosenIndices = cfg.payIndices.sorted().filter { it in payCatalog.indices }
        val chosenOptions = chosenIndices.map { payCatalog[it] }

        if (chosenOptions.isEmpty()) {
            val allAds = queryBinance(cfg.tradeType, minAmount, emptyList(), page = 1)
            learnPayIdentifiers(context, allAds)
            return allAds
        }

        // Si ya aprendimos el identificador real de todos los métodos elegidos, hace 1 sola consulta POST
        val learnedMap = loadLearnedCodes(context)
        val allHaveLearned = chosenIndices.all { !learnedMap[it].isNullOrEmpty() }
        if (allHaveLearned) {
            val learnedCodes = chosenIndices.flatMap { learnedMap[it].orEmpty() }.distinct()
            val fastAds = queryBinance(cfg.tradeType, minAmount, learnedCodes, page = 1)
            if (fastAds.length() > 0) {
                learnPayIdentifiers(context, fastAds)
                return fastAds
            }
        }

        // Respaldo: consulta general + filtrado OR local y aprendizaje de códigos reales
        val generalAds = queryBinance(cfg.tradeType, minAmount, emptyList(), page = 1)
        learnPayIdentifiers(context, generalAds)

        val seenAdvNos = HashSet<String>()
        val collected = mutableListOf<JSONObject>()

        fun addIfMatches(arr: JSONArray) {
            for (i in 0 until arr.length()) {
                val row = arr.optJSONObject(i) ?: continue
                if (!matchesAtLeastOneMethod(row, chosenOptions)) continue
                val advNo = row.optJSONObject("adv")?.optString("advNo") ?: "idx_${collected.size}_$i"
                if (seenAdvNos.add(advNo)) {
                    collected.add(row)
                }
            }
        }

        addIfMatches(generalAds)

        if (collected.size < 5) {
            val apiCodes = chosenOptions.flatMap { it.apiCodes }.distinct()
            if (apiCodes.isNotEmpty()) {
                try {
                    val targetedAds = queryBinance(cfg.tradeType, minAmount, apiCodes, page = 1)
                    learnPayIdentifiers(context, targetedAds)
                    addIfMatches(targetedAds)
                } catch (_: Exception) {
                }
            }
        }

        if (collected.isEmpty()) {
            try {
                val page2 = queryBinance(cfg.tradeType, minAmount, emptyList(), page = 2)
                learnPayIdentifiers(context, page2)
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

        return JSONArray().apply { collected.forEach { put(it) } }
    }

    fun performFetchAndProcess(context: Context, cfg: P2PConfig, allowAlert: Boolean): P2PFetchResult {
        val now = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val shortSummary = shortPaySummary(cfg.payIndices)
        val p = prefs(context)

        return try {
            val ads = fetchMatchingAds(context, cfg)
            val savedTop = JSONArray()
            val topLimit = minOf(ads.length(), 5)
            for (i in 0 until topLimit) {
                savedTop.put(ads.getJSONObject(i))
            }

            if (savedTop.length() == 0) {
                val emptyResult = P2PFetchResult(
                    adsJson = "[]",
                    side = cfg.tradeType,
                    topPriceStr = "",
                    topMerchant = "",
                    timestamp = now,
                    filterSummary = shortSummary,
                    trend = "",
                    deltaStr = "",
                    error = ""
                )
                saveLastState(context, emptyResult)
                return emptyResult
            }

            val top = savedTop.getJSONObject(0)
            val topPriceStr = top.getJSONObject("adv").optString("price")
            val topPrice = topPriceStr.toDoubleOrNull() ?: 0.0
            val topMerchant = top.getJSONObject("advertiser").optString("nickName")

            val prevKey = "prev_top_price_${cfg.tradeType}"
            val prevPrice = p.getString(prevKey, "")?.toDoubleOrNull() ?: 0.0
            var trend = ""
            var deltaStr = ""
            if (prevPrice > 0.0 && topPrice > 0.0) {
                val diff = topPrice - prevPrice
                when {
                    diff > 0.0 -> {
                        trend = "UP"
                        deltaStr = "+${String.format(Locale.US, "%.2f", diff)}"
                    }
                    diff < 0.0 -> {
                        trend = "DOWN"
                        deltaStr = String.format(Locale.US, "%.2f", diff)
                    }
                    else -> {
                        trend = "FLAT"
                        deltaStr = ""
                    }
                }
            }
            if (topPrice > 0.0) {
                p.edit().putString(prevKey, topPriceStr).apply()
            }

            val result = P2PFetchResult(
                adsJson = savedTop.toString(),
                side = cfg.tradeType,
                topPriceStr = topPriceStr,
                topMerchant = topMerchant,
                timestamp = now,
                filterSummary = shortSummary,
                trend = trend,
                deltaStr = deltaStr,
                error = ""
            )
            saveLastState(context, result)

            if (allowAlert && topPrice > 0.0) {
                val targetRaw = cfg.activeTarget().trim().replace(",", ".")
                val target = targetRaw.toDoubleOrNull()
                val hitsTarget = target == null || (if (cfg.tradeType == "BUY") topPrice <= target else topPrice >= target)
                val alertKey = "last_alerted_price_${cfg.tradeType}"
                val lastAlerted = p.getString(alertKey, "") ?: ""
                val priceChanged = !cfg.tgOnlyChange || topPriceStr != lastAlerted

                if (hitsTarget && priceChanged) {
                    if (cfg.soundEnabled || cfg.vibrateEnabled) {
                        triggerSoundAndVibration(context, cfg)
                    }
                    if (cfg.tgEnabled && cfg.tgToken.isNotBlank() && cfg.tgChat.isNotBlank()) {
                        val msg = buildTelegramMessage(cfg, savedTop, target, now)
                        sendTelegram(cfg.tgToken, cfg.tgChat, msg)
                    }
                    p.edit().putString(alertKey, topPriceStr).apply()
                }
            }

            result
        } catch (e: Exception) {
            val prev = loadLastState(context)
            val errResult = prev.copy(
                side = cfg.tradeType,
                timestamp = now,
                filterSummary = shortSummary,
                error = e.message ?: "Error de red"
            )
            saveLastState(context, errResult)
            errResult
        }
    }

    private fun saveLastState(context: Context, result: P2PFetchResult) {
        prefs(context).edit()
            .putString("last_ads_json", result.adsJson)
            .putString("last_side", result.side)
            .putString("last_top_price", result.topPriceStr)
            .putString("last_top_merchant", result.topMerchant)
            .putString("last_time", result.timestamp)
            .putString("last_filter_summary", result.filterSummary)
            .putString("last_trend", result.trend)
            .putString("last_delta", result.deltaStr)
            .putString("last_error", result.error)
            .apply()
    }

    private fun buildTelegramMessage(
        cfg: P2PConfig,
        ads: JSONArray,
        target: Double?,
        timestamp: String
    ): String {
        val sideLabel = if (cfg.tradeType == "BUY") "COMPRA" else "VENTA"
        val methodsFull = fullPaySummary(cfg.payIndices)
        val sb = StringBuilder()

        if (!cfg.tgDetailedTop3) {
            val top = ads.getJSONObject(0)
            val price = formatPrice(top.getJSONObject("adv").optString("price"))
            val merchant = top.getJSONObject("advertiser").optString("nickName")
            sb.append("USDT/VES ").append(sideLabel).append(": ").append(price).append(" VES\n")
            sb.append(merchant).append(" • ").append(methodsFull).append(" • ").append(timestamp)
            if (target != null) {
                sb.append("\nObjetivo: ").append(if (cfg.tradeType == "BUY") "<=" else ">=")
                    .append(' ').append(formatPrice(target.toString())).append(" VES")
            }
            return sb.toString()
        }

        val count = minOf(ads.length(), 3)
        sb.append("Binance P2P USDT/VES — ").append(sideLabel).append('\n')
        if (target != null) {
            sb.append("Objetivo: ").append(if (cfg.tradeType == "BUY") "<=" else ">=")
                .append(' ').append(formatPrice(target.toString())).append(" VES\n")
        }
        sb.append("Filtros (OR): ").append(methodsFull)
        if (cfg.minVes.isNotBlank()) {
            sb.append(" | Mín: ").append(formatVes(cfg.minVes)).append(" VES")
        }
        sb.append("\nHora: ").append(timestamp).append("\n\n")

        for (i in 0 until count) {
            val row = ads.getJSONObject(i)
            val adv = row.getJSONObject("adv")
            val advertiser = row.getJSONObject("advertiser")
            val merchant = advertiser.optString("nickName")
            val price = formatPrice(adv.optString("price"))
            val minAmt = formatVes(adv.optString("minSingleTransAmount"))
            val maxAmt = formatVes(adv.optString("maxSingleTransAmount"))
            val avail = adv.optString("tradableQuantity").ifBlank { adv.optString("surplusAmount") }
            val ratePct = formatFinishRate(advertiser.optDouble("monthFinishRate", 0.0))

            sb.append(i + 1).append(". ").append(price).append(" VES — ").append(merchant).append('\n')
            sb.append("   Límite: ").append(minAmt).append(" – ").append(maxAmt).append(" VES\n")
            if (avail.isNotBlank() || ratePct.isNotBlank()) {
                val stats = listOfNotNull(
                    if (avail.isNotBlank()) "${formatUsdt(avail)} USDT" else null,
                    if (ratePct.isNotBlank()) "$ratePct compl." else null
                ).joinToString(" • ")
                sb.append("   ").append(stats).append('\n')
            }

            val methodsArr = adv.optJSONArray("tradeMethods") ?: JSONArray()
            val methods = (0 until methodsArr.length()).mapNotNull { idx ->
                val m = methodsArr.optJSONObject(idx) ?: return@mapNotNull null
                m.optString("tradeShortName").ifBlank { m.optString("tradeMethodName") }.ifBlank { null }
            }.distinct().joinToString(", ")

            if (methods.isNotBlank()) {
                sb.append("   Métodos: ").append(methods).append('\n')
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
                val stream = if (cfg.soundUseAlarmStream) {
                    AudioManager.STREAM_ALARM
                } else {
                    AudioManager.STREAM_NOTIFICATION
                }
                val tg = ToneGenerator(stream, 90)
                tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 360)
                mainHandler.postDelayed({
                    try {
                        tg.release()
                    } catch (_: Exception) {
                    }
                }, 600L)
            } catch (_: Exception) {
            }
        }

        if (cfg.vibrateEnabled) {
            try {
                val pattern = longArrayOf(0, 220, 120, 220)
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

        @Volatile
        var isFetching: Boolean = false

        @Volatile
        var nextFetchAtMs: Long = 0L
    }

    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val inFlight = AtomicBoolean(false)

    private var wakeLock: PowerManager.WakeLock? = null
    private lateinit var notificationManager: NotificationManager

    private val scheduledTickRunnable = Runnable { runFetchCycle(allowAlert = true) }

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannel()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "P2PTracker::FetchWakeLock").apply {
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
                    ensureForeground("Actualizando (${cfg.loopSeconds}s)...", "")
                    handler.removeCallbacks(scheduledTickRunnable)
                    runFetchCycle(allowAlert = false)
                }
                return START_STICKY
            }
            ACTION_CHECK_NOW -> {
                if (isRunning) {
                    handler.removeCallbacks(scheduledTickRunnable)
                    runFetchCycle(allowAlert = false)
                }
                return START_STICKY
            }
            else -> {
                val cfg = P2PHelper.loadConfig(this)
                isRunning = true
                ensureForeground(
                    "Monitoreando USDT/VES (${if (cfg.tradeType == "BUY") "COMPRA" else "VENTA"})",
                    "Cada ${cfg.loopSeconds}s • Iniciando..."
                )
                handler.removeCallbacks(scheduledTickRunnable)
                sendBroadcastUpdate()
                runFetchCycle(allowAlert = true)
                return START_STICKY
            }
        }
    }

    private fun runFetchCycle(allowAlert: Boolean) {
        if (!isRunning) return
        if (!inFlight.compareAndSet(false, true)) return

        isFetching = true
        nextFetchAtMs = 0L
        sendBroadcastUpdate()

        val cfg = P2PHelper.loadConfig(this)
        acquireWakeLock()

        executor.execute {
            try {
                val result = P2PHelper.performFetchAndProcess(this, cfg, allowAlert = allowAlert)
                val sideLabel = if (cfg.tradeType == "BUY") "COMPRA" else "VENTA"
                val notifTitle: String
                val notifBody: String

                if (result.error.isNotBlank()) {
                    notifTitle = "USDT/VES — Error"
                    notifBody = "${result.error} • Reintento en ${cfg.loopSeconds}s"
                } else if (result.topPriceStr.isBlank()) {
                    notifTitle = "USDT/VES ($sideLabel) — Sin ofertas"
                    notifBody = "${result.filterSummary} • ${result.timestamp}"
                } else {
                    notifTitle = "${P2PHelper.formatPrice(result.topPriceStr)} VES ($sideLabel)"
                    notifBody = "${result.topMerchant} • ${result.filterSummary} • ${result.timestamp}"
                }

                if (isRunning) {
                    updateNotification(notifTitle, notifBody)
                }
            } finally {
                releaseWakeLock()
                isFetching = false
                inFlight.set(false)
                handler.post {
                    if (isRunning) {
                        val nextCfg = P2PHelper.loadConfig(this)
                        val delayMs = nextCfg.loopSeconds * 1000L
                        nextFetchAtMs = System.currentTimeMillis() + delayMs
                        handler.removeCallbacks(scheduledTickRunnable)
                        handler.postDelayed(scheduledTickRunnable, delayMs)
                    } else {
                        nextFetchAtMs = 0L
                    }
                    sendBroadcastUpdate()
                }
            }
        }
    }

    private fun acquireWakeLock() {
        try {
            wakeLock?.let {
                if (!it.isHeld) {
                    it.acquire(60_000L)
                }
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
        isFetching = false
        nextFetchAtMs = 0L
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
        isFetching = false
        nextFetchAtMs = 0L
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
