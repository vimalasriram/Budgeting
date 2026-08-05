package com.vimalasriram.ledger

import android.util.Log
import android.webkit.JavascriptInterface
import org.json.JSONObject

/**
 * The native half of `window.storage`, injected into the WebView under the name
 * [NAME]. The JavaScript half lives in `assets/index.html` and wraps these calls
 * in promises so the ledger's existing `await window.storage.get(...)` code runs
 * unchanged.
 *
 * Every method returns a JSON envelope rather than throwing, because exceptions
 * crossing the JavaScript bridge are flattened into an opaque failure. The
 * shapes are:
 *
 *   get -> {"ok":true,"value":"<stored string>"}   value is null when unset
 *   set -> {"ok":true}
 *   any -> {"ok":false,"error":"<message>"}
 *
 * Note: these methods run on the WebView's JavaBridge thread, not the main
 * thread. [LedgerStore] does its own file I/O there, which is what we want —
 * a save must not be able to lose a race with the UI thread.
 */
class LedgerBridge(private val store: LedgerStore) {

    @JavascriptInterface
    fun get(key: String): String = envelope {
        // JSONObject.put drops the entry when handed a Kotlin null, so an unset
        // key has to be spelled out as an explicit JSON null.
        it.put("value", store.read(key) ?: JSONObject.NULL)
    }

    @JavascriptInterface
    fun set(key: String, value: String): String = envelope {
        store.write(key, value)
    }

    private fun envelope(body: (JSONObject) -> Unit): String {
        val result = JSONObject()
        return try {
            result.put("ok", true)
            body(result)
            result.toString()
        } catch (e: Exception) {
            Log.e(TAG, "Ledger storage call failed", e)
            JSONObject()
                .put("ok", false)
                .put("error", e.message ?: e.javaClass.simpleName)
                .toString()
        }
    }

    companion object {
        /** The global the page-side shim looks for. */
        const val NAME = "AndroidLedgerStore"
        private const val TAG = "LedgerBridge"
    }
}
