package com.maykel.routermac

import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceResponse
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Abre manualmente la interfaz local del router. No automatiza CGI ni realiza cambios.
 */
class LegacyCgiActivity : AppCompatActivity() {
    private lateinit var ip: EditText
    private lateinit var status: TextView
    private lateinit var details: TextView
    private lateinit var web: WebView
    private var allowedHost: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_legacy_cgi)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.legacyRoot)) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }

        ip = findViewById(R.id.routerIp)
        intent.getStringExtra(EXTRA_ROUTER_GATEWAY)?.let { discoveredGateway ->
            if (discoveredGateway.isNotBlank()) ip.setText(discoveredGateway)
        }
        status = findViewById(R.id.status)
        details = findViewById(R.id.details)
        web = findViewById(R.id.routerWeb)

        web.settings.apply {
            javaScriptEnabled = false
            domStorageEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                val target = request?.url ?: return true
                return target.scheme != "https" || !allowedHost.equals(target.host, ignoreCase = true)
            }

            override fun shouldInterceptRequest(
                view: WebView?,
                request: android.webkit.WebResourceRequest?,
            ): WebResourceResponse? {
                val target = request?.url ?: return null
                if (target.scheme == "https" && allowedHost.equals(target.host, ignoreCase = true)) return null
                return WebResourceResponse("text/plain", "UTF-8", java.io.ByteArrayInputStream(ByteArray(0)))
            }
        }

        findViewById<Button>(R.id.connect).setOnClickListener { connect() }
        details.text = "Esta pantalla solo permite abrir la interfaz HTTPS local. No envía cambios: aún no hay un adaptador probado que pueda confirmar el resultado."
    }

    private fun baseUrl(): String {
        var host = ip.text.toString().trim()
        if (host.isBlank()) return ""
        if (host.startsWith("http://", ignoreCase = true)) return ""
        host = host.replace(Regex("^https://", RegexOption.IGNORE_CASE), "")
        host = host.substringBefore('/').trim().trimEnd('/')
        return "https://$host"
    }

    private fun connect() {
        val currentBase = baseUrl()
        if (currentBase.isBlank()) {
            status.text = "Indica la puerta de enlace del router"
            details.text = "Indica una IP IPv4 privada. Solo se acepta HTTPS para proteger la sesión."
            return
        }
        if (!isPrivateIpv4Router(currentBase)) {
            status.text = "La dirección no parece un router local IPv4"
            details.text = "Solo se admite la interfaz HTTPS de una dirección IPv4 privada local."
            return
        }
        allowedHost = Uri.parse(currentBase).host
        status.text = "Abriendo la interfaz HTTPS del router…"
        details.text = "La sesión permanece en esta pantalla y la app no inspecciona ni modifica la página."
        web.visibility = View.VISIBLE
        web.alpha = 1f
        web.layoutParams = web.layoutParams.apply {
            width = android.view.ViewGroup.LayoutParams.MATCH_PARENT
            height = (430 * resources.displayMetrics.density).toInt()
        }
        web.loadUrl("$currentBase/")
    }

    private fun isPrivateIpv4Router(base: String): Boolean {
        val host = Uri.parse(base).host ?: return false
        val parts = host.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size != 4 || parts.any { it !in 0..255 }) return false
        return when (parts[0]) {
            10 -> true
            172 -> parts[1] in 16..31
            192 -> parts[1] == 168
            169 -> parts[1] == 254
            else -> false
        }
    }

    companion object {
        const val EXTRA_ROUTER_GATEWAY = "router_gateway"
    }
}
