package com.example.p2ptracker

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val handler = Handler(Looper.getMainLooper())
    private var tradeType = "SELL"
    private var running = false

    private lateinit var rateText: TextView
    private lateinit var infoText: TextView
    private lateinit var offersText: TextView
    private lateinit var minVesInput: EditText
    private lateinit var paySpinner: Spinner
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

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B0E11"))
            setPadding(40, 60, 40, 40)
        }

        val title = TextView(this).apply {
            text = "USDT / VES P2P"
            textSize = 20f
            setTextColor(Color.WHITE)
        }

        rateText = TextView(this).apply {
            text = "-- VES"
            textSize = 42f
            setTextColor(Color.parseColor("#F6465D"))
            gravity = Gravity.CENTER
            setPadding(0, 40, 0, 12)
        }

        infoText = TextView(this).apply {
            text = "Tap Check Now to fetch live Binance P2P"
            textSize = 14f
            setTextColor(Color.parseColor("#848E9C"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 40)
        }

        val toggleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val buyBtn = Button(this).apply {
            text = "BUY"
            setOnClickListener {
                tradeType = "BUY"
                rateText.setTextColor(Color.parseColor("#0ECB81"))
                fetchP2P()
            }
        }
        val sellBtn = Button(this).apply {
            text = "SELL"
            setOnClickListener {
                tradeType = "SELL"
                rateText.setTextColor(Color.parseColor("#F6465D"))
                fetchP2P()
            }
        }
        toggleRow.addView(buyBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        toggleRow.addView(sellBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        minVesInput = EditText(this).apply {
            hint = "Min VES (e.g. 100000)"
            setText("100000")
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
        }

        val payOptions = arrayOf("Banco de Venezuela", "PagoMovil", "Banesco", "Mercantil", "All Methods")
        paySpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, payOptions)
        }

        val checkBtn = Button(this).apply {
            text = "Check Now"
            setOnClickListener { fetchP2P() }
        }

        loopBtn = Button(this).apply {
            text = "Start 30s Loop"
            setOnClickListener {
                running = !running
                text = if (running) "Stop Loop" else "Start 30s Loop"
                if (running) {
                    handler.post(loopRunnable)
                } else {
                    handler.removeCallbacks(loopRunnable)
                }
            }
        }

        offersText = TextView(this).apply {
            text = ""
            textSize = 14f
            setTextColor(Color.parseColor("#EAECEF"))
            setPadding(0, 32, 0, 0)
        }

        root.addView(title)
        root.addView(rateText)
        root.addView(infoText)
        root.addView(toggleRow)
        root.addView(minVesInput)
        root.addView(paySpinner)
        root.addView(checkBtn)
        root.addView(loopBtn)
        root.addView(offersText)

        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun fetchP2P() {
        val minAmount = minVesInput.text.toString().toIntOrNull() ?: 0
        val selectedPay = paySpinner.selectedItem.toString()

        val payArray = JSONArray()
        if (selectedPay != "All Methods") {
            payArray.put(selectedPay)
        }

        val payload = JSONObject().apply {
            put("fiat", "VES")
            put("asset", "USDT")
            put("tradeType", tradeType)
            put("page", 1)
            put("rows", 5)
            put("payTypes", payArray)
            put("publisherType", JSONObject.NULL)
            if (minAmount > 0) put("transAmount", minAmount)
        }

        infoText.text = "Fetching Binance P2P..."

        Thread {
            try {
                val req = Request.Builder()
                    .url("https://p2p.binance.com/bapi/c2c/v2/friendly/c2c/adv/search")
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    .addHeader("Accept", "application/json, text/plain, */*")
                    .addHeader("Origin", "https://p2p.binance.com")
                    .addHeader("Referer", "https://p2p.binance.com/en/trade/all-payments/USDT?fiat=VES")
                    .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
                    .build()

                client.newCall(req).execute().use { resp ->
                    val bodyStr = resp.body?.string() ?: ""
                    if (!resp.isSuccessful) {
                        runOnUiThread { infoText.text = "HTTP Error ${resp.code}" }
                        return@Thread
                    }
                    val data = JSONObject(bodyStr).optJSONArray("data") ?: JSONArray()
                    if (data.length() == 0) {
                        runOnUiThread {
                            rateText.text = "-- VES"
                            infoText.text = "No matching offers"
                            offersText.text = ""
                        }
                        return@Thread
                    }

                    val first = data.getJSONObject(0)
                    val firstAdv = first.getJSONObject("adv")
                    val firstPrice = firstAdv.getString("price")
                    val firstMerchant = first.getJSONObject("advertiser").getString("nickName")

                    val sb = StringBuilder("Top 5 Offers:\n\n")
                    for (i in 0 until data.length()) {
                        val item = data.getJSONObject(i)
                        val adv = item.getJSONObject("adv")
                        val advName = item.getJSONObject("advertiser").getString("nickName")
                        sb.append("${i + 1}. ${adv.getString("price")} VES — $advName\n")
                        sb.append("   Limit: ${adv.getString("minSingleTransAmount")} - ${adv.getString("maxSingleTransAmount")} VES\n\n")
                    }

                    runOnUiThread {
                        rateText.text = "$firstPrice VES"
                        infoText.text = "$firstMerchant • $selectedPay ($tradeType)"
                        offersText.text = sb.toString()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { infoText.text = "Error: ${e.message}" }
            }
        }.start()
    }
}
