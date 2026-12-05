package nl.ontknoper.studio

import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest
import android.webkit.JavascriptInterface
import androidx.appcompat.app.AppCompatActivity
import java.net.URL
import java.net.HttpURLConnection
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var web: WebView
    private val base = "http://127.0.0.1:8081"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean = true
        }

        web.addJavascriptInterface(ThorBridge(), "THOR")
        setContentView(web)
        web.loadUrl("file:///android_asset/index.html")
    }

    inner class ThorBridge {

        @JavascriptInterface
        fun checkConnection() {
            Thread {
                var connection: HttpURLConnection? = null
                val result = try {
                    connection = URL("$base/tokenize")
                        .openConnection() as HttpURLConnection

                    connection.instanceFollowRedirects = false
                    connection.requestMethod = "POST"
                    connection.connectTimeout = 5000
                    connection.readTimeout = 10000
                    connection.doOutput = true
                    connection.setRequestProperty(
                        "Content-Type", "application/json"
                    )

                    connection.outputStream.use {
                        it.write(
                            """{"prompt":"test"}"""
                                .toByteArray()
                        )
                    }

                    JSONObject()
                        .put("ok", connection.responseCode in 200..299)
                        .put("status", connection.responseCode)
                } catch (e: Exception) {
                    JSONObject()
                        .put("ok", false)
                        .put("error", e.message ?: "Verbindingsfout")
                } finally {
                    connection?.disconnect()
                }

                runOnUiThread {
                    if (!isDestroyed) {
                        web.evaluateJavascript(
                            "window.onThorResult && window.onThorResult(" +
                                result.toString() + ");",
                            null
                        )
                    }
                }
            }.start()
        }
    }

    override fun onDestroy() {
        web.removeJavascriptInterface("THOR")
        web.destroy()
        super.onDestroy()
    }
}
