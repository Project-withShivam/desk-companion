package com.orbit.app

import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Network
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.orbit.character.PuffySheet
import java.io.File

class MainActivity : ComponentActivity() {
    private lateinit var link: Link
    private var wifiLock: WifiManager.WifiLock? = null

    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = link.nudge()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLog.open(File(filesDir, "orbit.log"))
        link = (application as OrbitApp).link
        // The screen never sleeps while Puffy is in front, charging or not (the user's request).
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (savedInstanceState == null) {
            val m = resources.displayMetrics
            val size = windowManager.defaultDisplay.let { d -> android.graphics.Point().also { d.getRealSize(it) } }
            AppLog.add("Puffy ${BuildConfig.VERSION_NAME} ${BuildConfig.BUILD_TYPE}, Android ${Build.VERSION.RELEASE} " +
                "(API ${Build.VERSION.SDK_INT}), ${Build.MODEL}")
            AppLog.add("Screen ${size.x} x ${size.y}, density ${m.densityDpi}, " +
                "${(size.x / m.density).toInt()} x ${(size.y / m.density).toInt()} dp, ${Build.SUPPORTED_ABIS.firstOrNull()}")
        }
        // Debug builds only: pictures of the character, to compare with the reference page.
        if (BuildConfig.DEBUG && intent.getBooleanExtra("puffySheet", false)) writePuffySheets()
        val app = application as OrbitApp
        setContent {
            OrbitScreen(link, app.weather, app.look, app.planner, app.discover, app.mind, lastTouch = { touched }) { level ->
                window.attributes = window.attributes.apply { screenBrightness = level }
            }
        }
    }

    private fun writePuffySheets() {
        mapOf("puffy-moods" to PuffySheet.moods(this), "puffy-icon" to PuffySheet.icon(this, 432)).forEach { (name, picture) ->
            File(getExternalFilesDir(null), "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private var touched = SystemClock.elapsedRealtime()

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        touched = SystemClock.elapsedRealtime()
        return super.dispatchTouchEvent(event)
    }

    override fun onStart() {
        super.onStart()
        touched = SystemClock.elapsedRealtime()
        // Keeps Wi-Fi out of power saving, which adds delay. Held only while ORBIT is on screen.
        val mode = if (Build.VERSION.SDK_INT >= 34) WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        else @Suppress("DEPRECATION") WifiManager.WIFI_MODE_FULL_HIGH_PERF
        wifiLock = (applicationContext.getSystemService(WIFI_SERVICE) as WifiManager)
            .createWifiLock(mode, "orbit:screen").apply { setReferenceCounted(false); acquire() }
        (getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager).registerDefaultNetworkCallback(network)
        link.start()
    }

    override fun onStop() {
        link.stop()
        (getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager).unregisterNetworkCallback(network)
        wifiLock?.release()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        window.decorView.post(::fullScreen)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) fullScreen()
    }

    private fun fullScreen() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}
