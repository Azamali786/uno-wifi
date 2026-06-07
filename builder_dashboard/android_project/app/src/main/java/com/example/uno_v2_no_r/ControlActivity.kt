package com.example.uno_v2_no_r

import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import androidx.appcompat.app.AppCompatActivity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.cardview.widget.CardView
import androidx.core.graphics.toColorInt
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread
import kotlin.system.exitProcess

class ControlActivity : AppCompatActivity() {

    private var espIpAddress = "192.168.4.1"
    private lateinit var activeMainContainer: LinearLayout
    private lateinit var activeSubContainer: LinearLayout
    private lateinit var sharedPreferences: SharedPreferences
    private var uniformButtonWidthPx: Int = 0

    private var isMasterOn = false
    private var numTowers = 0
    private var numDirect = 0
    private var totalRelays = 0
    private var enableMasterKey = true
    private var configOrientation = "top"
    
    private val towerNames = mutableListOf<String>()
    private val towerRoomCounts = mutableListOf<Int>()
    private val towerRoomNames = mutableListOf<List<String>>()
    private lateinit var relayStates: BooleanArray
    private var activeTowerIndex: Int? = null

    private var isCurrentlyOnline = false

    private lateinit var wifiStatusCard: CardView
    private lateinit var wifiStatusEmoji: TextView
    private lateinit var wifiStatusTitle: TextView
    private lateinit var wifiStatusMessage: TextView
    private var isWifiConnecting = false

    private val pollingHandler = Handler(Looper.getMainLooper())
    private val pollingRunnable = object : Runnable {
        override fun run() {
            fetchHardwareStatus()
            pollingHandler.postDelayed(this, 3000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Ensure configurations are loaded from assets/config.json immediately on startup
        ConfigHelper.loadDefaults(this)
        
        setContentView(R.layout.activity_control)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).let { controller ->
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        sharedPreferences = getSharedPreferences("AppPreferences", MODE_PRIVATE)

        // Load Configuration
        numTowers = sharedPreferences.getInt("NUM_TOWERS", 0)
        numDirect = sharedPreferences.getInt("NUM_DIRECT", 8)
        enableMasterKey = sharedPreferences.getBoolean("MASTER_KEY_ENABLED", true)
        configOrientation = sharedPreferences.getString("ORIENTATION", "top") ?: "top"
        espIpAddress = sharedPreferences.getString("ESP_IP", "192.168.4.1") ?: "192.168.4.1"
        
        parseTowersJson()
        
        totalRelays = towerRoomCounts.sum() + numDirect
        relayStates = BooleanArray(totalRelays) { false }

        // Initialize Wi-Fi status overlay views
        wifiStatusCard = findViewById(R.id.wifiStatusCard)
        wifiStatusEmoji = findViewById(R.id.wifiStatusEmoji)
        wifiStatusTitle = findViewById(R.id.wifiStatusTitle)
        wifiStatusMessage = findViewById(R.id.wifiStatusMessage)

        // Set up manual Close cross button listener
        findViewById<ImageButton>(R.id.btnMinimizeWifiCard).setOnClickListener {
            wifiStatusCard.visibility = View.GONE
        }

        setupTopBar()
        applyOrientationSettings()
        loadBrandingAssets()

        renderMainMenu()
        
        // Start automatic Wi-Fi connection attempt
        initiateWifiAutoConnection()
    }

    private fun setupTopBar() {
        findViewById<Button>(R.id.btnExit)?.setOnClickListener {
            finishAffinity()
            exitProcess(0)
        }
    }

    private fun parseTowersJson() {
        val jsonStr = sharedPreferences.getString("TOWERS_JSON", "[]") ?: "[]"
        try {
            val arr = JSONArray(jsonStr)
            towerNames.clear(); towerRoomCounts.clear(); towerRoomNames.clear()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                towerNames.add(obj.optString("name", "Tower ${i + 1}"))
                val rCount = obj.optInt("room_count", 0)
                towerRoomCounts.add(rCount)
                val namesArr = obj.optJSONArray("room_names")
                val namesList = mutableListOf<String>()
                if (namesArr != null) { for (j in 0 until namesArr.length()) { namesList.add(namesArr.getString(j)) } }
                towerRoomNames.add(namesList)
            }
        } catch (e: Exception) { e.printStackTrace() }
    }

    private fun loadBrandingAssets() {
        val companyName = sharedPreferences.getString("COMPANY_NAME", getString(R.string.company_name))
        // Display Company Name as the main identity (Username)
        findViewById<TextView>(R.id.tvCompanyName).text = companyName
        
        try {
            val inputStream = assets.open("logo.png")
            val bitmap = BitmapFactory.decodeStream(inputStream)
            findViewById<ImageView>(R.id.ivLogo)?.setImageBitmap(bitmap)
        } catch (e: Exception) { e.printStackTrace() }
        
        try {
            val inputStream = assets.open("bg.png")
            val bitmap = BitmapFactory.decodeStream(inputStream)
            findViewById<ImageView>(R.id.bgImageView).setImageBitmap(bitmap)
        } catch (e: Exception) { e.printStackTrace() }
    }

    private fun applyOrientationSettings() {
        val rootLayout = findViewById<LinearLayout>(R.id.controlRootLayout) ?: return
        val verticalContainer = findViewById<LinearLayout>(R.id.verticalContainer) ?: return
        val horizontalContainer = findViewById<LinearLayout>(R.id.horizontalContainer) ?: return
        
        val isVerticalLayout = configOrientation == "left" || configOrientation == "right"
        
        if (isVerticalLayout) {
            verticalContainer.visibility = View.VISIBLE
            horizontalContainer.visibility = View.GONE
            
            val mainScrollView = findViewById<ScrollView>(R.id.mainScrollView) ?: return
            val subScrollView = findViewById<ScrollView>(R.id.subScrollView) ?: return
            
            verticalContainer.removeAllViews()
            
            if (configOrientation == "right") {
                rootLayout.gravity = Gravity.END or Gravity.CENTER_VERTICAL
                verticalContainer.gravity = Gravity.END
                verticalContainer.addView(subScrollView)
                verticalContainer.addView(mainScrollView)
                findViewById<LinearLayout>(R.id.mainColumnContainer)?.gravity = Gravity.END
                findViewById<LinearLayout>(R.id.subColumnContainer)?.gravity = Gravity.END
            } else {
                rootLayout.gravity = Gravity.START or Gravity.CENTER_VERTICAL
                verticalContainer.gravity = Gravity.START
                verticalContainer.addView(mainScrollView)
                verticalContainer.addView(subScrollView)
                findViewById<LinearLayout>(R.id.mainColumnContainer)?.gravity = Gravity.START
                findViewById<LinearLayout>(R.id.subColumnContainer)?.gravity = Gravity.START
            }
            
            activeMainContainer = findViewById(R.id.mainColumnContainer)
            activeSubContainer = findViewById(R.id.subColumnContainer)
            
        } else {
            verticalContainer.visibility = View.GONE
            horizontalContainer.visibility = View.VISIBLE
            
            val mainHorizontalScrollView = findViewById<HorizontalScrollView>(R.id.mainHorizontalScrollView) ?: return
            val subHorizontalScrollView = findViewById<HorizontalScrollView>(R.id.subHorizontalScrollView) ?: return
            
            horizontalContainer.removeAllViews()
            
            if (configOrientation == "bottom") {
                rootLayout.gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
                horizontalContainer.gravity = Gravity.BOTTOM
                horizontalContainer.addView(subHorizontalScrollView)
                horizontalContainer.addView(mainHorizontalScrollView)
                findViewById<LinearLayout>(R.id.mainRowContainer)?.gravity = Gravity.BOTTOM
                findViewById<LinearLayout>(R.id.subRowContainer)?.gravity = Gravity.BOTTOM
            } else {
                rootLayout.gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
                horizontalContainer.gravity = Gravity.TOP
                horizontalContainer.addView(mainHorizontalScrollView)
                horizontalContainer.addView(subHorizontalScrollView)
                findViewById<LinearLayout>(R.id.mainRowContainer)?.gravity = Gravity.TOP
                findViewById<LinearLayout>(R.id.subRowContainer)?.gravity = Gravity.TOP
            }
            
            activeMainContainer = findViewById(R.id.mainRowContainer)
            activeSubContainer = findViewById(R.id.subRowContainer)
        }
    }

    override fun onResume() { super.onResume(); pollingHandler.post(pollingRunnable) }
    override fun onPause() { super.onPause(); pollingHandler.removeCallbacks(pollingRunnable) }

    private fun updateConnectionStatus(isOnline: Boolean) {
        if (isCurrentlyOnline == isOnline) return
        isCurrentlyOnline = isOnline
        runOnUiThread { findViewById<TextView>(R.id.tvStatusDot)?.text = if (isOnline) "🟢" else "🔴" }
    }

    private fun getTowerStartId(towerIndex: Int): Int {
        var startId = 0
        for (i in 0 until towerIndex) { startId += towerRoomCounts[i] }
        return startId
    }

    private fun showRenameDialog(key: String, defaultName: String, onSaved: () -> Unit) {
        val input = EditText(this); input.inputType = InputType.TYPE_CLASS_TEXT; input.setText(sharedPreferences.getString(key, defaultName))
        AlertDialog.Builder(this).setTitle("Rename").setView(input).setPositiveButton("Save") { _, _ ->
            val newName = input.text.toString()
            if (newName.isNotBlank()) { sharedPreferences.edit().putString(key, newName).apply(); onSaved() }
        }.setNegativeButton("Cancel", null).show()
    }

    private fun renderMainMenu() {
        calculateUniformButtonWidth()
        activeMainContainer.removeAllViews()

        if (enableMasterKey) {
            val btnMaster = createStyledButton("MASTER", isMasterOn, "MASTER")
            btnMaster.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                isMasterOn = !isMasterOn
                repeat(totalRelays) { i -> relayStates[i] = isMasterOn }
                
                // Master button iterates through all relays sequentially on a single thread to prevent ESP32 overload
                thread {
                    repeat(totalRelays) { relayId ->
                        val slaveId = (relayId / 16) + 1
                        val channel = (relayId % 16) + 1
                        sendRelayCommandSync(slaveId, channel, isMasterOn)
                        Thread.sleep(50) // 50ms delay between requests
                    }
                }
                
                renderMainMenu()
            }
            activeMainContainer.addView(btnMaster)
        }
        
        repeat(numTowers) { i -> 
            activeMainContainer.addView(createTowerButton(i))
        }
        
        val directStartId = getTowerStartId(numTowers)
        repeat(numDirect) { i ->
            val relayId = directStartId + i
            val defaultName = "DIRECT ${i + 1}"
            val customName = sharedPreferences.getString("RELAY_NAME_$relayId", defaultName) ?: defaultName
            val btnDirect = createStyledButton(customName, relayStates[relayId], "DIRECT")
            btnDirect.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                relayStates[relayId] = !relayStates[relayId]; checkMasterSync()
                updateButtonAppearance(btnDirect, customName, relayStates[relayId], "DIRECT")
                val slaveId = (relayId / 16) + 1
                val channel = (relayId % 16) + 1
                sendRelayCommand(slaveId, channel, relayStates[relayId])
            }
            btnDirect.setOnLongClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                showRenameDialog("RELAY_NAME_$relayId", defaultName) { renderMainMenu() }
                true
            }
            activeMainContainer.addView(btnDirect)
        }

        val subScrollView = findViewById<ScrollView>(R.id.subScrollView)
        val subHorizontalScrollView = findViewById<HorizontalScrollView>(R.id.subHorizontalScrollView)
        val isVerticalLayout = configOrientation == "left" || configOrientation == "right"
        
        if (activeTowerIndex != null) {
            renderTowerMenu(activeTowerIndex!!)
            if (isVerticalLayout) {
                subScrollView?.visibility = View.VISIBLE
                subHorizontalScrollView?.visibility = View.GONE
            } else {
                subScrollView?.visibility = View.GONE
                subHorizontalScrollView?.visibility = View.VISIBLE
            }
        } else {
            activeSubContainer.removeAllViews()
            subScrollView?.visibility = View.GONE
            subHorizontalScrollView?.visibility = View.GONE
        }
    }

    private fun createTowerButton(towerIndex: Int): View {
        val isExpanded = (activeTowerIndex == towerIndex)
        val defaultName = towerNames.getOrNull(towerIndex) ?: "TOWER ${('A' + towerIndex)}"
        val customName = sharedPreferences.getString("TOWER_NAME_$towerIndex", defaultName) ?: defaultName
        val startId = getTowerStartId(towerIndex)
        val roomCount = towerRoomCounts.getOrNull(towerIndex) ?: 0
        var isTowerOn = true
        if (roomCount > 0) { for (room in 0 until roomCount) { if (!relayStates[startId + room]) { isTowerOn = false; break } } } else { isTowerOn = false }

        val scale = resources.displayMetrics.density
        val btnHeight = (32 * scale).toInt()
        val marginV = (3 * scale).toInt()
        val marginH = (8 * scale).toInt()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(uniformButtonWidthPx, btnHeight).apply { setMargins(marginH, marginV, marginH, marginV) }
            background = GradientDrawable().apply { shape = GradientDrawable.RECTANGLE; cornerRadius = 12f; setColor(if (isTowerOn) "#4CAF50".toColorInt() else "#F44336".toColorInt()) }
        }
        val btnToggle = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            gravity = Gravity.CENTER; text = customName; setTextColor(Color.WHITE); textSize = 12f; isAllCaps = true
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                val newState = !isTowerOn
                
                // 1. Update the state array immediately on the UI thread for instant response
                repeat(roomCount) { room ->
                    val relayId = startId + room
                    relayStates[relayId] = newState
                }
                checkMasterSync()
                renderMainMenu()
                
                // 2. Tower button iterates through all rooms sequentially on a single background thread to prevent ESP32 overload
                thread {
                    repeat(roomCount) { room -> 
                        val relayId = startId + room
                        val slaveId = (relayId / 16) + 1
                        val channel = (relayId % 16) + 1
                        sendRelayCommandSync(slaveId, channel, newState)
                        Thread.sleep(50) // 50ms delay between requests
                    }
                }
            }
            setOnLongClickListener { it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); showRenameDialog("TOWER_NAME_$towerIndex", defaultName) { renderMainMenu() }; true }
        }
        val btnCaret = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams((20 * scale).toInt(), ViewGroup.LayoutParams.MATCH_PARENT)
            gravity = Gravity.CENTER; text = if (isExpanded) "▼" else (if (configOrientation == "right") "◀" else "▶"); setTextColor(Color.WHITE); textSize = 12f
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                if (activeTowerIndex == towerIndex) { 
                    activeTowerIndex = null 
                } else { 
                    activeTowerIndex = towerIndex 
                }
                renderMainMenu()
            }
        }
        
        if (configOrientation == "right") {
            container.addView(btnCaret)
            container.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(2, (24 * scale).toInt()).apply { setMargins(0, 4, 0, 4) }; setBackgroundColor(Color.parseColor("#33FFFFFF")) })
            container.addView(btnToggle)
        } else {
            container.addView(btnToggle)
            container.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(2, (24 * scale).toInt()).apply { setMargins(0, 4, 0, 4) }; setBackgroundColor(Color.parseColor("#33FFFFFF")) })
            container.addView(btnCaret)
        }

        return container
    }

    private fun renderTowerMenu(towerIndex: Int) {
        activeSubContainer.removeAllViews()
        val towerName = sharedPreferences.getString("TOWER_NAME_$towerIndex", towerNames.getOrNull(towerIndex) ?: "TOWER")
        val startId = getTowerStartId(towerIndex)
        val roomCount = towerRoomCounts.getOrNull(towerIndex) ?: 0
        val roomNamesList = towerRoomNames.getOrNull(towerIndex) ?: emptyList()

        val tvTitle = TextView(this).apply {
            text = "ROOMS: $towerName"
            setTextColor(Color.WHITE)
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            val scale = resources.displayMetrics.density
            setPadding((16 * scale).toInt(), (8 * scale).toInt(), (16 * scale).toInt(), (4 * scale).toInt())
            gravity = when (configOrientation) {
                "right" -> Gravity.END
                "left" -> Gravity.START
                "bottom" -> Gravity.BOTTOM or Gravity.CENTER_VERTICAL
                "top" -> Gravity.TOP or Gravity.CENTER_VERTICAL
                else -> Gravity.START
            }
        }
        activeSubContainer.addView(tvTitle)
        
        repeat(roomCount) { room ->
            val relayId = startId + room
            val defaultName = roomNamesList.getOrNull(room) ?: "ROOM ${room + 1}"
            val customName = sharedPreferences.getString("RELAY_NAME_$relayId", defaultName) ?: defaultName
            val btnRoom = createStyledButton(customName, relayStates[relayId], "ROOM")
            btnRoom.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                relayStates[relayId] = !relayStates[relayId]
                checkMasterSync()
                renderMainMenu()
                val slaveId = (relayId / 16) + 1
                val channel = (relayId % 16) + 1
                sendRelayCommand(slaveId, channel, relayStates[relayId])
            }
            btnRoom.setOnLongClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                showRenameDialog("RELAY_NAME_$relayId", defaultName) { renderMainMenu() }
                true
            }
            activeSubContainer.addView(btnRoom)
        }
    }

    private fun createStyledButton(text: String, isOn: Boolean, type: String): Button {
        val button = Button(this)
        val scale = resources.displayMetrics.density
        val ch = 32 * scale
        val cmV = 3 * scale
        val cmH = (8 * scale).toInt()
        button.layoutParams = LinearLayout.LayoutParams(uniformButtonWidthPx, ch.toInt()).apply { setMargins(cmH, cmV.toInt(), cmH, cmV.toInt()) }
        button.setPadding(0, 0, 0, 0)
        button.minHeight = 0
        button.minimumHeight = 0
        button.textSize = 12f
        button.isAllCaps = true
        updateButtonAppearance(button, text, isOn, type)

        return button
    }

    private fun updateButtonAppearance(button: Button, baseText: String, isOn: Boolean, type: String) {
        button.text = baseText
        button.background = GradientDrawable().apply { shape = GradientDrawable.RECTANGLE; cornerRadius = 12f; setColor(if (isOn) "#4CAF50".toColorInt() else "#F44336".toColorInt()) }
        button.setTextColor(Color.WHITE)
    }

    private fun calculateUniformButtonWidth() {
        val scale = resources.displayMetrics.density
        val scaledDensity = resources.displayMetrics.scaledDensity
        val paint = Paint().apply {
            textSize = 12f * scaledDensity
            typeface = Typeface.DEFAULT_BOLD
        }
        
        var maxVal = 80f * scale // Minimum button width of 80dp
        
        // 1. Master Key
        if (enableMasterKey) {
            val w = paint.measureText("MASTER") + 16f * scale
            if (w > maxVal) maxVal = w
        }
        
        // 2. Towers
        repeat(numTowers) { i ->
            val defaultName = towerNames.getOrNull(i) ?: "TOWER ${('A' + i)}"
            val customName = sharedPreferences.getString("TOWER_NAME_$i", defaultName) ?: defaultName
            val w = paint.measureText(customName.uppercase()) + 38f * scale // caret space + small padding
            if (w > maxVal) maxVal = w
        }
        
        // 3. Direct Relays
        val directStartId = getTowerStartId(numTowers)
        repeat(numDirect) { i ->
            val relayId = directStartId + i
            val defaultName = "DIRECT ${i + 1}"
            val customName = sharedPreferences.getString("RELAY_NAME_$relayId", defaultName) ?: defaultName
            val w = paint.measureText(customName.uppercase()) + 16f * scale
            if (w > maxVal) maxVal = w
        }
        
        // 4. Rooms (from all towers)
        repeat(numTowers) { i ->
            val roomCount = towerRoomCounts.getOrNull(i) ?: 0
            val roomNamesList = towerRoomNames.getOrNull(i) ?: emptyList()
            val startId = getTowerStartId(i)
            repeat(roomCount) { room ->
                val relayId = startId + room
                val defaultName = roomNamesList.getOrNull(room) ?: "ROOM ${room + 1}"
                val customName = sharedPreferences.getString("RELAY_NAME_$relayId", defaultName) ?: defaultName
                val w = paint.measureText(customName.uppercase()) + 16f * scale
                if (w > maxVal) maxVal = w
            }
        }
        
        uniformButtonWidthPx = maxVal.toInt()
    }

    private fun checkMasterSync() { if (totalRelays > 0) isMasterOn = relayStates.all { it } }
    private fun sendRelayCommand(slave: Int, ch: Int, isOn: Boolean) = thread { sendRelayCommandSync(slave, ch, isOn) }
    private fun sendRelayCommandSync(slave: Int, ch: Int, isOn: Boolean) {
        val u = "http://$espIpAddress/relay?slave=$slave&ch=$ch&state=${if (isOn) "1" else "0"}"
        try { with(URL(u).openConnection() as HttpURLConnection) { connectTimeout = 1500; requestMethod = "GET"; responseCode; disconnect() } } catch (e: Exception) {}
    }
    private fun fetchHardwareStatus() = thread {
        try {
            // Using a dummy relay call to check if the ESP32 is reachable
            with(URL("http://$espIpAddress/relay?slave=999&ch=0&state=0").openConnection() as HttpURLConnection) {
                connectTimeout = 1500; requestMethod = "GET"
                val isOnline = responseCode == 200 || responseCode == 400
                runOnUiThread { updateConnectionStatus(isOnline) }
                disconnect()
            }
        } catch (e: Exception) { runOnUiThread { updateConnectionStatus(false) } }
    }

    private fun initiateWifiAutoConnection() {
        val ssid = sharedPreferences.getString("WIFI_SSID", "UrbanArchTech_Net") ?: "UrbanArchTech_Net"
        val pass = sharedPreferences.getString("WIFI_PASS", "12345678") ?: "12345678"
        val espIp = sharedPreferences.getString("ESP_IP", "192.168.4.1") ?: "192.168.4.1"

        // Show connecting card
        wifiStatusEmoji.text = "📡"
        wifiStatusTitle.text = "Connecting System"
        wifiStatusMessage.text = "Connecting to Wi-Fi:\n$ssid"
        wifiStatusCard.visibility = View.VISIBLE
        isWifiConnecting = true

        // First check if already connected and reachable (highly responsive design!)
        thread {
            try {
                val url = URL("http://$espIp/relay?slave=999&ch=0&state=0")
                val conn = url.openConnection() as HttpURLConnection
                conn.connectTimeout = 1500
                val connected = conn.responseCode == 200 || conn.responseCode == 400
                if (connected) {
                    runOnUiThread {
                        showConnectionSuccess(ssid)
                    }
                    return@thread
                }
            } catch (e: Exception) {
                // Not reachable immediately, proceed to request Wi-Fi connection
            }

            // Attempt to connect to Wi-Fi programmatically
            runOnUiThread {
                attemptWifiConnection(ssid, pass)
            }
        }
    }

    private fun attemptWifiConnection(ssid: String, pass: String) {
        try {
            val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            
            // Enable Wi-Fi if disabled
            if (!wifiManager.isWifiEnabled) {
                try {
                    wifiManager.isWifiEnabled = true
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val builder = WifiNetworkSpecifier.Builder()
                    .setSsid(ssid)
                
                // Android Q+ throws exception if passphrase is set but shorter than 8 characters.
                // We handle this gracefully here.
                if (pass.length >= 8) {
                    builder.setWpa2Passphrase(pass)
                }

                val specifier = builder.build()

                val request = NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .setNetworkSpecifier(specifier)
                    .build()

                val connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                
                // Set a timeout handler in case it never connects
                val connectionTimeoutHandler = Handler(Looper.getMainLooper())
                val timeoutRunnable = Runnable {
                    if (isWifiConnecting) {
                        showConnectionFailure("Connection Timed Out")
                    }
                }
                connectionTimeoutHandler.postDelayed(timeoutRunnable, 6000)

                connectivityManager.requestNetwork(request, object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        super.onAvailable(network)
                        connectionTimeoutHandler.removeCallbacks(timeoutRunnable)
                        try {
                            connectivityManager.bindProcessToNetwork(network)
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                        
                        // Verify if ESP32 IP is reachable now
                        verifyEspConnection(ssid)
                    }

                    override fun onUnavailable() {
                        super.onUnavailable()
                        connectionTimeoutHandler.removeCallbacks(timeoutRunnable)
                        runOnUiThread { showConnectionFailure("Unavailable") }
                    }
                })
            } else {
                // Legacy Android (API < 29)
                try {
                    val wifiConfig = WifiConfiguration().apply {
                        SSID = "\"$ssid\""
                        preSharedKey = "\"$pass\""
                    }
                    val netId = wifiManager.addNetwork(wifiConfig)
                    if (netId != -1) {
                        wifiManager.disconnect()
                        wifiManager.enableNetwork(netId, true)
                        wifiManager.reconnect()
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }

                // Verify after 3 seconds
                Handler(Looper.getMainLooper()).postDelayed({
                    verifyEspConnection(ssid)
                }, 3000)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            runOnUiThread {
                showConnectionFailure("Error: ${e.localizedMessage ?: "Unknown error"}")
            }
        }
    }

    private fun verifyEspConnection(ssid: String) {
        thread {
            val espIp = sharedPreferences.getString("ESP_IP", "192.168.4.1") ?: "192.168.4.1"
            var success = false
            // Try to ping the ESP32 up to 3 times with a short interval
            for (i in 1..3) {
                try {
                    val url = URL("http://$espIp/relay?slave=999&ch=0&state=0")
                    val conn = url.openConnection() as HttpURLConnection
                    conn.connectTimeout = 1500
                    if (conn.responseCode == 200 || conn.responseCode == 400) {
                        success = true
                        break
                    }
                } catch (e: Exception) {
                    // Try again after short delay
                    Thread.sleep(800)
                }
            }

            runOnUiThread {
                if (success) {
                    showConnectionSuccess(ssid)
                } else {
                    showConnectionFailure("No response from $espIp")
                }
            }
        }
    }

    private fun showConnectionSuccess(ssid: String) {
        isWifiConnecting = false
        wifiStatusEmoji.text = "✅"
        wifiStatusTitle.text = "System Connected"
        wifiStatusMessage.text = "Successfully connected to:\n$ssid"
    }

    private fun showConnectionFailure(reason: String) {
        isWifiConnecting = false
        wifiStatusEmoji.text = "❌"
        wifiStatusTitle.text = "Connection Failed"
        wifiStatusMessage.text = "Could not connect to system Wi-Fi.\n$reason"
    }
}