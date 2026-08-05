package com.vimalasriram.ledger

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.DialogInterface
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat
import androidx.core.view.updateLayoutParams
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream
import java.io.File

/**
 * Hosts the ledger UI. The interface itself is the HTML/CSS/JS in
 * `assets/index.html`; this activity supplies the three things a web page
 * cannot do for itself on Android: durable local storage (via [LedgerBridge]),
 * native confirm/alert dialogs, and edge-to-edge window fitting.
 */
class MainActivity : ComponentActivity() {

    private lateinit var webView: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)

        applyWindowInsets()
        webView = findViewById(R.id.webview)
        configureWebView()

        // The bundled page is served over https://appassets.androidplatform.net/
        // rather than file:// so it runs on a real secure origin.
        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        webView.webViewClient = LedgerWebViewClient(assetLoader)
        webView.webChromeClient = LedgerWebChromeClient()

        val store = LedgerStore(File(filesDir, LEDGER_DIR))
        webView.addJavascriptInterface(LedgerBridge(store), LedgerBridge.NAME)

        if (savedInstanceState == null || webView.restoreState(savedInstanceState) == null) {
            webView.loadUrl(LEDGER_URL)
        }

        installBackHandler()
    }

    private fun configureWebView() = with(webView.settings) {
        javaScriptEnabled = true
        // The page's own state lives in LedgerStore; DOM storage is on only so
        // the same asset can run unmodified in a desktop browser during dev.
        domStorageEnabled = true

        allowFileAccess = false
        allowContentAccess = false
        setSupportZoom(false)
        builtInZoomControls = false
        displayZoomControls = false
        setGeolocationEnabled(false)

        // The ledger is a light, paper-coloured design. Opting out of
        // algorithmic darkening keeps it legible under a dark system theme
        // instead of letting WebView invert the palette.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(this, false)
        }
    }

    /**
     * Sizes the two scrims so the status bar continues the dark ledger header
     * and the gesture bar continues the paper, while the WebView itself always
     * occupies exactly the free space between them.
     */
    private fun applyWindowInsets() {
        val root = findViewById<View>(R.id.root)
        val statusScrim = findViewById<View>(R.id.status_scrim)
        val navScrim = findViewById<View>(R.id.nav_scrim)

        WindowCompat.getInsetsController(window, root).apply {
            isAppearanceLightStatusBars = false   // dark ink behind the status bar
            isAppearanceLightNavigationBars = true // light paper behind the gesture bar
        }

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())

            statusScrim.updateLayoutParams { height = bars.top }
            // When the keyboard is up it replaces the navigation bar as the
            // thing we must keep clear of.
            navScrim.updateLayoutParams { height = maxOf(bars.bottom, ime.bottom) }
            root.setPadding(bars.left, 0, bars.right, 0)

            WindowInsetsCompat.CONSUMED
        }
    }

    /**
     * Back moves to the Budget tab first and only then leaves the app, which is
     * what the tab strip leads people to expect on Android. The page exposes
     * [BACK_HOOK] and reports whether it handled the press.
     */
    private fun installBackHandler() {
        val callback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                webView.evaluateJavascript(BACK_HOOK) { result ->
                    if (result != "true") {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        }
        onBackPressedDispatcher.addCallback(this, callback)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::webView.isInitialized) webView.saveState(outState)
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            // Detach before destroying: a WebView still attached to the window
            // can call back into a half-torn-down activity.
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.webChromeClient = null
            webView.removeJavascriptInterface(LedgerBridge.NAME)
            webView.destroy()
        }
        super.onDestroy()
    }

    /** Serves the bundled ledger and refuses to navigate anywhere else. */
    private class LedgerWebViewClient(
        private val assetLoader: WebViewAssetLoader
    ) : WebViewClient() {

        override fun shouldInterceptRequest(
            view: WebView,
            request: WebResourceRequest
        ): WebResourceResponse {
            // Anything the asset loader does not recognise (WebView probes for
            // /favicon.ico, for one) is answered locally with a 404. Returning
            // null would instead let WebView attempt a real network fetch.
            return assetLoader.shouldInterceptRequest(request.url) ?: notFound()
        }

        private fun notFound() = WebResourceResponse(
            "text/plain", "utf-8", 404, "Not Found",
            emptyMap(), ByteArrayInputStream(ByteArray(0))
        )

        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest
        ): Boolean {
            // The app holds no INTERNET permission and has nowhere else to go;
            // swallow any navigation that leaves the bundled page.
            return request.url.toString() != LEDGER_URL
        }
    }

    /**
     * The ledger uses `confirm()` before deleting an expense. WebView shows
     * nothing for JS dialogs unless the host renders them, so back these with
     * real Android dialogs.
     */
    private inner class LedgerWebChromeClient : WebChromeClient() {

        override fun onJsAlert(
            view: WebView, url: String, message: String, result: JsResult
        ): Boolean {
            if (isFinishing || isDestroyed) {
                result.cancel()
                return true
            }
            AlertDialog.Builder(this@MainActivity)
                .setMessage(message)
                .setPositiveButton(R.string.dialog_ok) { _, _ -> result.confirm() }
                .setOnCancelListener { result.cancel() }
                .show()
            return true
        }

        override fun onJsConfirm(
            view: WebView, url: String, message: String, result: JsResult
        ): Boolean {
            if (isFinishing || isDestroyed) {
                result.cancel()
                return true
            }
            AlertDialog.Builder(this@MainActivity)
                .setMessage(message)
                .setPositiveButton(R.string.dialog_ok) { _, _ -> result.confirm() }
                .setNegativeButton(R.string.dialog_cancel) { _, _ -> result.cancel() }
                .setOnCancelListener { _: DialogInterface -> result.cancel() }
                .show()
            return true
        }
    }

    companion object {
        private const val LEDGER_DIR = "ledger"
        private const val LEDGER_URL =
            "https://appassets.androidplatform.net/assets/index.html"

        /** Returns "true" when the page consumed the press. */
        private const val BACK_HOOK =
            "(typeof window.btHandleBack === 'function') ? window.btHandleBack() : false"
    }
}
