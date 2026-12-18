package com.example.p2ptracker

import android.Manifest
import android.app.Dialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray

class MainActivity : AppCompatActivity() {

    private lateinit var rateText: TextView
    private lateinit var infoText: TextView
    private lateinit var statusBadge: TextView
    private lateinit var configSummaryText: TextView
    private lateinit var offersContainer: LinearLayout
    private lateinit var offersTitleText: TextView
    private lateinit var minVesInput: EditText
    private lateinit var paySummaryBtn: Button
    private lateinit var buyBtn: Button
    private lateinit var sellBtn: Button
    private lateinit var checkBtn: Button
    private lateinit var loopBtn: Button

    private var tradeType = "SELL"
    private var selectedPayIndices = LinkedHashSet<Int>()
    private var manualFetching = false

    private val updateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            syncServiceState()
            renderLastState()
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Toast.makeText(
                this,
                "Permiso de notificación denegado: el servicio correrá sin notificación visible.",
                Toast.LENGTH_LONG
            ).show()
        }
        startMonitorService()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val cfg = P2PHelper.loadConfig(this)
        tradeType = cfg.tradeType
        selectedPayIndices = LinkedHashSet(cfg.payIndices)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#090C10"))
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16.dp(), 22.dp(), 16.dp(), 24.dp())
        }

        // Top Bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 14.dp())
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        titleCol.addView(TextView(this).apply {
            text = "USDT / VES"
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        titleCol.addView(TextView(this).apply {
            text = "Binance P2P Directo"
            textSize = 12f
            setTextColor(Color.parseColor("#9CA3AF"))
        })

        statusBadge = TextView(this).apply {
            text = "LISTO"
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#F0B90B"))
            background = makePill("#1E2430", "#374151")
            setPadding(12.dp(), 6.dp(), 12.dp(), 6.dp())
        }

        val settingsBtn = Button(this).apply {
            text = "⚙ Ajustes"
            textSize = 12f
            isAllCaps = false
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = makePill("#1B222E", "#374151")
            setPadding(12.dp(), 6.dp(), 12.dp(), 6.dp())
            minHeight = 0
            minimumHeight = 0
            setOnClickListener { showSettingsDialog() }
        }

        topBar.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        topBar.addView(statusBadge, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            rightMargin = 8.dp()
        })
        topBar.addView(settingsBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(topBar)

        // Price Hero Card
        val heroCard = makeCard("#11161E", "#1F2937")
        rateText = TextView(this).apply {
            text = "--"
            textSize = 46f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#F6465D"))
            gravity = Gravity.CENTER
            setPadding(0, 6.dp(), 0, 2.dp())
        }
        val unitText = TextView(this).apply {
            text = "VES / USDT"
            textSize = 12f
            setTextColor(Color.parseColor("#9CA3AF"))
            gravity = Gravity.CENTER
        }
        infoText = TextView(this).apply {
            text = "Toca Actualizar o Iniciar para consultar Binance P2P"
            textSize = 12.5f
            setTextColor(Color.parseColor("#9CA3AF"))
            gravity = Gravity.CENTER
            setPadding(0, 8.dp(), 0, 16.dp())
        }

        val sideRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buyBtn = makeActionBtn("COMPRA (BUY)", "#0ECB81", "#052015")
        sellBtn = makeActionBtn("VENTA (SELL)", "#F6465D", "#FFFFFF")
        buyBtn.setOnClickListener { switchSide("BUY") }
        sellBtn.setOnClickListener { switchSide("SELL") }
        sideRow.addView(buyBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 6.dp() })
        sideRow.addView(sellBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 6.dp() })

        heroCard.addView(rateText)
        heroCard.addView(unitText)
        heroCard.addView(infoText)
        heroCard.addView(sideRow)
        root.addView(heroCard)
        addGap(root, 12)

        // Quick Filters Card
        val filterCard = makeCard("#11161E", "#1F2937")
        filterCard.addView(makeSectionLabel("FILTROS P2P"))

        filterCard.addView(makeFieldLabel("Monto mínimo (VES)"))
        minVesInput = makeInput("Ej. 100000", cfg.minVes, decimal = true)
        filterCard.addView(minVesInput)
        addGap(filterCard, 10)

        filterCard.addView(makeFieldLabel("Métodos de pago (basta con cumplir uno — OR)"))
        paySummaryBtn = Button(this).apply {
            isAllCaps = false
            textAlignment = View.TEXT_ALIGNMENT_TEXT_START
            setTextColor(Color.WHITE)
            textSize = 13.5f
            background = makeInputBg()
            setPadding(14.dp(), 12.dp(), 14.dp(), 12.dp())
            setOnClickListener { showMultiPayDialog() }
        }
        updatePaySummaryText()
        filterCard.addView(paySummaryBtn)
        addGap(filterCard, 10)

        configSummaryText = TextView(this).apply {
            textSize = 11.5f
            setTextColor(Color.parseColor("#F0B90B"))
            background = makePill("#191D24", "#2E3748")
            setPadding(12.dp(), 8.dp(), 12.dp(), 8.dp())
            setOnClickListener { showSettingsDialog() }
        }
        filterCard.addView(configSummaryText)
        addGap(filterCard, 12)

        val actionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        checkBtn = makeActionBtn("Actualizar", "#1F2937", "#FFFFFF")
        checkBtn.setOnClickListener { onCheckNowClicked() }
        loopBtn = makeActionBtn("Iniciar", "#F0B90B", "#111827")
        loopBtn.setOnClickListener { onToggleServiceClicked() }
        actionRow.addView(checkBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 6.dp() })
        actionRow.addView(loopBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 6.dp() })
        filterCard.addView(actionRow)

        root.addView(filterCard)
        addGap(root, 12)

        // Offers Card
        val offersCard = makeCard("#11161E", "#1F2937")
        offersTitleText = makeSectionLabel("MEJORES OFERTAS")
        offersCard.addView(offersTitleText)
        offersContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        offersCard.addView(offersContainer)
        root.addView(offersCard)

        scroll.addView(root)
        setContentView(scroll)

        applySideStyle()
        updateConfigSummary()
        syncServiceState()
        renderLastState()

        if (!P2PMonitorService.isRunning && P2PHelper.loadLastState(this).topPriceStr.isBlank()) {
            runManualFetch()
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(P2PMonitorService.BROADCAST_UPDATE)
        ContextCompat.registerReceiver(this, updateReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        syncServiceState()
        updateConfigSummary()
        renderLastState()
    }

    override fun onStop() {
        try {
            unregisterReceiver(updateReceiver)
        } catch (_: Exception) {
        }
        super.onStop()
    }

    private fun switchSide(newSide: String) {
        tradeType = newSide
        saveQuickFilters()
        applySideStyle()
        reloadServiceOrFetch()
    }

    private fun saveQuickFilters(): P2PConfig {
        val current = P2PHelper.loadConfig(this)
        val updated = current.copy(
            tradeType = tradeType,
            minVes = minVesInput.text.toString().trim(),
            payIndices = LinkedHashSet(selectedPayIndices)
        )
        P2PHelper.saveConfig(this, updated, resetAlertIfFilterChanged = true)
        return updated
    }

    private fun reloadServiceOrFetch() {
        if (P2PMonitorService.isRunning) {
            val intent = Intent(this, P2PMonitorService::class.java).apply {
                action = P2PMonitorService.ACTION_RELOAD
            }
            startService(intent)
            statusBadge.text = "BUSCANDO"
        } else {
            runManualFetch()
        }
    }

    private fun onCheckNowClicked() {
        saveQuickFilters()
        if (P2PMonitorService.isRunning) {
            val intent = Intent(this, P2PMonitorService::class.java).apply {
                action = P2PMonitorService.ACTION_CHECK_NOW
            }
            startService(intent)
            statusBadge.text = "BUSCANDO"
        } else {
            runManualFetch()
        }
    }

    private fun runManualFetch() {
        if (manualFetching) return
        manualFetching = true
        val cfg = saveQuickFilters()
        statusBadge.text = "BUSCANDO"
        checkBtn.isEnabled = false

        Thread {
            try {
                P2PHelper.performFetchAndProcess(this, cfg, allowAlert = true)
            } finally {
                runOnUiThread {
                    manualFetching = false
                    checkBtn.isEnabled = true
                    syncServiceState()
                    renderLastState()
                }
            }
        }.start()
    }

    private fun onToggleServiceClicked() {
        if (P2PMonitorService.isRunning) {
            val stopIntent = Intent(this, P2PMonitorService::class.java).apply {
                action = P2PMonitorService.ACTION_STOP
            }
            startService(stopIntent)
            loopBtn.text = "Iniciar"
            loopBtn.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#F0B90B"))
            loopBtn.setTextColor(Color.parseColor("#111827"))
            statusBadge.text = "PAUSA"
            return
        }

        saveQuickFilters()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            startMonitorService()
        }
    }

    private fun startMonitorService() {
        val startIntent = Intent(this, P2PMonitorService::class.java).apply {
            action = P2PMonitorService.ACTION_START
        }
        ContextCompat.startForegroundService(this, startIntent)
        loopBtn.text = "Detener"
        loopBtn.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#F6465D"))
        loopBtn.setTextColor(Color.WHITE)
        statusBadge.text = "EN VIVO"
    }

    private fun syncServiceState() {
        val running = P2PMonitorService.isRunning
        loopBtn.text = if (running) "Detener" else "Iniciar"
        if (running) {
            loopBtn.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#F6465D"))
            loopBtn.setTextColor(Color.WHITE)
            if (!manualFetching) statusBadge.text = "EN VIVO"
        } else {
            loopBtn.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#F0B90B"))
            loopBtn.setTextColor(Color.parseColor("#111827"))
            if (!manualFetching) statusBadge.text = "LISTO"
        }
    }

    private fun updateConfigSummary() {
        val cfg = P2PHelper.loadConfig(this)
        val objText = if (cfg.target.isBlank()) "Sin límite" else cfg.target
        val tgText = if (cfg.tgEnabled && cfg.tgToken.isNotBlank() && cfg.tgChat.isNotBlank()) "ON" else "OFF"
        val sndText = if (cfg.soundEnabled) "ON" else "OFF"
        val vibText = if (cfg.vibrateEnabled) "ON" else "OFF"
        configSummaryText.text = "Loop: ${cfg.loopSeconds}s  •  Obj: $objText  •  TG: $tgText  •  Sonido: $sndText  •  Vib: $vibText  (toca para editar)"
    }

    private fun showMultiPayDialog() {
        val labels = P2PHelper.payCatalog.map { it.label }.toTypedArray()
        val tempSelected = LinkedHashSet(selectedPayIndices)
        val checked = BooleanArray(labels.size) { tempSelected.contains(it) }

        AlertDialog.Builder(this)
            .setTitle("Métodos de pago (OR: al menos uno)")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                if (isChecked) tempSelected.add(which) else tempSelected.remove(which)
            }
            .setNeutralButton("Todos / Limpiar") { _, _ ->
                selectedPayIndices.clear()
                updatePaySummaryText()
                saveQuickFilters()
                reloadServiceOrFetch()
            }
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Aplicar") { _, _ ->
                selectedPayIndices = tempSelected
                updatePaySummaryText()
                saveQuickFilters()
                reloadServiceOrFetch()
            }
            .show()
    }

    private fun updatePaySummaryText() {
        paySummaryBtn.text = if (selectedPayIndices.isEmpty()) {
            "Todos los métodos (toca para elegir)"
        } else {
            val names = P2PHelper.selectedLabels(selectedPayIndices)
            names.joinToString("  |  ")
        }
    }

    private fun applySideStyle() {
        val isBuy = tradeType == "BUY"
        rateText.setTextColor(Color.parseColor(if (isBuy) "#0ECB81" else "#F6465D"))
        buyBtn.alpha = if (isBuy) 1f else 0.4f
        sellBtn.alpha = if (!isBuy) 1f else 0.4f
    }

    private fun renderLastState() {
        val state = P2PHelper.loadLastState(this)
        val ads = try {
            JSONArray(state.adsJson)
        } catch (_: Exception) {
            JSONArray()
        }

        offersContainer.removeAllViews()

        if (state.error.isNotBlank()) {
            statusBadge.text = "ERROR"
            infoText.text = "Error: ${state.error} (${state.timestamp})"
        } else if (ads.length() == 0) {
            rateText.text = "--"
            infoText.text = if (state.timestamp.isBlank()) {
                "Toca Actualizar o Iniciar para consultar Binance P2P"
            } else {
                "Sin ofertas para ${state.filterSummary} • ${state.timestamp}"
            }
        } else {
            rateText.text = state.topPriceStr.ifBlank { "--" }
            infoText.text = "${state.topMerchant} • $tradeType • ${state.filterSummary} • ${state.timestamp}"
        }

        offersTitleText.text = if (ads.length() > 0) "MEJORES OFERTAS (TOP ${ads.length()})" else "MEJORES OFERTAS"

        for (i in 0 until ads.length()) {
            val row = ads.optJSONObject(i) ?: continue
            val adv = row.optJSONObject("adv") ?: continue
            val merchant = row.optJSONObject("advertiser")?.optString("nickName") ?: "—"
            val price = adv.optString("price")
            val minAmt = adv.optString("minSingleTransAmount")
            val maxAmt = adv.optString("maxSingleTransAmount")
            val methodsArr = adv.optJSONArray("tradeMethods") ?: JSONArray()
            val methods = (0 until methodsArr.length()).mapNotNull { idx ->
                val m = methodsArr.optJSONObject(idx) ?: return@mapNotNull null
                m.optString("tradeShortName").ifBlank { m.optString("tradeMethodName") }.ifBlank { null }
            }.distinct().joinToString(" • ")

            val card = makeCard("#0D1117", "#1F2937").apply {
                setPadding(12.dp(), 10.dp(), 12.dp(), 10.dp())
            }
            card.addView(TextView(this).apply {
                text = "${i + 1}. $price VES  —  $merchant"
                textSize = 14.5f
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
                    textSize = 11.5f
                    setTextColor(Color.parseColor("#38BDF8"))
                })
            }
            offersContainer.addView(card)
            if (i < ads.length() - 1) addGap(offersContainer, 8)
        }
    }

    private fun showSettingsDialog() {
        val cfg = P2PHelper.loadConfig(this)

        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val card = makeCard("#11161E", "#2A3446").apply {
            setPadding(16.dp(), 16.dp(), 16.dp(), 16.dp())
        }

        val header = TextView(this).apply {
            text = "⚙  Ajustes"
            textSize = 19f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, 12.dp())
        }
        card.addView(header)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        // --- Sección Monitoreo y Loop ---
        body.addView(makeSectionLabel("MONITOREO Y LOOP"))

        body.addView(makeFieldLabel("Tiempo del loop (segundos, mínimo 5)"))
        val loopInput = makeInput("Ej. 30", cfg.loopSeconds.toString(), decimal = false)
        body.addView(loopInput)
        addGap(body, 6)

        val quickRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(10, 15, 30, 60, 120).forEachIndexed { idx, secs ->
            val chip = Button(this).apply {
                text = "${secs}s"
                textSize = 11.5f
                isAllCaps = false
                setTextColor(Color.parseColor("#F0B90B"))
                background = makePill("#1A212D", "#2E3A4F")
                minHeight = 0
                minimumHeight = 0
                setPadding(6.dp(), 6.dp(), 6.dp(), 6.dp())
                setOnClickListener { loopInput.setText(secs.toString()) }
            }
            quickRow.addView(
                chip,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) leftMargin = 4.dp()
                }
            )
        }
        body.addView(quickRow)
        addGap(body, 10)

        body.addView(makeFieldLabel("Precio objetivo opcional (BUY <= / SELL >=)"))
        val targetInput = makeInput("Ej. 1075.00 (vacío = siempre)", cfg.target, decimal = true)
        body.addView(targetInput)
        addGap(body, 6)

        val wakeLockSwitch = makeSwitch("Mantener CPU activa en 2do plano (WakeLock)", cfg.wakeLockEnabled)
        body.addView(wakeLockSwitch)
        addGap(body, 14)

        // --- Sección Telegram ---
        body.addView(makeSectionLabel("ALERTAS DE TELEGRAM"))

        val tgEnabledSwitch = makeSwitch("Activar envío a Telegram", cfg.tgEnabled)
        body.addView(tgEnabledSwitch)
        addGap(body, 6)

        body.addView(makeFieldLabel("Bot Token"))
        val tokenInput = makeInput("123456:ABC-token", cfg.tgToken, decimal = false)
        body.addView(tokenInput)
        addGap(body, 8)

        body.addView(makeFieldLabel("Chat ID"))
        val chatInput = makeInput("Tu Chat ID o grupo", cfg.tgChat, decimal = false)
        body.addView(chatInput)
        addGap(body, 8)

        val tgOnlyChangeSwitch = makeSwitch("Avisar solo si cambia el mejor precio", cfg.tgOnlyChange)
        body.addView(tgOnlyChangeSwitch)

        val tgIncludeDetailsSwitch = makeSwitch("Incluir límites y métodos en el mensaje", cfg.tgIncludeDetails)
        body.addView(tgIncludeDetailsSwitch)
        addGap(body, 6)

        body.addView(makeFieldLabel("Cantidad de ofertas en Telegram"))
        val tgTopIdx = when (cfg.tgTopCount) {
            3 -> 1
            5 -> 2
            else -> 0
        }
        val tgTopSpinner = makeDarkSpinner(P2PHelper.tgTopLabels, tgTopIdx)
        body.addView(tgTopSpinner)
        addGap(body, 8)

        val tgTestStatus = TextView(this).apply {
            text = ""
            textSize = 12f
            setTextColor(Color.parseColor("#9CA3AF"))
            setPadding(0, 4.dp(), 0, 0)
        }
        val tgTestBtn = makeActionBtn("Probar Telegram", "#1D4ED8", "#FFFFFF")
        tgTestBtn.setOnClickListener {
            tgTestBtn.isEnabled = false
            tgTestStatus.setTextColor(Color.parseColor("#F0B90B"))
            tgTestStatus.text = "Probando conexión..."
            val tk = tokenInput.text.toString().trim()
            val ch = chatInput.text.toString().trim()
            Thread {
                val (ok, detail) = P2PHelper.sendTelegram(tk, ch, "Prueba desde USDT/VES Tracker nativa.")
                runOnUiThread {
                    tgTestBtn.isEnabled = true
                    tgTestStatus.setTextColor(Color.parseColor(if (ok) "#0ECB81" else "#F6465D"))
                    tgTestStatus.text = detail
                }
            }.start()
        }
        body.addView(tgTestBtn)
        body.addView(tgTestStatus)
        addGap(body, 14)

        // --- Sección Sonido y Vibración ---
        body.addView(makeSectionLabel("SONIDO Y VIBRACIÓN"))

        val soundSwitch = makeSwitch("Sonido de alerta", cfg.soundEnabled)
        body.addView(soundSwitch)
        addGap(body, 6)

        body.addView(makeFieldLabel("Tono de alerta"))
        val toneSpinner = makeDarkSpinner(P2PHelper.toneLabels, cfg.soundTone)
        body.addView(toneSpinner)
        addGap(body, 8)

        val volLabel = makeFieldLabel("Volumen: ${cfg.soundVolume}%")
        body.addView(volLabel)
        val volSeekBar = SeekBar(this).apply {
            max = 90
            progress = (cfg.soundVolume - 10).coerceIn(0, 90)
            progressTintList = ColorStateList.valueOf(Color.parseColor("#F0B90B"))
            thumbTintList = ColorStateList.valueOf(Color.parseColor("#F0B90B"))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    volLabel.text = "Volumen: ${value + 10}%"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        body.addView(volSeekBar)
        addGap(body, 6)

        val alarmStreamSwitch = makeSwitch("Usar canal de Alarma (suena en silencio)", cfg.soundUseAlarmStream)
        body.addView(alarmStreamSwitch)
        addGap(body, 6)

        val vibSwitch = makeSwitch("Vibración de alerta", cfg.vibrateEnabled)
        body.addView(vibSwitch)
        addGap(body, 6)

        body.addView(makeFieldLabel("Patrón de vibración"))
        val vibSpinner = makeDarkSpinner(P2PHelper.vibrateLabels, cfg.vibratePattern)
        body.addView(vibSpinner)
        addGap(body, 10)

        val testAlertBtn = makeActionBtn("Probar sonido y vibración", "#1F2937", "#F0B90B")
        testAlertBtn.setOnClickListener {
            val previewCfg = cfg.copy(
                soundEnabled = soundSwitch.isChecked,
                soundTone = toneSpinner.selectedItemPosition,
                soundVolume = volSeekBar.progress + 10,
                soundUseAlarmStream = alarmStreamSwitch.isChecked,
                vibrateEnabled = vibSwitch.isChecked,
                vibratePattern = vibSpinner.selectedItemPosition
            )
            P2PHelper.triggerSoundAndVibration(this, previewCfg)
        }
        body.addView(testAlertBtn)
        addGap(body, 8)

        scroll.addView(body)
        card.addView(scroll)

        // Bottom Buttons
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 12.dp(), 0, 0)
        }
        val cancelBtn = makeActionBtn("Cancelar", "#1F2937", "#D1D5DB")
        cancelBtn.setOnClickListener { dialog.dismiss() }

        val saveBtn = makeActionBtn("Guardar", "#F0B90B", "#111827")
        saveBtn.setOnClickListener {
            val parsedLoop = loopInput.text.toString().trim().toIntOrNull()
            if (parsedLoop == null || parsedLoop < 5 || parsedLoop > 3600) {
                Toast.makeText(this, "Ingresa un intervalo válido entre 5 y 3600 segundos.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val selectedTopCount = when (tgTopSpinner.selectedItemPosition) {
                1 -> 3
                2 -> 5
                else -> 1
            }
            val updated = P2PConfig(
                tradeType = tradeType,
                minVes = minVesInput.text.toString().trim(),
                payIndices = LinkedHashSet(selectedPayIndices),
                loopSeconds = parsedLoop,
                target = targetInput.text.toString().trim(),
                wakeLockEnabled = wakeLockSwitch.isChecked,
                tgEnabled = tgEnabledSwitch.isChecked,
                tgToken = tokenInput.text.toString().trim(),
                tgChat = chatInput.text.toString().trim(),
                tgOnlyChange = tgOnlyChangeSwitch.isChecked,
                tgTopCount = selectedTopCount,
                tgIncludeDetails = tgIncludeDetailsSwitch.isChecked,
                soundEnabled = soundSwitch.isChecked,
                soundTone = toneSpinner.selectedItemPosition,
                soundVolume = volSeekBar.progress + 10,
                soundUseAlarmStream = alarmStreamSwitch.isChecked,
                vibrateEnabled = vibSwitch.isChecked,
                vibratePattern = vibSpinner.selectedItemPosition
            )
            P2PHelper.saveConfig(this, updated, resetAlertIfFilterChanged = true)
            updateConfigSummary()
            if (P2PMonitorService.isRunning) {
                val reload = Intent(this, P2PMonitorService::class.java).apply {
                    action = P2PMonitorService.ACTION_RELOAD
                }
                startService(reload)
            }
            Toast.makeText(this, "Ajustes guardados (loop: ${parsedLoop}s).", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }

        footer.addView(cancelBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 6.dp() })
        footer.addView(saveBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 6.dp() })
        card.addView(footer)

        dialog.setContentView(card)
        val width = (resources.displayMetrics.widthPixels * 0.94).toInt()
        val maxHeight = (resources.displayMetrics.heightPixels * 0.88).toInt()
        dialog.window?.setLayout(width, maxHeight)
        dialog.show()
    }

    private fun Int.dp(): Int = (this * resources.displayMetrics.density).toInt()

    private fun makeCard(bgHex: String, strokeHex: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(14.dp(), 14.dp(), 14.dp(), 14.dp())
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 18.dp().toFloat()
            setColor(Color.parseColor(bgHex))
            setStroke(1.dp().coerceAtLeast(1), Color.parseColor(strokeHex))
        }
    }

    private fun makePill(bgHex: String, strokeHex: String): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 999f
        setColor(Color.parseColor(bgHex))
        setStroke(1.dp().coerceAtLeast(1), Color.parseColor(strokeHex))
    }

    private fun makeInputBg(): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 12.dp().toFloat()
        setColor(Color.parseColor("#0B0E14"))
        setStroke(1.dp().coerceAtLeast(1), Color.parseColor("#2A3446"))
    }

    private fun makeSectionLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 11.5f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(Color.parseColor("#9CA3AF"))
        setPadding(0, 0, 0, 8.dp())
    }

    private fun makeFieldLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 12.5f
        setTextColor(Color.parseColor("#D1D5DB"))
        setPadding(0, 0, 0, 4.dp())
    }

    private fun makeInput(hintText: String, value: String, decimal: Boolean): EditText = EditText(this).apply {
        hint = hintText
        setText(value)
        textSize = 14f
        setTextColor(Color.WHITE)
        setHintTextColor(Color.parseColor("#6B7280"))
        background = makeInputBg()
        setPadding(12.dp(), 11.dp(), 12.dp(), 11.dp())
        inputType = if (decimal) {
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        } else {
            InputType.TYPE_CLASS_TEXT
        }
    }

    private fun makeActionBtn(label: String, bgHex: String, textHex: String): Button = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 13.5f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(Color.parseColor(textHex))
        backgroundTintList = ColorStateList.valueOf(Color.parseColor(bgHex))
        setPadding(10.dp(), 11.dp(), 10.dp(), 11.dp())
    }

    private fun makeSwitch(label: String, checked: Boolean): SwitchCompat {
        val states = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf(-android.R.attr.state_checked)
        )
        return SwitchCompat(this).apply {
            text = label
            isChecked = checked
            setTextColor(Color.parseColor("#E5E7EB"))
            textSize = 13f
            setPadding(0, 5.dp(), 0, 5.dp())
            thumbTintList = ColorStateList(
                states,
                intArrayOf(Color.parseColor("#F0B90B"), Color.parseColor("#9CA3AF"))
            )
            trackTintList = ColorStateList(
                states,
                intArrayOf(Color.parseColor("#5C4A10"), Color.parseColor("#2A3446"))
            )
        }
    }

    private fun makeDarkSpinner(items: Array<String>, selectedIndex: Int): Spinner {
        val adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(position, convertView, parent) as TextView
                v.setTextColor(Color.WHITE)
                v.textSize = 13.5f
                v.setPadding(12.dp(), 11.dp(), 12.dp(), 11.dp())
                v.setCompoundDrawablesWithIntrinsicBounds(0, 0, android.R.drawable.arrow_down_float, 0)
                return v
            }

            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getDropDownView(position, convertView, parent) as TextView
                v.setTextColor(Color.WHITE)
                v.setBackgroundColor(Color.parseColor("#18202C"))
                v.textSize = 13.5f
                v.setPadding(12.dp(), 12.dp(), 12.dp(), 12.dp())
                return v
            }
        }
        return Spinner(this).apply {
            this.adapter = adapter
            background = makeInputBg()
            setPopupBackgroundDrawable(ColorDrawable(Color.parseColor("#18202C")))
            setSelection(selectedIndex.coerceIn(0, items.lastIndex))
        }
    }

    private fun addGap(parent: LinearLayout, dp: Int) {
        parent.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp.dp())
        })
    }
}
