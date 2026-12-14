package nl.ontknoper.studio

import android.os.Bundle
import android.content.ContentValues
import android.content.Intent
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest
import android.webkit.JavascriptInterface
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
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
        fun shareImage(dataUrl: String) {
            val comma = dataUrl.indexOf(',')
            if (!dataUrl.startsWith("data:image/") || comma < 0) {
                showShareResult(false, "Geen geldige afbeelding geselecteerd")
                return
            }

            Thread {
                val result = try {
                    val mimeType = dataUrl.substring(5, comma).substringBefore(';')
                    val bytes = Base64.decode(
                        dataUrl.substring(comma + 1),
                        Base64.DEFAULT
                    )
                    val extension = when (mimeType) {
                        "image/png" -> "png"
                        "image/webp" -> "webp"
                        else -> "jpg"
                    }
                    val file = File(cacheDir, "ontknoper-share.$extension")
                    file.outputStream().use { it.write(bytes) }

                    val uri = FileProvider.getUriForFile(
                        this@MainActivity,
                        "$packageName.fileprovider",
                        file
                    )
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = mimeType
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }

                    runOnUiThread {
                        startActivity(
                            Intent.createChooser(share, "Afbeelding delen")
                        )
                    }
                    JSONObject().put("ok", true)
                } catch (e: Exception) {
                    JSONObject()
                        .put("ok", false)
                        .put("error", e.message ?: "Afbeelding kon niet worden gedeeld")
                }

                showShareResult(
                    result.optBoolean("ok"),
                    if (result.optBoolean("ok")) "" else
                        result.optString("error")
                )
            }.start()
        }

        private fun showShareResult(ok: Boolean, message: String) {
            runOnUiThread {
                if (!isDestroyed) {
                    val result = JSONObject()
                        .put("ok", ok)
                        .put("error", message)
                    web.evaluateJavascript(
                        "window.onThorShareResult && window.onThorShareResult(" +
                            result.toString() + ");",
                        null
                    )
                }
            }
        }

        @JavascriptInterface
        fun downloadImage(dataUrl: String) {
            Thread {
                val result = try {
                    val comma = dataUrl.indexOf(',')
                    if (!dataUrl.startsWith("data:image/") || comma < 0) {
                        throw IllegalArgumentException("Geen geldige afbeelding geselecteerd")
                    }

                    val mimeType = dataUrl.substring(5, comma).substringBefore(';')
                    val bytes = Base64.decode(
                        dataUrl.substring(comma + 1),
                        Base64.DEFAULT
                    )
                    val extension = when (mimeType) {
                        "image/png" -> "png"
                        "image/webp" -> "webp"
                        else -> "jpg"
                    }
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME,
                            "ontknoper-${System.currentTimeMillis()}.$extension")
                        put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                        put(MediaStore.Images.Media.RELATIVE_PATH,
                            Environment.DIRECTORY_PICTURES + "/Ontknoper")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }

                    val resolver = contentResolver
                    val uri = resolver.insert(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        values
                    ) ?: throw IOException("Afbeelding kon niet worden aangemaakt")

                    resolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: throw IOException("Afbeeldingsbestand kon niet worden geopend")

                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)

                    JSONObject().put("ok", true)
                } catch (e: Exception) {
                    JSONObject()
                        .put("ok", false)
                        .put("error", e.message ?: "Afbeelding kon niet worden opgeslagen")
                }

                runOnUiThread {
                    if (!isDestroyed) {
                        web.evaluateJavascript(
                            "window.onThorDownloadResult && window.onThorDownloadResult(" +
                                result.toString() + ");",
                            null
                        )
                    }
                }
            }.start()
        }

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
