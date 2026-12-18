package com.example.p2ptracker

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

data class PayOption(val label: String, val apiCodes: List<String>, val keywords: List<String>)

class MainActivity : AppCompatActivity() {

    private val payCatalog = listOf(
        PayOption("Banco de Venezuela", listOf("BancoVenezuela", "Banco de Venezuela"), listOf("venezuela", "bdv", "banco de venezuela")),
        PayOption("Pago Móvil", listOf("PagoMovil", "SpecificBank", "PagoMovilBanPlus"), listOf("pago movil", "pagomovil", "mobile payment")),
        PayOption("Banesco", listOf("Banesco"), listOf("banesco")),
        PayOption("Mercantil", listOf("Mercantil"), listOf("mercantil")),
        PayOption("Provincial", listOf("Provincial", "BBVAProvincial"), listOf("provincial")),
        PayOption("BNC", listOf("BNC", "BancoNacionalDeCredito"), listOf("bnc", "nacional de credito")),
        PayOption("Bancamiga", listOf("Bancamiga"), listOf("bancamiga")),
        PayOption("Banco del Tesoro", listOf("BancoDelTesoro"), listOf("tesoro")),
        PayOption("Banco Exterior", listOf("BancoExterior"), listOf("exterior")),
        PayOption("Zelle", listOf("Zelle"), listOf("zelle")),
        PayOption("Zinli", listOf("Zinli"), listOf("zinli")),
        PayOption("PayPal", listOf("PayPal"), listOf("paypal")),
        PayOption("AirTM", listOf("AirTM"), listOf("airtm")),
        PayOption("Reserve", listOf("Reserve"), listOf("reserve"))
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("p2p_prefs", Context.MODE_PRIVATE) }

    private var tradeType = "SELL"
    private var running = false
    private var lastAlertedPrice: String? = null
    private val selectedPayIndices = LinkedHashSet<Int>()

    private lateinit var rateText: TextView
    private lateinit var infoText: TextView
    private lateinit var statusBadge: TextView
    private lateinit var offersContainer: LinearLayout
    private lateinit var minVesInput: EditText
    private lateinit var targetInput: EditText
    private lateinit var tokenInput: EditText
    private lateinit var chatIdInput: EditText
    private lateinit var soundSwitch: Switch
    private lateinit var onlyChangeSwitch: Switch
    private lateinit var paySummaryBtn: Button
    private lateinit var buyBtn: Button
    private lateinit var sellBtn: Button
    private lateinit var loopBtn: Button

    private val loopRunnable = object : Runnable {
        override fun run() {
            if (!running) return
            fetchP2P()
            handler.postDelayed(this, 30_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        tradeType = prefs.getString("side", "SELL") ?: "SELL"
        val savedPays = prefs.getStringSet("pays", setOf("0")) ?: setOf("0")
        savedPays.mapNotNull { it.toIntOrNull() }.filter { it in payCatalog.indices }.forEach {
            selectedPayIndices.add(it)
        }

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#090C10"))
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 56, 36, 56)
        }

        // Top Header Card
        val headerCard = makeCard("#11161E", "#1F2937")
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "USDT / VES"
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }
        statusBadge = TextView(this).apply {
            text = "LISTO"
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#F0B90B"))
            background = makePill("#1E2430", "#374151")
            setPadding(24, 10, 24, 10)
        }
        topRow.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        topRow.addView(statusBadge)
        headerCard.addView(topRow)

        rateText = TextView(this).apply {
            text = "--"
            textSize = 48f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#F6465D"))
            gravity = Gravity.CENTER
            setPadding(0, 28, 0, 4)
        }
        val unitText = TextView(this).apply {
            text = "VES / USDT"
            textSize = 13f
            setTextColor(Color.parseColor("#9CA3AF"))
            gravity = Gravity.CENTER
        }
        infoText = TextView(this).apply {
            text = "Toca Actualizar para consultar Binance P2P"
            textSize = 13f
            setTextColor(Color.parseColor("#9CA3AF"))
            gravity = Gravity.CENTER
            setPadding(0, 10, 0, 24)
        }
        headerCard.addView(rateText)
        headerCard.addView(unitText)
        headerCard.addView(infoText)

        // BUY / SELL Segmented Buttons
        val toggleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        buyBtn = makeActionBtn("COMPRA (BUY)", "#0ECB81", "#052015")
        sellBtn = makeActionBtn("VENTA (SELL)", "#F6465D", "#FFFFFF")
        buyBtn.setOnClickListener {
            tradeType = "BUY"
            lastAlertedPrice = null
            savePrefs()
            applySideStyle()
            fetchP2P()
        }
        sellBtn.setOnClickListener {
            tradeType = "SELL"
            lastAlertedPrice = null
            savePrefs()
            applySideStyle()
            fetchP2P()
        }
        val buyLp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 12 }
        val sellLp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 12 }
        toggleRow.addView(buyBtn, buyLp)
        toggleRow.addView(sellBtn, sellLp)
        headerCard.addView(toggleRow)

        root.addView(headerCard)
        addGap(root, 20)

        // Filters Card
        val filterCard = makeCard("#11161E", "#1F2937")
        filterCard.addView(makeLabel("FILTROS P2P"))

        minVesInput = makeInput("Monto mínimo en VES (ej. 100000)", prefs.getString("min_ves", "100000") ?: "100000", true)
        filterCard.addView(makeFieldLabel("Monto mínimo (VES)"))
        filterCard.addView(minVesInput)
        addGap(filterCard, 16)

        filterCard.addView(makeFieldLabel("Métodos de pago (selección múltiple)"))
        paySummaryBtn = Button(this).apply {
            textAlignment = View.TEXT_ALIGNMENT_TEXT_START
            setTextColor(Color.WHITE)
            background = makeInputBg()
            setPadding(28, 28, 28, 28)
            setOnClickListener { showMultiPayDialog() }
        }
        updatePaySummaryText()
        filterCard.addView(paySummaryBtn)
        addGap(filterCard, 20)

        val actionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val checkBtn = makeActionBtn("Actualizar", "#1F2937", "#FFFFFF")
        checkBtn.setOnClickListener {
            savePrefs()
            fetchP2P()
        }
        loopBtn = makeActionBtn("Auto 30s", "#F0B90B", "#111827")
        loopBtn.setOnClickListener {
            savePrefs()
            running = !running
            loopBtn.text = if (running) "Detener" else "Auto 30s"
            statusBadge.text = if (running) "EN VIVO" else "PAUSA"
            if (running) handler.post(loopRunnable) else handler.removeCallbacks(loopRunnable)
        }
        actionRow.addView(checkBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 12 })
        actionRow.addView(loopBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 12 })
        filterCard.addView(actionRow)

        root.addView(filterCard)
        addGap(root, 20)

        // Alerts & Telegram Card
        val alertCard = makeCard("#11161E", "#1F2937")
        alertCard.addView(makeLabel("OBJETIVO, SONIDO Y TELEGRAM"))

        targetInput = makeInput("Opcional (ej. 1075.00)", prefs.getString("target", "") ?: "", true)
        alertCard.addView(makeFieldLabel("Precio objetivo (BUY <= / SELL >=)"))
        alertCard.addView(targetInput)
        addGap(alertCard, 12)

        tokenInput = makeInput("123456:ABC-token", prefs.getString("tg_token", "") ?: "", false)
        alertCard.addView(makeFieldLabel("Telegram Bot Token"))
        alertCard.addView(tokenInput)
        addGap(alertCard, 12)

        chatIdInput = makeInput("Tu Chat ID", prefs.getString("tg_chat", "") ?: "", false)
        alertCard.addView(makeFieldLabel("Telegram Chat ID"))
        alertCard.addView(chatIdInput)
        addGap(alertCard, 12)

        soundSwitch = Switch(this).apply {
            text = "Sonido y vibración al cumplir objetivo"
            setTextColor(Color.parseColor("#E5E7EB"))
            isChecked = prefs.getBoolean("sound", true)
        }
        onlyChangeSwitch = Switch(this).apply {
            text = "Avisar solo si cambia el mejor precio"
            setTextColor(Color.parseColor("#E5E7EB"))
            isChecked = prefs.getBoolean("only_change", true)
        }
        alertCard.addView(soundSwitch)
        alertCard.addView(onlyChangeSwitch)
        addGap(alertCard, 14)

        val testRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val testSoundBtn = makeActionBtn("Probar alerta", "#1F2937", "#F0B90B")
        testSoundBtn.setOnClickListener { triggerSoundAndVibration() }
        val testTgBtn = makeActionBtn("Probar Telegram", "#1D4ED8", "#FFFFFF")
        testTgBtn.setOnClickListener {
            savePrefs()
            sendTelegramAsync("Prueba nativa USDT/VES Tracker activa.")
        }
        testRow.addView(testSoundBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 12 })
        testRow.addView(testTgBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 12 })
        alertCard.addView(testRow)

        root.addView(alertCard)
        addGap(root, 20)

        // Offers Card
        val offersCard = makeCard("#11161E", "#1F2937")
        offersCard.addView(makeLabel("MEJORES OFERTAS"))
        offersContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        offersCard.addView(offersContainer)
        root.addView(offersCard)

        scroll.addView(root)
        setContentView(scroll)

        applySideStyle()
        fetchP2P()
    }

    private fun showMultiPayDialog() {
        val labels = payCatalog.map { it.label }.toTypedArray()
        val checked = BooleanArray(payCatalog.size) { selectedPayIndices.contains(it) }

        AlertDialog.Builder(this)
            .setTitle("Métodos de pago (vacío = todos)")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                if (isChecked) selectedPayIndices.add(which) else selectedPayIndices.remove(which)
            }
            .setNegativeButton("Limpiar") { _, _ ->
                selectedPayIndices.clear()
                updatePaySummaryText()
                savePrefs()
                fetchP2P()
            }
            .setPositiveButton("Aplicar") { _, _ ->
                updatePaySummaryText()
                savePrefs()
                fetchP2P()
            }
            .show()
    }

    private fun updatePaySummaryText() {
        if (selectedPayIndices.isEmpty()) {
            paySummaryBtn.text = "Todos los métodos (toca para elegir)"
        } else {
            val names = selectedPayIndices.sorted().map { payCatalog[it].label }
            paySummaryBtn.text = names.joinToString(", ")
        }
    }

    private fun applySideStyle() {
        val isBuy = tradeType == "BUY"
        rateText.setTextColor(Color.parseColor(if (isBuy) "#0ECB81" else "#F6465D"))
        buyBtn.alpha = if (isBuy) 1f else 0.45f
        sellBtn.alpha = if (!isBuy) 1f else 0.45f
    }

    private fun savePrefs() {
        prefs.edit()
            .putString("side", tradeType)
            .putStringSet("pays", selectedPayIndices.map { it.toString() }.toSet())
            .putString("min_ves", minVesInput.text.toString().trim())
            .putString("target", targetInput.text.toString().trim())
            .putString("tg_token", tokenInput.text.toString().trim())
            .putString("tg_chat", chatIdInput.text.toString().trim())
            .putBoolean("sound", soundSwitch.isChecked)
            .putBoolean("only_change", onlyChangeSwitch.isChecked)
            .apply()
    }

    private fun fetchP2P() {
        val minAmount = minVesInput.text.toString().trim().toDoubleOrNull() ?: 0.0
        val chosenOptions = selectedPayIndices.sorted().map { payCatalog[it] }
        val payCodes = JSONArray().apply {
            chosenOptions.flatMap { it.apiCodes }.distinct().forEach { put(it) }
        }

        val payload = JSONObject().apply {
            put("fiat", "VES")
            put("asset", "USDT")
            put("tradeType", tradeType)
            put("page", 1)
            put("rows", 20)
            put("payTypes", payCodes)
            put("publisherType", JSONObject.NULL)
            if (minAmount > 0.0) put("transAmount", minAmount)
        }

        statusBadge.text = "BUSCANDO"

        Thread {
            try {
                var ads = queryBinance(payload)

                // Respaldo: si el filtro estricto devuelve vacío con métodos seleccionados, reintenta sin payTypes y filtra por nombre
                if (ads.length() == 0 && chosenOptions.isNotEmpty()) {
                    val fallbackPayload = JSONObject(payload.toString()).apply {
                        put("payTypes", JSONArray())
                    }
                    val allAds = queryBinance(fallbackPayload)
                    val needles = chosenOptions.flatMap { it.keywords }.map { it.lowercase(Locale.ROOT) }
                    val matched = JSONArray()
                    for (i in 0 until allAds.length()) {
                        val row = allAds.getJSONObject(i)
                        val methods = row.getJSONObject("adv").optJSONArray("tradeMethods") ?: JSONArray()
                        val joined = buildString {
                            for (m in 0 until methods.length()) {
                                val obj = methods.getJSONObject(m)
                                append(obj.optString("tradeMethodName")).append(" ")
                                append(obj.optString("tradeShortName")).append(" ")
                                append(obj.optString("identifier")).append(" ")
                            }
                        }.lowercase(Locale.ROOT)
                        if (needles.any { joined.contains(it) }) {
                            matched.put(row)
                        }
                    }
                    ads = matched
                }

                runOnUiThread { renderAds(ads, chosenOptions.map { it.label }) }
            } catch (e: Exception) {
                runOnUiThread {
                    statusBadge.text = "ERROR"
                    infoText.text = "Error: ${e.message}"
                }
            }
        }.start()
    }

    private fun queryBinance(payload: JSONObject): JSONArray {
        val req = Request.Builder()
            .url("https://p2p.binance.com/bapi/c2c/v2/friendly/c2c/adv/search")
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

    private fun renderAds(ads: JSONArray, filterLabels: List<String>) {
        offersContainer.removeAllViews()
        statusBadge.text = if (running) "EN VIVO" else "OK"

        if (ads.length() == 0) {
            rateText.text = "--"
            infoText.text = "Sin ofertas para ${if (filterLabels.isEmpty()) "Todos" else filterLabels.joinToString(", ")}"
            return
        }

        val top = ads.getJSONObject(0)
        val topAdv = top.getJSONObject("adv")
        val topPriceStr = topAdv.getString("price")
        val topPrice = topPriceStr.toDoubleOrNull() ?: 0.0
        val topMerchant = top.getJSONObject("advertiser").getString("nickName")

        rateText.text = topPriceStr
        infoText.text = "$topMerchant • $tradeType • ${if (filterLabels.isEmpty()) "Todos" else filterLabels.joinToString(", ")}"

        val limitCount = minOf(ads.length(), 5)
        for (i in 0 until limitCount) {
            val row = ads.getJSONObject(i)
            val adv = row.getJSONObject("adv")
            val merchant = row.getJSONObject("advertiser").getString("nickName")
            val price = adv.getString("price")
            val minAmt = adv.getString("minSingleTransAmount")
            val maxAmt = adv.getString("maxSingleTransAmount")
            val methodsArr = adv.optJSONArray("tradeMethods") ?: JSONArray()
            val methods = (0 until methodsArr.length()).map { idx ->
                val m = methodsArr.getJSONObject(idx)
                m.optString("tradeShortName").ifBlank { m.optString("tradeMethodName") }
            }.filter { it.isNotBlank() }.distinct().joinToString(" • ")

            val card = makeCard("#0D1117", "#1F2937").apply {
                setPadding(24, 18, 24, 18)
            }
            card.addView(TextView(this).apply {
                text = "${i + 1}. $price VES  —  $merchant"
                textSize = 15f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.WHITE)
            })
            card.addView(TextView(this).apply {
                text = "Límite: $minAmt – $maxAmt VES"
                textSize = 12f
                setTextColor(Color.parseColor("#9CA3AF"))
            })
            if (methods.isNotBlank()) {
                card.addView(TextView(this).apply {
                    text = methods
                    textSize = 12f
                    setTextColor(Color.parseColor("#38BDF8"))
                })
            }
            offersContainer.addView(card)
            if (i < limitCount - 1) addGap(offersContainer, 10)
        }

        val target = targetInput.text.toString().trim().toDoubleOrNull()
        val hitsTarget = target == null || (if (tradeType == "BUY") topPrice <= target else topPrice >= target)
        val priceChanged = !onlyChangeSwitch.isChecked || topPriceStr != lastAlertedPrice

        if (hitsTarget && priceChanged && topPrice > 0.0) {
            if (soundSwitch.isChecked) triggerSoundAndVibration()
            val targetNote = if (target != null) "\nObjetivo: ${if (tradeType == "BUY") "<=" else ">="} $target VES" else ""
            sendTelegramAsync(
                "Binance P2P USDT/VES ($tradeType)\nPrecio: $topPriceStr VES$targetNote\nComerciante: $topMerchant\nMétodos: ${if (filterLabels.isEmpty()) "Todos" else filterLabels.joinToString(", ")}"
            )
            lastAlertedPrice = topPriceStr
        }
    }

    private fun triggerSoundAndVibration() {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 350)
            handler.postDelayed({ tg.release() }, 500)
        } catch (_: Exception) {
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 220, 120, 220), -1))
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 220, 120, 220), -1))
                } else {
                    @Suppress("DEPRECATION")
                    v.vibrate(longArrayOf(0, 220, 120, 220), -1)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun sendTelegramAsync(message: String) {
        val token = tokenInput.text.toString().trim()
        val chatId = chatIdInput.text.toString().trim()
        if (token.isEmpty() || chatId.isEmpty()) return

        Thread {
            try {
                val body = JSONObject().apply {
                    put("chat_id", chatId)
                    put("text", message)
                }.toString().toRequestBody("application/json".toMediaType())

                val req = Request.Builder()
                    .url("https://api.telegram.org/bot$token/sendMessage")
                    .post(body)
                    .build()
                client.newCall(req).execute().close()
            } catch (_: Exception) {
            }
        }.start()
    }

    private fun makeCard(bgHex: String, strokeHex: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(28, 28, 28, 28)
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 36f
            setColor(Color.parseColor(bgHex))
            setStroke(2, Color.parseColor(strokeHex))
        }
    }

    private fun makePill(bgHex: String, strokeHex: String): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 999f
        setColor(Color.parseColor(bgHex))
        setStroke(2, Color.parseColor(strokeHex))
    }

    private fun makeInputBg(): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 24f
        setColor(Color.parseColor("#0B0E14"))
        setStroke(2, Color.parseColor("#2A3446"))
    }

    private fun makeLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 12f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(Color.parseColor("#9CA3AF"))
        setPadding(0, 0, 0, 14)
    }

    private fun makeFieldLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(Color.parseColor("#D1D5DB"))
        setPadding(0, 0, 0, 8)
    }

    private fun makeInput(hintText: String, value: String, decimal: Boolean): EditText = EditText(this).apply {
        hint = hintText
        setText(value)
        setTextColor(Color.WHITE)
        setHintTextColor(Color.parseColor("#6B7280"))
        background = makeInputBg()
        setPadding(28, 24, 28, 24)
        inputType = if (decimal) {
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        } else {
            InputType.TYPE_CLASS_TEXT
        }
    }

    private fun makeActionBtn(label: String, bgHex: String, textHex: String): Button = Button(this).apply {
        text = label
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(Color.parseColor(textHex))
        backgroundTintList = ColorStateList.valueOf(Color.parseColor(bgHex))
        setPadding(20, 24, 20, 24)
    }

    private fun addGap(parent: LinearLayout, dp: Int) {
        parent.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp * 2)
        })
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(loopRunnable)
        super.onDestroy()
    }
}
