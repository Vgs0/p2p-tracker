package com.example.p2ptracker

import android.Manifest
import android.app.Dialog
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONArray

class MainActivity : AppCompatActivity() {

    private companion object {
        const val BG_OBSIDIAN = "#0B0E11"
        const val SURFACE_CARD = "#141921"
        const val SURFACE_RECESSED = "#0D1117"
        const val BORDER_SUBTLE = "#232A36"
        const val BORDER_INPUT = "#283241"
        const val DIVIDER_LINE = "#1F2630"

        const val ACCENT_GOLD = "#F0B90B"
        const val ACCENT_GOLD_BG = "#262110"
        const val BUY_GREEN = "#0ECB81"
        const val BUY_GREEN_BG = "#12261F"
        const val BUY_BORDER = "#24473A"
        const val SELL_RED = "#F6465D"
        const val SELL_RED_BG = "#2C1920"
        const val SELL_BORDER = "#4B2630"
        const val CHIP_BLUE = "#60A5FA"
        const val CHIP_BLUE_BG = "#132133"

        const val TEXT_PRIMARY = "#F3F4F6"
        const val TEXT_SECONDARY = "#8B949E"
        const val TEXT_MUTED = "#586170"
    }

    private lateinit var heroCard: LinearLayout
    private lateinit var sideLabelText: TextView
    private lateinit var targetChipText: TextView
    private lateinit var trendBadge: TextView
    private lateinit var rateText: TextView
    private lateinit var infoText: TextView
    private lateinit var statusBadge: TextView
    private lateinit var offersCountBadge: TextView
    private lateinit var offersContainer: LinearLayout
    private lateinit var minVesInput: EditText
    private lateinit var paySummaryBtn: Button
    private lateinit var buySegment: TextView
    private lateinit var sellSegment: TextView
    private lateinit var refreshIconBtn: Button
    private lateinit var loopBtn: Button
    private val quickChipViews = mutableListOf<Pair<String, TextView>>()

    private var tradeType = "SELL"
    private var selectedPayIndices = LinkedHashSet<Int>()
    private var manualFetching = false

    private val uiHandler = Handler(Looper.getMainLooper())
    private val countdownRunnable = object : Runnable {
        override fun run() {
            updateStatusBadge()
            if (P2PMonitorService.isRunning) {
                uiHandler.postDelayed(this, 1000L)
            }
        }
    }

    private val updateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            syncServiceControls()
            renderLastState()
            restartCountdownTicker()
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Toast.makeText(
                this,
                "Permiso denegado: el servicio correrá sin notificación visible.",
                Toast.LENGTH_LONG
            ).show()
        }
        startMonitorService()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window?.let { w ->
            w.statusBarColor = Color.parseColor(BG_OBSIDIAN)
            w.navigationBarColor = Color.parseColor(BG_OBSIDIAN)
            WindowInsetsControllerCompat(w, w.decorView).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }

        val cfg = P2PHelper.loadConfig(this)
        tradeType = cfg.tradeType
        selectedPayIndices = LinkedHashSet(cfg.payIndices)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor(BG_OBSIDIAN))
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16.dp(), 18.dp(), 16.dp(), 24.dp())
        }

        // --- Barra superior ---
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(2.dp(), 0, 2.dp(), 14.dp())
        }

        val brandDot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(ACCENT_GOLD))
            }
        }

        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(TextView(this).apply {
            text = "USDT / VES"
            textSize = 19f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.parseColor(TEXT_PRIMARY))
            letterSpacing = 0.02f
        })
        titleCol.addView(TextView(this).apply {
            text = "Binance P2P directo"
            textSize = 11.5f
            setTextColor(Color.parseColor(TEXT_SECONDARY))
        })

        statusBadge = TextView(this).apply {
            text = "Listo"
            textSize = 11.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.parseColor(TEXT_SECONDARY))
            background = makePill("#1B222C", BORDER_SUBTLE)
            setPadding(11.dp(), 6.dp(), 11.dp(), 6.dp())
            fontFeatureSettings = "tnum"
        }

        val settingsBtn = Button(this).apply {
            text = "⚙"
            textSize = 18f
            isAllCaps = false
            stateListAnimator = null
            setTextColor(Color.parseColor(TEXT_PRIMARY))
            background = makeRipple(makeCircle("#161C25", BORDER_SUBTLE))
            setPadding(0, 0, 0, 0)
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setOnClickListener { showSettingsScreen() }
        }

        topBar.addView(brandDot, LinearLayout.LayoutParams(9.dp(), 9.dp()).apply { rightMargin = 10.dp() })
        topBar.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        topBar.addView(statusBadge, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            rightMargin = 8.dp()
        })
        topBar.addView(settingsBtn, LinearLayout.LayoutParams(38.dp(), 38.dp()))
        root.addView(topBar)

        // --- Tarjeta principal (Hero Price) ---
        heroCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18.dp(), 16.dp(), 18.dp(), 16.dp())
        }

        val heroMetaRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        sideLabelText = TextView(this).apply {
            text = "MEJOR VENTA"
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.parseColor(TEXT_SECONDARY))
            letterSpacing = 0.08f
        }

        targetChipText = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.parseColor(ACCENT_GOLD))
            background = makePill(ACCENT_GOLD_BG, "#4B3E13")
            setPadding(9.dp(), 3.dp(), 9.dp(), 3.dp())
            visibility = View.GONE
            setOnClickListener { showSettingsScreen() }
        }

        trendBadge = TextView(this).apply {
            textSize = 11.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(9.dp(), 3.dp(), 9.dp(), 3.dp())
            fontFeatureSettings = "tnum"
            visibility = View.GONE
        }

        heroMetaRow.addView(sideLabelText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        heroMetaRow.addView(targetChipText, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            rightMargin = 6.dp()
        })
        heroMetaRow.addView(trendBadge)
        heroCard.addView(heroMetaRow)

        val priceLine = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 14.dp(), 0, 2.dp())
        }

        rateText = TextView(this).apply {
            text = "--"
            textSize = 42f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.parseColor(SELL_RED))
            fontFeatureSettings = "tnum"
            includeFontPadding = false
        }

        val unitText = TextView(this).apply {
            text = "VES"
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.parseColor(TEXT_SECONDARY))
            setPadding(7.dp(), 0, 0, 6.dp())
        }

        priceLine.addView(rateText)
        priceLine.addView(unitText, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.BOTTOM
        })
        heroCard.addView(priceLine)

        infoText = TextView(this).apply {
            text = "Toca Actualizar o Iniciar monitoreo"
            textSize = 12.5f
            setTextColor(Color.parseColor(TEXT_SECONDARY))
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, 4.dp(), 0, 16.dp())
        }
        heroCard.addView(infoText)

        // Control segmentado COMPRA / VENTA dentro de contenedor hundido
        val segmentWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = makeRoundedRect(SURFACE_RECESSED, BORDER_SUBTLE, 13.dp())
            setPadding(4.dp(), 4.dp(), 4.dp(), 4.dp())
        }
        buySegment = TextView(this).apply {
            text = "COMPRA"
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 10.dp(), 0, 10.dp())
            letterSpacing = 0.04f
            setOnClickListener { switchSide("BUY") }
        }
        sellSegment = TextView(this).apply {
            text = "VENTA"
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 10.dp(), 0, 10.dp())
            letterSpacing = 0.04f
            setOnClickListener { switchSide("SELL") }
        }
        segmentWrap.addView(buySegment, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        segmentWrap.addView(sellSegment, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        heroCard.addView(segmentWrap)

        root.addView(heroCard)
        addGap(root, 12)

        // --- Tarjeta de filtros compactos ---
        val filterCard = makeCard(SURFACE_CARD, BORDER_SUBTLE)

        val filterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
        }

        val minCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        minCol.addView(makeFieldLabel("Monto mín. (VES)"))
        minVesInput = makeInput("Sin mín.", cfg.minVes, decimal = true).apply {
            imeOptions = EditorInfo.IME_ACTION_DONE
            setOnEditorActionListener { v, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    hideKeyboard(v)
                    v.clearFocus()
                    saveQuickFilters()
                    reloadServiceOrFetch()
                    true
                } else {
                    false
                }
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    updateQuickAmountChips()
                }
            })
        }
        minCol.addView(minVesInput)

        val payCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        payCol.addView(makeFieldLabel("Métodos (OR)"))
        paySummaryBtn = Button(this).apply {
            isAllCaps = false
            stateListAnimator = null
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            textAlignment = View.TEXT_ALIGNMENT_TEXT_START
            gravity = Gravity.CENTER_VERTICAL
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.parseColor(TEXT_PRIMARY))
            background = makeRipple(makeRoundedRect(SURFACE_RECESSED, BORDER_INPUT, 12.dp()))
            setPadding(12.dp(), 11.dp(), 12.dp(), 11.dp())
            minHeight = 44.dp()
            minimumHeight = 44.dp()
            setOnClickListener { showMultiPayDialog() }
        }
        payCol.addView(paySummaryBtn)

        filterRow.addView(minCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.92f).apply {
            rightMargin = 8.dp()
        })
        filterRow.addView(payCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.08f))
        filterCard.addView(filterRow)

        addGap(filterCard, 8)

        // Botones rápidos de monto mínimo
        val chipsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val quickAmounts = listOf(
            "" to "Sin mín.",
            "50000" to "50k",
            "100000" to "100k",
            "200000" to "200k"
        )
        quickAmounts.forEachIndexed { idx, (rawVal, label) ->
            val chip = TextView(this).apply {
                text = label
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(0, 7.dp(), 0, 7.dp())
                setOnClickListener {
                    minVesInput.setText(rawVal)
                    minVesInput.setSelection(rawVal.length)
                    minVesInput.clearFocus()
                    hideKeyboard(it)
                    saveQuickFilters()
                    reloadServiceOrFetch()
                }
            }
            quickChipViews.add(rawVal to chip)
            chipsRow.addView(
                chip,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) leftMargin = 6.dp()
                }
            )
        }
        filterCard.addView(chipsRow)

        addGap(filterCard, 12)

        // Fila de acción principal: Iniciar/Detener + botón compacto ↻
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        loopBtn = Button(this).apply {
            text = "Iniciar monitoreo"
            isAllCaps = false
            stateListAnimator = null
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.parseColor(BG_OBSIDIAN))
            background = makeRipple(makeRoundedRect(ACCENT_GOLD, ACCENT_GOLD, 13.dp()), "#33000000")
            minHeight = 46.dp()
            minimumHeight = 46.dp()
            setOnClickListener { onToggleServiceClicked() }
        }

        refreshIconBtn = Button(this).apply {
            text = "↻"
            textSize = 20f
            isAllCaps = false
            stateListAnimator = null
            setTextColor(Color.parseColor(TEXT_PRIMARY))
            background = makeRipple(makeRoundedRect("#1D2531", BORDER_INPUT, 13.dp()))
            setPadding(0, 0, 0, 2.dp())
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setOnClickListener { onCheckNowClicked() }
        }

        actionRow.addView(loopBtn, LinearLayout.LayoutParams(0, 46.dp(), 1f).apply {
            rightMargin = 8.dp()
        })
        actionRow.addView(refreshIconBtn, LinearLayout.LayoutParams(46.dp(), 46.dp()))
        filterCard.addView(actionRow)

        root.addView(filterCard)
        addGap(root, 12)

        // --- Tarjeta unificada de Mejores Ofertas ---
        val offersCard = makeCard(SURFACE_CARD, BORDER_SUBTLE).apply {
            setPadding(16.dp(), 14.dp(), 16.dp(), 6.dp())
        }

        val offersHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 10.dp())
        }

        val offersTitle = TextView(this).apply {
            text = "MEJORES OFERTAS"
            textSize = 11.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.parseColor(TEXT_SECONDARY))
            letterSpacing = 0.06f
        }

        offersCountBadge = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.parseColor(TEXT_SECONDARY))
            background = makePill("#1C222D", BORDER_SUBTLE)
            setPadding(7.dp(), 1.dp(), 7.dp(), 1.dp())
            visibility = View.GONE
        }

        val openBinanceBtn = TextView(this).apply {
            text = "Binance ↗"
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.parseColor(ACCENT_GOLD))
            setPadding(8.dp(), 4.dp(), 4.dp(), 4.dp())
            setOnClickListener { openBinanceP2P() }
        }

        offersHeader.addView(offersTitle)
        offersHeader.addView(offersCountBadge, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = 8.dp()
        })
        offersHeader.addView(View(this), LinearLayout.LayoutParams(0, 0, 1f))
        offersHeader.addView(openBinanceBtn)
        offersCard.addView(offersHeader)

        offersCard.addView(makeDivider())

        offersContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        offersCard.addView(offersContainer)

        root.addView(offersCard)

        scroll.addView(root)
        setContentView(scroll)

        updatePaySummaryText()
        updateQuickAmountChips()
        applySideStyle()
        syncServiceControls()
        renderLastState()

        val last = P2PHelper.loadLastState(this)
        if (!P2PMonitorService.isRunning && (last.topPriceStr.isBlank() || last.side != tradeType)) {
            runManualFetch()
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(P2PMonitorService.BROADCAST_UPDATE)
        ContextCompat.registerReceiver(this, updateReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        syncServiceControls()
        renderLastState()
        restartCountdownTicker()
    }

    override fun onStop() {
        uiHandler.removeCallbacks(countdownRunnable)
        try {
            unregisterReceiver(updateReceiver)
        } catch (_: Exception) {
        }
        super.onStop()
    }

    private fun restartCountdownTicker() {
        uiHandler.removeCallbacks(countdownRunnable)
        updateStatusBadge()
        if (P2PMonitorService.isRunning) {
            uiHandler.postDelayed(countdownRunnable, 1000L)
        }
    }

    private fun updateStatusBadge() {
        val state = P2PHelper.loadLastState(this)
        when {
            manualFetching || P2PMonitorService.isFetching -> {
                statusBadge.text = "● •••"
                statusBadge.setTextColor(Color.parseColor(ACCENT_GOLD))
                statusBadge.background = makePill(ACCENT_GOLD_BG, "#4B3E13")
            }
            P2PMonitorService.isRunning -> {
                val remMs = P2PMonitorService.nextFetchAtMs - System.currentTimeMillis()
                val remSec = ((remMs + 999L) / 1000L).coerceAtLeast(0L)
                if (state.error.isNotBlank() && remSec > 0L) {
                    statusBadge.text = "● Err • ${remSec}s"
                    statusBadge.setTextColor(Color.parseColor(SELL_RED))
                    statusBadge.background = makePill(SELL_RED_BG, SELL_BORDER)
                } else {
                    statusBadge.text = if (remSec > 0L) "● ${remSec}s" else "● En vivo"
                    statusBadge.setTextColor(Color.parseColor(BUY_GREEN))
                    statusBadge.background = makePill(BUY_GREEN_BG, BUY_BORDER)
                }
            }
            state.error.isNotBlank() -> {
                statusBadge.text = "● Error"
                statusBadge.setTextColor(Color.parseColor(SELL_RED))
                statusBadge.background = makePill(SELL_RED_BG, SELL_BORDER)
            }
            else -> {
                statusBadge.text = "Listo"
                statusBadge.setTextColor(Color.parseColor(TEXT_SECONDARY))
                statusBadge.background = makePill("#1B222C", BORDER_SUBTLE)
            }
        }
    }

    private fun switchSide(newSide: String) {
        if (tradeType == newSide) return
        tradeType = newSide
        saveQuickFilters()
        applySideStyle()
        renderLastState()
        reloadServiceOrFetch()
    }

    private fun saveQuickFilters(): P2PConfig {
        val current = P2PHelper.loadConfig(this)
        val updated = current.copy(
            tradeType = tradeType,
            minVes = minVesInput.text.toString().trim(),
            payIndices = LinkedHashSet(selectedPayIndices)
        )
        P2PHelper.saveConfig(this, updated)
        return updated
    }

    private fun reloadServiceOrFetch() {
        if (P2PMonitorService.isRunning) {
            val intent = Intent(this, P2PMonitorService::class.java).apply {
                action = P2PMonitorService.ACTION_RELOAD
            }
            startService(intent)
            updateStatusBadge()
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
            updateStatusBadge()
        } else {
            runManualFetch()
        }
    }

    private fun runManualFetch() {
        if (manualFetching) return
        manualFetching = true
        val cfg = saveQuickFilters()
        refreshIconBtn.isEnabled = false
        refreshIconBtn.alpha = 0.5f
        updateStatusBadge()

        Thread {
            try {
                // Las consultas manuales no disparan alertas ni Telegram
                P2PHelper.performFetchAndProcess(this, cfg, allowAlert = false)
            } finally {
                runOnUiThread {
                    manualFetching = false
                    refreshIconBtn.isEnabled = true
                    refreshIconBtn.alpha = 1f
                    syncServiceControls()
                    renderLastState()
                    restartCountdownTicker()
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
            syncServiceControls(forceStopped = true)
            uiHandler.removeCallbacks(countdownRunnable)
            updateStatusBadge()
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
        syncServiceControls(forceRunning = true)
        restartCountdownTicker()
    }

    private fun syncServiceControls(forceRunning: Boolean = false, forceStopped: Boolean = false) {
        val running = when {
            forceRunning -> true
            forceStopped -> false
            else -> P2PMonitorService.isRunning
        }
        if (running) {
            loopBtn.text = "Detener monitoreo"
            loopBtn.setTextColor(Color.WHITE)
            loopBtn.background = makeRipple(makeRoundedRect(SELL_RED, SELL_RED, 13.dp()), "#33FFFFFF")
        } else {
            loopBtn.text = "Iniciar monitoreo"
            loopBtn.setTextColor(Color.parseColor(BG_OBSIDIAN))
            loopBtn.background = makeRipple(makeRoundedRect(ACCENT_GOLD, ACCENT_GOLD, 13.dp()), "#33000000")
        }
        updateStatusBadge()
    }

    private fun updateQuickAmountChips() {
        val current = minVesInput.text.toString().trim().replace(",", "")
        quickChipViews.forEach { (rawVal, tv) ->
            val active = current == rawVal
            if (active) {
                tv.setTextColor(Color.parseColor(ACCENT_GOLD))
                tv.background = makeRipple(makeRoundedRect(ACCENT_GOLD_BG, ACCENT_GOLD, 10.dp()))
            } else {
                tv.setTextColor(Color.parseColor(TEXT_SECONDARY))
                tv.background = makeRipple(makeRoundedRect(SURFACE_RECESSED, BORDER_SUBTLE, 10.dp()))
            }
        }
    }

    private fun updatePaySummaryText() {
        paySummaryBtn.text = "${P2PHelper.shortPaySummary(selectedPayIndices)}  ⌄"
    }

    private fun applySideStyle() {
        val isBuy = tradeType == "BUY"
        val cfg = P2PHelper.loadConfig(this)

        sideLabelText.text = if (isBuy) "MEJOR COMPRA" else "MEJOR VENTA"
        rateText.setTextColor(Color.parseColor(if (isBuy) BUY_GREEN else SELL_RED))

        heroCard.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.parseColor(if (isBuy) "#12211C" else "#23161B"),
                Color.parseColor("#131820")
            )
        ).apply {
            cornerRadius = 18.dp().toFloat()
            setStroke(1.dp().coerceAtLeast(1), Color.parseColor(if (isBuy) BUY_BORDER else SELL_BORDER))
        }

        if (isBuy) {
            buySegment.setTextColor(Color.parseColor(BG_OBSIDIAN))
            buySegment.background = makeRoundedRect(BUY_GREEN, BUY_GREEN, 10.dp())
            sellSegment.setTextColor(Color.parseColor(TEXT_SECONDARY))
            sellSegment.background = null
        } else {
            sellSegment.setTextColor(Color.WHITE)
            sellSegment.background = makeRoundedRect(SELL_RED, SELL_RED, 10.dp())
            buySegment.setTextColor(Color.parseColor(TEXT_SECONDARY))
            buySegment.background = null
        }

        val activeTarget = cfg.activeTarget().trim()
        if (activeTarget.isNotEmpty()) {
            targetChipText.visibility = View.VISIBLE
            val sym = if (isBuy) "≤" else "≥"
            targetChipText.text = "Obj $sym ${P2PHelper.formatPrice(activeTarget)}"
        } else {
            targetChipText.visibility = View.GONE
        }
    }

    private fun renderLastState() {
        val state = P2PHelper.loadLastState(this)
        val sameSide = state.side.isEmpty() || state.side == tradeType
        val ads = if (sameSide) {
            try {
                JSONArray(state.adsJson)
            } catch (_: Exception) {
                JSONArray()
            }
        } else {
            JSONArray()
        }

        offersContainer.removeAllViews()
        applySideStyle()

        if (!sameSide) {
            rateText.text = "--"
            trendBadge.visibility = View.GONE
            infoText.text = "Actualizando ${if (tradeType == "BUY") "compra" else "venta"}..."
            offersCountBadge.visibility = View.GONE
            return
        }

        if (state.error.isNotBlank()) {
            infoText.text = "Error: ${state.error} • ${state.timestamp}"
        } else if (ads.length() == 0) {
            rateText.text = "--"
            trendBadge.visibility = View.GONE
            infoText.text = if (state.timestamp.isBlank()) {
                "Toca Actualizar o Iniciar monitoreo"
            } else {
                "Sin ofertas para ${state.filterSummary} • ${state.timestamp}"
            }
        } else {
            rateText.text = P2PHelper.formatPrice(state.topPriceStr)
            infoText.text = "${state.topMerchant}  •  ${state.timestamp}"

            when (state.trend) {
                "UP" -> {
                    trendBadge.visibility = View.VISIBLE
                    trendBadge.text = "↑ ${state.deltaStr}"
                    trendBadge.setTextColor(Color.parseColor(BUY_GREEN))
                    trendBadge.background = makePill(BUY_GREEN_BG, BUY_BORDER)
                }
                "DOWN" -> {
                    trendBadge.visibility = View.VISIBLE
                    trendBadge.text = "↓ ${state.deltaStr}"
                    trendBadge.setTextColor(Color.parseColor(SELL_RED))
                    trendBadge.background = makePill(SELL_RED_BG, SELL_BORDER)
                }
                "FLAT" -> {
                    trendBadge.visibility = View.VISIBLE
                    trendBadge.text = "• ="
                    trendBadge.setTextColor(Color.parseColor(TEXT_SECONDARY))
                    trendBadge.background = makePill("#1B222C", BORDER_SUBTLE)
                }
                else -> trendBadge.visibility = View.GONE
            }
        }

        if (ads.length() > 0 && state.topPriceStr.isNotBlank()) {
            rateText.text = P2PHelper.formatPrice(state.topPriceStr)
        }

        if (ads.length() == 0) {
            offersCountBadge.visibility = View.GONE
            offersContainer.addView(TextView(this).apply {
                text = "No hay ofertas coincidentes para mostrar."
                textSize = 13f
                setTextColor(Color.parseColor(TEXT_MUTED))
                gravity = Gravity.CENTER
                setPadding(0, 20.dp(), 0, 22.dp())
            })
            return
        }

        offersCountBadge.visibility = View.VISIBLE
        offersCountBadge.text = ads.length().toString()

        for (i in 0 until ads.length()) {
            val row = ads.optJSONObject(i) ?: continue
            val adv = row.optJSONObject("adv") ?: continue
            val advertiser = row.optJSONObject("advertiser") ?: continue

            val merchant = advertiser.optString("nickName").ifBlank { "—" }
            val priceRaw = adv.optString("price")
            val priceFormatted = P2PHelper.formatPrice(priceRaw)
            val minAmt = P2PHelper.formatVes(adv.optString("minSingleTransAmount"))
            val maxAmt = P2PHelper.formatVes(adv.optString("maxSingleTransAmount"))
            val availRaw = adv.optString("tradableQuantity").ifBlank { adv.optString("surplusAmount") }
            val ratePct = P2PHelper.formatFinishRate(advertiser.optDouble("monthFinishRate", 0.0))
            val orderCount = advertiser.optInt("monthOrderCount", 0)

            val methodsArr = adv.optJSONArray("tradeMethods") ?: JSONArray()
            val methods = (0 until methodsArr.length()).mapNotNull { idx ->
                val m = methodsArr.optJSONObject(idx) ?: return@mapNotNull null
                m.optString("tradeShortName").ifBlank { m.optString("tradeMethodName") }.ifBlank { null }
            }.distinct()

            val rowWrap = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(2.dp(), 12.dp(), 2.dp(), 12.dp())
                background = makeRipple(GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 10.dp().toFloat()
                    setColor(Color.TRANSPARENT)
                })
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    copyToClipboard("Precio USDT/VES", priceRaw, "Precio copiado: $priceFormatted")
                }
                setOnLongClickListener {
                    copyToClipboard("Comerciante P2P", merchant, "Comerciante copiado: $merchant")
                    true
                }
            }

            // Línea 1: Ranking + Precio + Comerciante
            val line1 = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val rankView = TextView(this).apply {
                text = "#${i + 1}"
                textSize = 11f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(Color.parseColor(if (i == 0) ACCENT_GOLD else TEXT_SECONDARY))
                background = makePill(
                    if (i == 0) ACCENT_GOLD_BG else "#1C222D",
                    if (i == 0) "#4B3E13" else BORDER_SUBTLE
                )
                setPadding(7.dp(), 2.dp(), 7.dp(), 2.dp())
            }

            val priceView = TextView(this).apply {
                text = "$priceFormatted VES"
                textSize = 15.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(Color.parseColor(TEXT_PRIMARY))
                fontFeatureSettings = "tnum"
            }

            val merchantView = TextView(this).apply {
                text = merchant
                textSize = 12.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(Color.parseColor(TEXT_SECONDARY))
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.END
            }

            line1.addView(rankView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                rightMargin = 8.dp()
            })
            line1.addView(priceView)
            line1.addView(merchantView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = 8.dp()
            })
            rowWrap.addView(line1)

            // Línea 2: Límites formateados
            rowWrap.addView(TextView(this).apply {
                text = "Límite: $minAmt – $maxAmt VES"
                textSize = 12f
                setTextColor(Color.parseColor(TEXT_SECONDARY))
                fontFeatureSettings = "tnum"
                setPadding(0, 5.dp(), 0, 0)
            })

            // Línea 3: Disponible USDT + % completadas
            val metrics = buildList {
                if (availRaw.isNotBlank()) add("${P2PHelper.formatUsdt(availRaw)} USDT disp.")
                if (ratePct.isNotBlank()) {
                    add(if (orderCount > 0) "$ratePct (${P2PHelper.formatInt(orderCount)})" else "$ratePct compl.")
                }
            }.joinToString("  •  ")

            if (metrics.isNotBlank()) {
                rowWrap.addView(TextView(this).apply {
                    text = metrics
                    textSize = 11.5f
                    setTextColor(Color.parseColor("#9BA4B0"))
                    fontFeatureSettings = "tnum"
                    setPadding(0, 3.dp(), 0, 0)
                })
            }

            // Línea 4: Chips compactos de métodos de pago
            if (methods.isNotEmpty()) {
                val chipScroll = HorizontalScrollView(this).apply {
                    isHorizontalScrollBarEnabled = false
                    setPadding(0, 7.dp(), 0, 0)
                }
                val chipList = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                methods.forEachIndexed { idx, name ->
                    chipList.addView(TextView(this).apply {
                        text = name
                        textSize = 10.5f
                        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                        setTextColor(Color.parseColor(CHIP_BLUE))
                        background = makePill(CHIP_BLUE_BG, "#1F3552")
                        setPadding(8.dp(), 2.dp(), 8.dp(), 2.dp())
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        if (idx > 0) leftMargin = 5.dp()
                    })
                }
                chipScroll.addView(chipList)
                rowWrap.addView(chipScroll)
            }

            offersContainer.addView(rowWrap)
            if (i < ads.length() - 1) {
                offersContainer.addView(makeDivider())
            }
        }
    }

    private fun copyToClipboard(label: String, value: String, toastText: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(this, toastText, Toast.LENGTH_SHORT).show()
    }

    private fun openBinanceP2P() {
        val sidePath = if (tradeType == "BUY") "buy" else "sell"
        val url = "https://p2p.binance.com/es/trade/$sidePath/USDT?fiat=VES&payment=all-payments"
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(this, "No se pudo abrir Binance P2P", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showMultiPayDialog() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val tempSelected = LinkedHashSet(selectedPayIndices)

        val card = makeCard(SURFACE_CARD, BORDER_SUBTLE).apply {
            setPadding(16.dp(), 16.dp(), 16.dp(), 14.dp())
        }

        card.addView(TextView(this).apply {
            text = "Métodos de pago"
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.parseColor(TEXT_PRIMARY))
        })
        card.addView(TextView(this).apply {
            text = "Basta con cumplir uno de los seleccionados (OR)"
            textSize = 12f
            setTextColor(Color.parseColor(TEXT_SECONDARY))
            setPadding(0, 2.dp(), 0, 12.dp())
        })

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val listWrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        fun addGroup(title: String, indices: List<Int>) {
            listWrap.addView(TextView(this).apply {
                text = title
                textSize = 10.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(Color.parseColor(TEXT_MUTED))
                letterSpacing = 0.08f
                setPadding(4.dp(), 8.dp(), 4.dp(), 6.dp())
            })
            indices.forEach { idx ->
                val opt = P2PHelper.payCatalog[idx]
                val checkView = TextView(this).apply {
                    textSize = 12.5f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    gravity = Gravity.CENTER
                }

                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(12.dp(), 11.dp(), 12.dp(), 11.dp())
                    isClickable = true
                    isFocusable = true
                }

                fun paintRow() {
                    val active = tempSelected.contains(idx)
                    if (active) {
                        row.background = makeRipple(makeRoundedRect(ACCENT_GOLD_BG, "#4B3E13", 11.dp()))
                        checkView.text = "✓"
                        checkView.setTextColor(Color.parseColor(BG_OBSIDIAN))
                        checkView.background = makeCircle(ACCENT_GOLD, ACCENT_GOLD)
                    } else {
                        row.background = makeRipple(makeRoundedRect(SURFACE_RECESSED, BORDER_SUBTLE, 11.dp()))
                        checkView.text = ""
                        checkView.background = makeCircle("#131820", "#384354")
                    }
                }

                row.addView(TextView(this).apply {
                    text = opt.label
                    textSize = 13.5f
                    setTextColor(Color.parseColor(TEXT_PRIMARY))
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(checkView, LinearLayout.LayoutParams(22.dp(), 22.dp()))

                paintRow()
                row.setOnClickListener {
                    if (tempSelected.contains(idx)) tempSelected.remove(idx) else tempSelected.add(idx)
                    paintRow()
                }
                listWrap.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = 6.dp()
                })
            }
        }

        val primaryIdx = P2PHelper.payCatalog.indices.filter { P2PHelper.payCatalog[it].isPrimary }
        val secondaryIdx = P2PHelper.payCatalog.indices.filter { !P2PHelper.payCatalog[it].isPrimary }
        addGroup("PRINCIPALES EN VENEZUELA", primaryIdx)
        addGap(listWrap, 6)
        addGroup("OTROS BANCOS Y BILLETERAS", secondaryIdx)

        scroll.addView(listWrap)
        card.addView(scroll)

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 12.dp(), 0, 0)
        }
        val clearBtn = Button(this).apply {
            text = "Todos"
            isAllCaps = false
            stateListAnimator = null
            textSize = 13f
            setTextColor(Color.parseColor(TEXT_SECONDARY))
            background = makeRipple(makeRoundedRect("#1C222D", BORDER_SUBTLE, 11.dp()))
            setOnClickListener {
                selectedPayIndices.clear()
                updatePaySummaryText()
                saveQuickFilters()
                reloadServiceOrFetch()
                dialog.dismiss()
            }
        }
        val cancelBtn = Button(this).apply {
            text = "Cancelar"
            isAllCaps = false
            stateListAnimator = null
            textSize = 13f
            setTextColor(Color.parseColor(TEXT_SECONDARY))
            background = makeRipple(makeRoundedRect("#1C222D", BORDER_SUBTLE, 11.dp()))
            setOnClickListener { dialog.dismiss() }
        }
        val applyBtn = Button(this).apply {
            text = "Aplicar"
            isAllCaps = false
            stateListAnimator = null
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.parseColor(BG_OBSIDIAN))
            background = makeRipple(makeRoundedRect(ACCENT_GOLD, ACCENT_GOLD, 11.dp()), "#33000000")
            setOnClickListener {
                selectedPayIndices = tempSelected
                updatePaySummaryText()
                saveQuickFilters()
                reloadServiceOrFetch()
                dialog.dismiss()
            }
        }

        footer.addView(clearBtn, LinearLayout.LayoutParams(0, 42.dp(), 0.9f).apply { rightMargin = 6.dp() })
        footer.addView(cancelBtn, LinearLayout.LayoutParams(0, 42.dp(), 1f).apply { rightMargin = 6.dp() })
        footer.addView(applyBtn, LinearLayout.LayoutParams(0, 42.dp(), 1.1f))
        card.addView(footer)

        dialog.setContentView(card)
        val w = (resources.displayMetrics.widthPixels * 0.93).toInt()
        val h = (resources.displayMetrics.heightPixels * 0.80).toInt()
        dialog.window?.setLayout(w, h)
        dialog.show()
    }

    @Suppress("DEPRECATION")
    private fun showSettingsScreen() {
        val cfg = P2PHelper.loadConfig(this)

        val dialog = Dialog(this, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen)
        dialog.window?.let { w ->
            w.statusBarColor = Color.parseColor(BG_OBSIDIAN)
            w.navigationBarColor = Color.parseColor(BG_OBSIDIAN)
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            WindowInsetsControllerCompat(w, w.decorView).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }

        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(BG_OBSIDIAN))
        }

        // Top App Bar fija
        val appBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(12.dp(), 12.dp(), 14.dp(), 12.dp())
        }
        val backBtn = Button(this).apply {
            text = "←"
            textSize = 20f
            isAllCaps = false
            stateListAnimator = null
            setTextColor(Color.parseColor(TEXT_PRIMARY))
            background = makeRipple(makeCircle("#161C25", BORDER_SUBTLE))
            setPadding(0, 0, 0, 2.dp())
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setOnClickListener { dialog.dismiss() }
        }
        val barTitle = TextView(this).apply {
            text = "Ajustes"
            textSize = 19f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.parseColor(TEXT_PRIMARY))
            setPadding(12.dp(), 0, 0, 0)
        }
        val saveTopBtn = Button(this).apply {
            text = "Guardar"
            isAllCaps = false
            stateListAnimator = null
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.parseColor(BG_OBSIDIAN))
            background = makeRipple(makePill(ACCENT_GOLD, ACCENT_GOLD), "#33000000")
            setPadding(16.dp(), 7.dp(), 16.dp(), 7.dp())
            minHeight = 0
            minimumHeight = 0
        }
        appBar.addView(backBtn, LinearLayout.LayoutParams(38.dp(), 38.dp()))
        appBar.addView(barTitle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        appBar.addView(saveTopBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 34.dp()))
        screen.addView(appBar)
        screen.addView(makeDivider())

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16.dp(), 14.dp(), 16.dp(), 28.dp())
        }

        // --- Sección Monitoreo y Objetivos ---
        val monCard = makeCard(SURFACE_CARD, BORDER_SUBTLE)
        monCard.addView(makeSectionLabel("MONITOREO Y OBJETIVOS"))

        monCard.addView(makeFieldLabel("Intervalo del loop (segundos, mínimo 5)"))
        val loopInput = makeInput("30", cfg.loopSeconds.toString(), decimal = false)
        monCard.addView(loopInput)
        addGap(monCard, 8)

        val loopChipViews = mutableListOf<Pair<Int, TextView>>()
        fun paintLoopChips() {
            val currentSec = loopInput.text.toString().trim().toIntOrNull()
            loopChipViews.forEach { (sec, chip) ->
                if (currentSec == sec) {
                    chip.setTextColor(Color.parseColor(ACCENT_GOLD))
                    chip.background = makeRipple(makeRoundedRect(ACCENT_GOLD_BG, ACCENT_GOLD, 9.dp()))
                } else {
                    chip.setTextColor(Color.parseColor(TEXT_SECONDARY))
                    chip.background = makeRipple(makeRoundedRect(SURFACE_RECESSED, BORDER_SUBTLE, 9.dp()))
                }
            }
        }
        loopInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) { paintLoopChips() }
        })

        val quickRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(10, 15, 30, 60, 120).forEachIndexed { idx, secs ->
            val chip = TextView(this).apply {
                text = "${secs}s"
                textSize = 11.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(0, 7.dp(), 0, 7.dp())
                setOnClickListener {
                    loopInput.setText(secs.toString())
                    loopInput.setSelection(loopInput.text.length)
                }
            }
            loopChipViews.add(secs to chip)
            quickRow.addView(chip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (idx > 0) leftMargin = 5.dp()
            })
        }
        paintLoopChips()
        monCard.addView(quickRow)
        addGap(monCard, 12)

        val targetRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val buyCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        buyCol.addView(makeFieldLabel("Objetivo COMPRA (≤)").apply { setTextColor(Color.parseColor(BUY_GREEN)) })
        val targetBuyInput = makeInput("Opcional", cfg.targetBuy, decimal = true)
        buyCol.addView(targetBuyInput)

        val sellCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sellCol.addView(makeFieldLabel("Objetivo VENTA (≥)").apply { setTextColor(Color.parseColor(SELL_RED)) })
        val targetSellInput = makeInput("Opcional", cfg.targetSell, decimal = true)
        sellCol.addView(targetSellInput)

        targetRow.addView(buyCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 6.dp() })
        targetRow.addView(sellCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 6.dp() })
        monCard.addView(targetRow)

        monCard.addView(TextView(this).apply {
            text = "Las alertas y Telegram solo se envían mientras el monitoreo está activo (Iniciar). El WakeLock se activa automáticamente solo durante cada consulta."
            textSize = 11.5f
            setTextColor(Color.parseColor(TEXT_MUTED))
            setPadding(0, 10.dp(), 0, 0)
        })

        body.addView(monCard)
        addGap(body, 12)

        // --- Sección Telegram ---
        val tgCard = makeCard(SURFACE_CARD, BORDER_SUBTLE)
        tgCard.addView(makeSectionLabel("TELEGRAM"))

        val tgEnabledSwitch = makeSwitch("Activar alertas de Telegram", cfg.tgEnabled)
        tgCard.addView(tgEnabledSwitch)
        tgCard.addView(makeDivider().apply { setPadding(0, 4.dp(), 0, 4.dp()) })
        addGap(tgCard, 6)

        tgCard.addView(makeFieldLabel("Bot Token"))
        var tokenVisible = false
        val tokenRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val tokenInput = makeInput("123456:ABC-token", cfg.tgToken, decimal = false).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        val toggleTokenBtn = Button(this).apply {
            text = "Mostrar"
            isAllCaps = false
            stateListAnimator = null
            textSize = 11.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.parseColor(TEXT_SECONDARY))
            background = makeRipple(makeRoundedRect(SURFACE_RECESSED, BORDER_INPUT, 10.dp()))
            setPadding(10.dp(), 0, 10.dp(), 0)
            minWidth = 0
            minimumWidth = 0
            minHeight = 44.dp()
            minimumHeight = 44.dp()
            setOnClickListener {
                tokenVisible = !tokenVisible
                val sel = tokenInput.selectionEnd.coerceAtLeast(0)
                tokenInput.inputType = if (tokenVisible) {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                } else {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                }
                tokenInput.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                tokenInput.setSelection(sel.coerceAtMost(tokenInput.text.length))
                text = if (tokenVisible) "Ocultar" else "Mostrar"
            }
        }
        tokenRow.addView(tokenInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            rightMargin = 6.dp()
        })
        tokenRow.addView(toggleTokenBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 44.dp()))
        tgCard.addView(tokenRow)
        addGap(tgCard, 10)

        tgCard.addView(makeFieldLabel("Chat ID"))
        val chatInput = makeInput("Tu Chat ID o grupo", cfg.tgChat, decimal = false)
        tgCard.addView(chatInput)
        addGap(tgCard, 8)

        val tgOnlyChangeSwitch = makeSwitch("Avisar solo si cambia el mejor precio", cfg.tgOnlyChange)
        tgCard.addView(tgOnlyChangeSwitch)
        addGap(tgCard, 8)

        tgCard.addView(makeFieldLabel("Formato del mensaje"))
        var detailedTop3 = cfg.tgDetailedTop3
        val fmtWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = makeRoundedRect(SURFACE_RECESSED, BORDER_SUBTLE, 11.dp())
            setPadding(4.dp(), 4.dp(), 4.dp(), 4.dp())
        }
        val optTop1 = TextView(this).apply {
            text = "Solo precio Top 1"
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 9.dp(), 0, 9.dp())
        }
        val optTop3 = TextView(this).apply {
            text = "Top 3 detallado"
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 9.dp(), 0, 9.dp())
        }
        fun paintFmt() {
            if (!detailedTop3) {
                optTop1.setTextColor(Color.parseColor(BG_OBSIDIAN))
                optTop1.background = makeRoundedRect(ACCENT_GOLD, ACCENT_GOLD, 8.dp())
                optTop3.setTextColor(Color.parseColor(TEXT_SECONDARY))
                optTop3.background = null
            } else {
                optTop3.setTextColor(Color.parseColor(BG_OBSIDIAN))
                optTop3.background = makeRoundedRect(ACCENT_GOLD, ACCENT_GOLD, 8.dp())
                optTop1.setTextColor(Color.parseColor(TEXT_SECONDARY))
                optTop1.background = null
            }
        }
        optTop1.setOnClickListener { detailedTop3 = false; paintFmt() }
        optTop3.setOnClickListener { detailedTop3 = true; paintFmt() }
        paintFmt()
        fmtWrap.addView(optTop1, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        fmtWrap.addView(optTop3, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        tgCard.addView(fmtWrap)
        addGap(tgCard, 12)

        val tgTestStatus = TextView(this).apply {
            textSize = 12f
            setPadding(2.dp(), 6.dp(), 2.dp(), 0)
            visibility = View.GONE
        }
        val tgTestBtn = Button(this).apply {
            text = "Probar conexión Telegram"
            isAllCaps = false
            stateListAnimator = null
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.parseColor(CHIP_BLUE))
            background = makeRipple(makeRoundedRect(CHIP_BLUE_BG, "#1F3552", 11.dp()))
            minHeight = 42.dp()
            minimumHeight = 42.dp()
            setOnClickListener {
                isEnabled = false
                tgTestStatus.visibility = View.VISIBLE
                tgTestStatus.setTextColor(Color.parseColor(ACCENT_GOLD))
                tgTestStatus.text = "Probando..."
                val tk = tokenInput.text.toString().trim()
                val ch = chatInput.text.toString().trim()
                Thread {
                    val (ok, detail) = P2PHelper.sendTelegram(tk, ch, "Prueba desde USDT/VES Tracker.")
                    runOnUiThread {
                        isEnabled = true
                        tgTestStatus.setTextColor(Color.parseColor(if (ok) BUY_GREEN else SELL_RED))
                        tgTestStatus.text = detail
                    }
                }.start()
            }
        }
        tgCard.addView(tgTestBtn)
        tgCard.addView(tgTestStatus)

        body.addView(tgCard)
        addGap(body, 12)

        // --- Sección Sonido y Vibración simplificada ---
        val alertCard = makeCard(SURFACE_CARD, BORDER_SUBTLE)
        alertCard.addView(makeSectionLabel("SONIDO Y VIBRACIÓN"))

        val soundSwitch = makeSwitch("Sonido de alerta", cfg.soundEnabled)
        val alarmSwitch = makeSwitch("Usar canal de alarma (suena en silencio)", cfg.soundUseAlarmStream)
        val vibSwitch = makeSwitch("Vibración", cfg.vibrateEnabled)

        alertCard.addView(soundSwitch)
        alertCard.addView(alarmSwitch)
        alertCard.addView(vibSwitch)
        addGap(alertCard, 10)

        val testAlertBtn = Button(this).apply {
            text = "Probar alerta"
            isAllCaps = false
            stateListAnimator = null
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.parseColor(ACCENT_GOLD))
            background = makeRipple(makeRoundedRect(ACCENT_GOLD_BG, "#4B3E13", 11.dp()))
            minHeight = 42.dp()
            minimumHeight = 42.dp()
            setOnClickListener {
                val preview = cfg.copy(
                    soundEnabled = soundSwitch.isChecked,
                    soundUseAlarmStream = alarmSwitch.isChecked,
                    vibrateEnabled = vibSwitch.isChecked
                )
                P2PHelper.triggerSoundAndVibration(this@MainActivity, preview)
            }
        }
        alertCard.addView(testAlertBtn)

        body.addView(alertCard)
        scroll.addView(body)
        screen.addView(scroll)

        saveTopBtn.setOnClickListener {
            val parsedLoop = loopInput.text.toString().trim().toIntOrNull()
            if (parsedLoop == null || parsedLoop < 5 || parsedLoop > 3600) {
                Toast.makeText(this, "Intervalo inválido (5 a 3600 s).", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val updated = P2PConfig(
                tradeType = tradeType,
                minVes = minVesInput.text.toString().trim(),
                payIndices = LinkedHashSet(selectedPayIndices),
                loopSeconds = parsedLoop,
                targetBuy = targetBuyInput.text.toString().trim(),
                targetSell = targetSellInput.text.toString().trim(),
                tgEnabled = tgEnabledSwitch.isChecked,
                tgToken = tokenInput.text.toString().trim(),
                tgChat = chatInput.text.toString().trim(),
                tgOnlyChange = tgOnlyChangeSwitch.isChecked,
                tgDetailedTop3 = detailedTop3,
                soundEnabled = soundSwitch.isChecked,
                soundUseAlarmStream = alarmSwitch.isChecked,
                vibrateEnabled = vibSwitch.isChecked
            )
            P2PHelper.saveConfig(this, updated)
            applySideStyle()
            if (P2PMonitorService.isRunning) {
                startService(Intent(this, P2PMonitorService::class.java).apply {
                    action = P2PMonitorService.ACTION_RELOAD
                })
            }
            Toast.makeText(this, "Ajustes guardados", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }

        dialog.setContentView(screen)
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        dialog.show()
    }

    private fun hideKeyboard(view: View) {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(view.windowToken, 0)
    }

    private fun Int.dp(): Int = (this * resources.displayMetrics.density).toInt()

    private fun makeCard(bgHex: String, strokeHex: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(14.dp(), 14.dp(), 14.dp(), 14.dp())
        background = makeRoundedRect(bgHex, strokeHex, 16.dp())
    }

    private fun makeRoundedRect(bgHex: String, strokeHex: String, radiusPx: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx.toFloat()
            setColor(Color.parseColor(bgHex))
            setStroke(1.dp().coerceAtLeast(1), Color.parseColor(strokeHex))
        }

    private fun makePill(bgHex: String, strokeHex: String): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 999f
        setColor(Color.parseColor(bgHex))
        setStroke(1.dp().coerceAtLeast(1), Color.parseColor(strokeHex))
    }

    private fun makeCircle(bgHex: String, strokeHex: String): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Color.parseColor(bgHex))
        setStroke(1.dp().coerceAtLeast(1), Color.parseColor(strokeHex))
    }

    private fun makeRipple(content: GradientDrawable, rippleHex: String = "#29FFFFFF"): RippleDrawable {
        val mask = GradientDrawable().apply {
            shape = content.shape
            cornerRadius = content.cornerRadius
            setColor(Color.WHITE)
        }
        return RippleDrawable(ColorStateList.valueOf(Color.parseColor(rippleHex)), content, mask)
    }

    private fun makeDivider(): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1.dp().coerceAtLeast(1))
        setBackgroundColor(Color.parseColor(DIVIDER_LINE))
    }

    private fun makeSectionLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 11f
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setTextColor(Color.parseColor(TEXT_SECONDARY))
        letterSpacing = 0.08f
        setPadding(0, 0, 0, 10.dp())
    }

    private fun makeFieldLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 11.5f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(Color.parseColor(TEXT_SECONDARY))
        setPadding(2.dp(), 0, 0, 5.dp())
    }

    private fun makeInput(hintText: String, value: String, decimal: Boolean): EditText = EditText(this).apply {
        hint = hintText
        setText(value)
        textSize = 13.5f
        setTextColor(Color.parseColor(TEXT_PRIMARY))
        setHintTextColor(Color.parseColor(TEXT_MUTED))
        background = makeRoundedRect(SURFACE_RECESSED, BORDER_INPUT, 12.dp())
        setPadding(12.dp(), 10.dp(), 12.dp(), 10.dp())
        minHeight = 44.dp()
        minimumHeight = 44.dp()
        fontFeatureSettings = if (decimal) "tnum" else "normal"
        inputType = if (decimal) {
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        } else {
            InputType.TYPE_CLASS_TEXT
        }
    }

    private fun makeSwitch(label: String, checked: Boolean): SwitchCompat {
        val states = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf(-android.R.attr.state_checked)
        )
        return SwitchCompat(this).apply {
            text = label
            isChecked = checked
            setTextColor(Color.parseColor(TEXT_PRIMARY))
            textSize = 13.5f
            setPadding(0, 7.dp(), 0, 7.dp())
            thumbTintList = ColorStateList(
                states,
                intArrayOf(Color.parseColor(ACCENT_GOLD), Color.parseColor("#8B949E"))
            )
            trackTintList = ColorStateList(
                states,
                intArrayOf(Color.parseColor("#544312"), Color.parseColor("#252D3A"))
            )
        }
    }

    private fun addGap(parent: LinearLayout, dp: Int) {
        parent.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp.dp())
        })
    }
}
