package com.godotnight.ourgames

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var webView: WebView
    private lateinit var root: FrameLayout

    private val siteHost = "ourgame.enzonic.dev"

    private val audioPermissionCode = 101
    private val locationPermissionCode = 102
    private val notificationPermissionCode = 103
    private val fileChooserCode = 104

    private var pendingPermissionRequest: PermissionRequest? = null
    private var pendingGeoCallback: GeolocationPermissions.Callback? = null
    private var pendingGeoOrigin: String? = null
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    private fun showMessage(message: String) {
        runOnUiThread {
            Toast.makeText(
                this,
                message,
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun enterImmersiveMode() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        )

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun isTrustedOrigin(origin: String): Boolean {
        return try {
            val uri = Uri.parse(origin)
            uri.scheme == "https" && uri.host == siteHost
        } catch (_: Exception) {
            false
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.setBackgroundDrawableResource(android.R.color.black)
        enterImmersiveMode()

        root = FrameLayout(this)
        webView = WebView(this)

        root.addView(
            webView,
            FrameLayout.LayoutParams(-1, -1)
        )

        val splash = ImageView(this).apply {
            setImageResource(R.drawable.ourgames_splash)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.rgb(5, 5, 27))
            layoutParams = FrameLayout.LayoutParams(-1, -1)
        }

        root.addView(splash)
        setContentView(root)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadsImagesAutomatically = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            setGeolocationEnabled(true)
        }

        webView.webChromeClient = object : WebChromeClient() {

            // Microphone permission with diagnostics
            override fun onPermissionRequest(request: PermissionRequest) {
                runOnUiThread {

                    val origin = request.origin.toString()
                    val resources = request.resources.toList()

                    Log.d(
                        "OurGamesMic",
                        "Origin: $origin | Resources: $resources"
                    )

                    showMessage(
                        "Mic request\n$origin\n${resources.joinToString()}"
                    )

                    if (!isTrustedOrigin(origin)) {
                        Log.e("OurGamesMic", "Rejected: untrusted origin")
                        showMessage("Mic denied: untrusted website")
                        request.deny()
                        return@runOnUiThread
                    }

                    val audioResources = request.resources.filter {
                        it == PermissionRequest.RESOURCE_AUDIO_CAPTURE
                    }

                    if (audioResources.isEmpty()) {
                        Log.e("OurGamesMic", "Rejected: no audio resource")
                        showMessage("Mic denied: no audio requested")
                        request.deny()
                        return@runOnUiThread
                    }

                    if (
                        checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        try {
                            request.grant(
                                audioResources.toTypedArray()
                            )

                            Log.d("OurGamesMic", "Microphone granted")
                            showMessage("OurGames: Microphone allowed")

                        } catch (e: Exception) {
                            Log.e("OurGamesMic", "Grant error", e)
                            showMessage("Mic grant error: ${e.message}")
                        }

                    } else {
                        pendingPermissionRequest?.deny()
                        pendingPermissionRequest = request

                        Log.d(
                            "OurGamesMic",
                            "Waiting for Android microphone permission"
                        )

                        requestPermissions(
                            arrayOf(Manifest.permission.RECORD_AUDIO),
                            audioPermissionCode
                        )
                    }
                }
            }

            override fun onPermissionRequestCanceled(
                request: PermissionRequest
            ) {
                if (pendingPermissionRequest == request) {
                    pendingPermissionRequest = null
                }

                Log.d("OurGamesMic", "Permission request canceled")
            }

            // Website location permission
            override fun onGeolocationPermissionsShowPrompt(
                origin: String,
                callback: GeolocationPermissions.Callback
            ) {
                if (!isTrustedOrigin(origin)) {
                    callback.invoke(origin, false, false)
                    return
                }

                val fineGranted =
                    checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
                        PackageManager.PERMISSION_GRANTED

                val coarseGranted =
                    checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
                        PackageManager.PERMISSION_GRANTED

                if (fineGranted || coarseGranted) {
                    callback.invoke(origin, true, false)
                } else {
                    pendingGeoOrigin = origin
                    pendingGeoCallback = callback

                    requestPermissions(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        ),
                        locationPermissionCode
                    )
                }
            }

            // Select images and files
            override fun onShowFileChooser(
                webView: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {

                fileCallback?.onReceiveValue(null)
                fileCallback = callback

                return try {
                    val intent = params.createIntent()
                    startActivityForResult(intent, fileChooserCode)
                    true
                } catch (_: Exception) {
                    fileCallback?.onReceiveValue(null)
                    fileCallback = null
                    false
                }
            }
        }

        webView.webViewClient = object : WebViewClient() {

            override fun onPageFinished(view: WebView, url: String) {
                splash.animate()
                    .alpha(0f)
                    .setDuration(250)
                    .withEndAction {
                        if (splash.parent == root) {
                            root.removeView(splash)
                        }
                    }
                    .start()

                if (Build.VERSION.SDK_INT >= 33) {
                    webView.postDelayed({
                        if (
                            checkSelfPermission(
                                Manifest.permission.POST_NOTIFICATIONS
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            requestPermissions(
                                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                                notificationPermissionCode
                            )
                        }
                    }, 1500)
                }
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {

                val uri = request.url

                return if (
                    uri.scheme == "https" &&
                    uri.host == siteHost
                ) {
                    false
                } else {
                    try {
                        startActivity(
                            Intent(Intent.ACTION_VIEW, uri)
                        )
                    } catch (_: Exception) {
                    }

                    true
                }
            }
        }

        if (savedInstanceState == null) {
            webView.loadUrl("https://ourgame.enzonic.dev/")
        } else {
            webView.restoreState(savedInstanceState)
        }
    }

    @Deprecated("Deprecated in Android API")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        when (requestCode) {

            audioPermissionCode -> {
                val request = pendingPermissionRequest
                pendingPermissionRequest = null

                val granted =
                    checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED

                if (granted) {
                    try {
                        request?.grant(
                            arrayOf(
                                PermissionRequest.RESOURCE_AUDIO_CAPTURE
                            )
                        )

                        Log.d("OurGamesMic", "Android permission granted")
                        showMessage("Android microphone permission granted")

                    } catch (e: Exception) {
                        Log.e("OurGamesMic", "Permission result error", e)
                        showMessage("Mic error: ${e.message}")
                    }

                } else {
                    request?.deny()
                    Log.e("OurGamesMic", "Android permission denied")
                    showMessage("Android microphone permission denied")
                }
            }

            locationPermissionCode -> {
                val origin = pendingGeoOrigin
                val callback = pendingGeoCallback

                pendingGeoOrigin = null
                pendingGeoCallback = null

                val granted =
                    checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
                        PackageManager.PERMISSION_GRANTED ||
                    checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
                        PackageManager.PERMISSION_GRANTED

                if (origin != null && callback != null) {
                    callback.invoke(origin, granted, false)
                }
            }
        }
    }

    @Deprecated("Deprecated in Android API")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == fileChooserCode) {
            val callback = fileCallback
            fileCallback = null

            val results = if (resultCode == RESULT_OK && data != null) {
                WebChromeClient.FileChooserParams.parseResult(
                    resultCode,
                    data
                )
            } else {
                null
            }

            callback?.onReceiveValue(results)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)

        if (hasFocus) {
            enterImmersiveMode()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        webView.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        pendingPermissionRequest?.deny()
        pendingPermissionRequest = null

        pendingGeoCallback?.invoke(
            pendingGeoOrigin ?: "",
            false,
            false
        )

        pendingGeoCallback = null
        pendingGeoOrigin = null

        fileCallback?.onReceiveValue(null)
        fileCallback = null

        if (::webView.isInitialized) {
            webView.destroy()
        }

        super.onDestroy()
    }

    @Deprecated("Deprecated in Android API")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }
}
