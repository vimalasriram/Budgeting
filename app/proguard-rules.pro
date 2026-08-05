# The storage bridge is called from JavaScript by name, so R8 must not rename
# or strip the class or its @JavascriptInterface methods.
-keepclassmembers class com.vimalasriram.ledger.LedgerBridge {
    public *;
}
-keepattributes JavascriptInterface
