package com.maykel.routermac

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.SslErrorHandler
import android.net.http.SslError
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.util.Locale

/**
 * Integración heredada para firmwares que se hayan comprobado con este CGI.
 * No se selecciona automáticamente ni se considera compatible con otros routers.
 */
class LegacyCgiActivity : AppCompatActivity() {
    private lateinit var ip: EditText
    private lateinit var status: TextView
    private lateinit var details: TextView
    private lateinit var block: Button
    private lateinit var unblock: Button
    private lateinit var mac: EditText
    private lateinit var web: WebView

    private var connected = false
    private var currentBase = ""
    private var pendingOperation: String? = null
    private var pendingMac: String? = null
    private var waitingForMacFilterPage = false
    private var showingRouterLogin = false

    @SuppressLint("SetJavaScriptEnabled")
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
        block = findViewById(R.id.block)
        unblock = findViewById(R.id.unblock)
        mac = findViewById(R.id.mac)
        web = findViewById(R.id.routerWeb)

        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.cacheMode = WebSettings.LOAD_NO_CACHE
        web.settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                handler?.cancel()
                status.text = "No se pudo validar HTTPS"
                details.text = "No se omite la validación del certificado. Si este router solo ofrece HTTP, introdúcelo explícitamente como http://dirección para aceptar esa conexión sin cifrar."
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                val expectedHost = Uri.parse(currentBase).host ?: return true
                val requestedHost = request?.url?.host ?: return true
                return !expectedHost.equals(requestedHost, ignoreCase = true)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (waitingForMacFilterPage) {
                    val pageView = view ?: return
                    pageView.evaluateJavascript("document.body ? document.body.innerText : ''") { raw ->
                        val body = raw
                            .removePrefix("\"").removeSuffix("\"")
                            .replace("\\n", " ")
                            .replace("\\\"", "\"")
                            .lowercase(Locale.US)
                        val needsLogin = body.contains("session timeout") ||
                            body.contains("please login") ||
                            (body.contains("password") && (body.contains("login") || body.contains("username")))
                        if (needsLogin) {
                            waitingForMacFilterPage = false
                            connected = false
                            setButtons(false)
                            status.text = "El router pide iniciar sesión"
                            details.text = "Ahora puedes iniciar sesión directamente en la página real del router."
                            showRouterLogin()
                        } else {
                            waitingForMacFilterPage = false
                            pageView.postDelayed({
                                runMacOperationScript(pendingOperation ?: "add", pendingMac ?: "")
                            }, 350)
                        }
                    }
                } else {
                    inspectRouterPage()
                }
            }
        }

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(web, false)
        }

        findViewById<Button>(R.id.connect).setOnClickListener { connect() }
        block.setOnClickListener { performMacOperation("add") }
        unblock.setOnClickListener { performMacOperation("delete") }
        setButtons(false)
    }

    private fun baseUrl(): String {
        var host = ip.text.toString().trim()
        if (host.isBlank()) return ""
        val scheme = when {
            host.startsWith("https://", ignoreCase = true) -> "https"
            host.startsWith("http://", ignoreCase = true) -> "http"
            else -> "https"
        }
        host = host.replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")
        host = host.substringBefore('/').trim().trimEnd('/')
        return "$scheme://$host"
    }

    private fun showRouterLogin() {
        showingRouterLogin = true
        val lp = web.layoutParams
        lp.width = android.view.ViewGroup.LayoutParams.MATCH_PARENT
        lp.height = (430 * resources.displayMetrics.density).toInt()
        web.layoutParams = lp
        web.alpha = 1f
        web.visibility = View.VISIBLE
        web.loadUrl("$currentBase/cgi-bin/login.cgi")
    }

    private fun hideRouterLogin() {
        showingRouterLogin = false
        web.alpha = 0.01f
        val lp = web.layoutParams
        lp.width = 1
        lp.height = 1
        web.layoutParams = lp
    }

    private fun connect() {
        currentBase = baseUrl()
        if (currentBase.isBlank()) {
            status.text = "Indica la puerta de enlace del router"
            details.text = "La app no supone una dirección fija. Conéctate a Wi‑Fi o escribe la IP del router."
            return
        }
        if (!isPrivateIpv4Router(currentBase)) {
            currentBase = ""
            status.text = "La dirección no parece un router local IPv4"
            details.text = "Por seguridad, la pantalla CGI solo acepta una dirección IPv4 privada del router. No se enviarán credenciales a un host externo."
            return
        }
        connected = false
        setButtons(false)
        status.text = "Conectando al router…"
        details.text = if (currentBase.startsWith("https://")) {
            "Intentando HTTPS; la validación del certificado se conserva."
        } else {
            "Advertencia: se usará HTTP sin cifrar porque se indicó explícitamente."
        }

        // The router's real web interface is the source of truth for its session,
        // form fields and CGI commands. This avoids guessing undocumented CGI names.
        web.loadUrl("$currentBase/cgi-bin/login.cgi")
    }

    private fun inspectRouterPage() {
        // Some firmware versions open /cgi-bin/login.cgi first and keep
        // "MAC Filter" in a menu/frame. Follow that menu instead of treating
        // the login/menu page as an error.
        val js = """
            (function(){
              function allDocs(win, out){
                try { out.push(win.document); } catch(e) {}
                try { for(var i=0;i<win.frames.length;i++) allDocs(win.frames[i],out); } catch(e) {}
              }
              var docs=[]; allDocs(window,docs);
              var text='';
              var macLink=null;
              for(var i=0;i<docs.length;i++){
                try{
                  text += '\n'+(docs[i].body ? docs[i].body.innerText : '');
                  var els=docs[i].querySelectorAll('a,button,input[type=button],input[type=submit]');
                  for(var j=0;j<els.length;j++){
                    var e=els[j];
                    var t=((e.innerText||e.value||e.title||e.alt||'')+'').trim();
                    var h=((e.getAttribute('href')||'')+'').trim();
                    if(/mac\s*filter/i.test(t) || /mac[_-]?filter/i.test(h)){
                      macLink=e; break;
                    }
                  }
                  if(macLink) break;
                }catch(e){}
              }
              if(macLink){
                try { macLink.scrollIntoView(); } catch(e){}
                try { macLink.click(); return 'FOLLOWED'; } catch(e){}
                try {
                  var h=macLink.getAttribute('href');
                  if(h) return 'HREF:'+h;
                }catch(e){}
              }
              return 'TEXT:'+text.substring(0,2200);
            })();
        """.trimIndent()

        web.evaluateJavascript(js) { result ->
            val decoded = result
                .removePrefix("\"").removeSuffix("\"")
                .replace("\\n", "\n")
                .replace("\\\"", "\"")
                .replace("\\/", "/")
                .replace("\\\\", "\\")

            when {
                decoded == "FOLLOWED" -> {
                    connected = false
                    status.text = "Abriendo MAC Filter…"
                    details.text = "Encontré MAC Filter en la interfaz del router."
                    setButtons(false)
                    web.postDelayed({ inspectRouterPage() }, 700)
                    return@evaluateJavascript
                }
                decoded.startsWith("HREF:") -> {
                    connected = false
                    status.text = "Abriendo MAC Filter…"
                    details.text = "Navegando a la página MAC Filter del router."
                    setButtons(false)
                    val href = decoded.removePrefix("HREF:")
                    web.post {
                        try {
                            val target = when {
                                href.startsWith("http://") || href.startsWith("https://") -> href
                                href.startsWith("/") -> "$currentBase$href"
                                else -> "$currentBase/$href"
                            }
                            web.loadUrl(target)
                        } catch (_: Exception) {
                            status.text = "No pude abrir MAC Filter"
                        }
                    }
                    return@evaluateJavascript
                }
                else -> {
                    val pageText = decoded.removePrefix("TEXT:")
                    if (pageText.contains("login", true) || pageText.contains("password", true) ||
                        pageText.contains("username", true) || pageText.contains("usuario", true)) {
                        connected = false
                        status.text = "El router pide iniciar sesión"
                        details.text = "La página de inicio de sesión del router aparecerá abajo para que escribas tus credenciales."
                        setButtons(false)
                        if (!showingRouterLogin) showRouterLogin()
                    } else if (pageText.contains("MAC Filter", true) ||
                        pageText.contains("Source MAC Address", true) ||
                        pageText.contains("MAC Filter Enable", true)
                    ) {
                        connected = true
                        hideRouterLogin()
                        status.text = "Página MAC Filter detectada · sesión no verificable"
                        details.text = "El firmware parece compatible, pero la app no puede comprobar de forma universal la autenticación ni confirmar el resultado final."
                        setButtons(true)
                    } else {
                        connected = false
                        status.text = "No se identificó una página CGI compatible"
                        details.text = "Para evitar enviar cambios a una página desconocida, el bloqueo heredado requiere un firmware que muestre MAC Filter."
                        setButtons(false)
                    }
                }
            }
        }
    }

    private fun setButtons(enabled: Boolean) {
        block.isEnabled = enabled
        unblock.isEnabled = enabled
    }

    private fun performMacOperation(operation: String) {
        val target = mac.text.toString().trim().uppercase(Locale.US)
        if (!Regex("^[0-9A-F]{2}(:[0-9A-F]{2}){5}$").matches(target)) {
            mac.error = "Usa AA:BB:CC:DD:EE:FF"
            return
        }
        if (!connected) {
            status.text = "Primero conecta con el router"
            return
        }

        AlertDialog.Builder(this)
            .setTitle(if (operation == "add") "Enviar solicitud de bloqueo" else "Enviar solicitud de desbloqueo")
            .setMessage(buildString {
                append("Se usará la interfaz CGI heredada. La respuesta no confirma el estado final del router. Verifica el resultado en su panel antes de confiar en el cambio.")
                if (currentBase.startsWith("http://")) append(" Esta sesión usa HTTP sin cifrar.")
            })
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Continuar") { _, _ -> openMacFilter(operation, target) }
            .show()
    }

    private fun openMacFilter(operation: String, target: String) {
        pendingOperation = operation
        pendingMac = target
        waitingForMacFilterPage = true
        setButtons(false)
        status.text = if (operation == "add") "Abriendo MAC Filter…" else "Abriendo MAC Filter…"
        details.text = "Abriendo directamente la página MAC Filter usando la misma sesión del router."

        // The PCAP capture proves that the router's real page is /cgi-bin/macfilter.cgi.
        // Open that exact CGI in the same WebView/session before changing anything.
        // This avoids depending on the menu/frame currently visible in the router UI.
        web.loadUrl("$currentBase/cgi-bin/macfilter.cgi")
    }

    // Kept intentionally unused: direct navigation to the CGI above is more reliable
    // than trying to discover the menu link through nested frames.

    private fun runMacOperationScript(operation: String, target: String) {
        setButtons(false)
        status.text = if (operation == "add") "Bloqueando $target…" else "Desbloqueando $target…"
        details.text = "Ejecutando la misma función que usa el botón de la página MAC Filter."

        val escaped = jsQuote(target)
        val add = operation == "add"
        val js = """
            (function(){
              var MAC=$escaped;

              // Keep the Window object together with its document. MAC Filter
              // can live inside a frame, and its own AddEntry()/DelEntry()
              // functions must be called in that frame's JavaScript context.
              function windows(){
                var out=[];
                function walk(w){
                  try{ out.push(w); }catch(e){}
                  try{ for(var i=0;i<w.frames.length;i++) walk(w.frames[i]); }catch(e){}
                }
                walk(window);
                return out;
              }
              function text(el){
                return ((el.innerText||el.value||el.textContent||'')+'').trim().toLowerCase();
              }
              function findInput(doc){
                var selectors=[
                  'input[name*="mac" i]','input[id*="mac" i]',
                  'input[name*="source" i]','input[id*="source" i]',
                  'input[name*="src" i]','input[id*="src" i]',
                  'input[placeholder*="mac" i]','input[title*="mac" i]'
                ];
                for(var q=0;q<selectors.length;q++){
                  try{
                    var es=doc.querySelectorAll(selectors[q]);
                    for(var i=0;i<es.length;i++){
                      if(es[i].type!=='hidden' && !es[i].disabled && !es[i].readOnly) return es[i];
                    }
                  }catch(e){}
                }
                var all=doc.querySelectorAll('input[type="text"],input:not([type]),input[type="search"],textarea,[contenteditable="true"]');
                var best=null,bestScore=0;
                for(var i=0;i<all.length;i++){
                  var e=all[i]; if(e.disabled||e.readOnly) continue;
                  var score=0,p=e;
                  for(var level=0;level<5 && p;level++,p=p.parentElement){
                    var tx=((p.innerText||p.textContent||'')+'').toLowerCase();
                    if(tx.indexOf('source mac address')>=0) score+=100-level*10;
                    else if(tx.indexOf('source mac')>=0) score+=80-level*10;
                    else if(tx.indexOf('mac address')>=0) score+=60-level*10;
                    else if(tx.indexOf('mac')>=0) score+=25-level*4;
                  }
                  var meta=((e.name||'')+' '+(e.id||'')+' '+(e.className||'')+' '+(e.placeholder||'')).toLowerCase();
                  if(meta.indexOf('src')>=0) score+=20;
                  if(meta.indexOf('mac')>=0) score+=40;
                  if(score>bestScore){bestScore=score;best=e;}
                }
                return best;
              }
              function findRow(doc){
                var rows=doc.querySelectorAll('tr');
                for(var i=0;i<rows.length;i++){
                  if((rows[i].innerText||'').toUpperCase().indexOf(MAC)>=0) return rows[i];
                }
                return null;
              }
              function click(el){
                try{el.scrollIntoView();}catch(e){}
                try{el.click();return true;}catch(e){
                  try{el.dispatchEvent(new MouseEvent('click',{bubbles:true,cancelable:true}));return true;}catch(x){}
                }
                return false;
              }

              function locateMacWindow(){
                var ws=windows();
                for(var i=0;i<ws.length;i++){
                  try{
                    var d=ws[i].document;
                    var body=(d.body?d.body.innerText:'')||'';
                    if(/MAC Filter|Source MAC Address|MAC Filter Enable/i.test(body)) return ws[i];
                  }catch(e){}
                }
                return null;
              }

              var w=locateMacWindow();
              if(!w){ window.__rm_result='NO_MAC_PAGE'; return 'NO_MAC_PAGE'; }
              var doc=w.document;

              if(${add}){
                // The captured firmware code shows that AddEntry() itself
                // submits macfilter.cgi. There is no separate Apply click.
                // Prefer the exact field id from the captured page.
                var input=doc.getElementById('macfilter_scmac');
                if(!input) input=findInput(doc);
                if(!input){
                  var buttons=doc.querySelectorAll('input[type="button"],input[type="submit"],button,a,[onclick]');
                  for(var i=0;i<buttons.length;i++){
                    if(/^new$/i.test(text(buttons[i])) || text(buttons[i]).indexOf('new')>=0){ click(buttons[i]); break; }
                  }
                  setTimeout(function(){
                    input=doc.getElementById('macfilter_scmac');
                    if(!input) input=findInput(doc);
                    if(!input){ window.__rm_result='NO_MAC_INPUT'; return; }
                    input.value=MAC;
                    try{input.dispatchEvent(new Event('input',{bubbles:true}));}catch(e){}
                    try{input.dispatchEvent(new Event('change',{bubbles:true}));}catch(e){}
                    setTimeout(function(){
                      try{
                        if(typeof w.AddEntry==='function'){
                          w.AddEntry();
                          window.__rm_result='ADD_SENT';
                        }else{
                          window.__rm_result='NO_ADD_FUNCTION';
                        }
                      }catch(e){ window.__rm_result='ADD_ERROR:'+e; }
                    },250);
                  },350);
                  return 'RUNNING';
                }
                input.value=MAC;
                try{input.dispatchEvent(new Event('input',{bubbles:true}));}catch(e){}
                try{input.dispatchEvent(new Event('change',{bubbles:true}));}catch(e){}
                setTimeout(function(){
                  try{
                    if(typeof w.AddEntry==='function'){
                      w.AddEntry();
                      window.__rm_result='ADD_SENT';
                    }else{
                      window.__rm_result='NO_ADD_FUNCTION';
                    }
                  }catch(e){ window.__rm_result='ADD_ERROR:'+e; }
                },250);
              }else{
                var row=findRow(doc);
                if(!row){ window.__rm_result='NOT_FOUND'; return 'NOT_FOUND'; }
                var sel=row.querySelector('input[type="checkbox"],input[type="radio"]');
                if(sel){
                  sel.checked=true;
                  try{sel.dispatchEvent(new Event('change',{bubbles:true}));}catch(e){}
                }
                try{
                  if(typeof w.DelEntry==='function'){
                    w.DelEntry();
                    window.__rm_result='DELETE_SENT';
                  }else{
                    window.__rm_result='NO_DELETE_FUNCTION';
                  }
                }catch(e){ window.__rm_result='DELETE_ERROR:'+e; }
              }
              window.__rm_result='RUNNING';
              return 'RUNNING';
            })();
        """.trimIndent()
        web.evaluateJavascript(js) { pollResult() }
    }

    private fun pollResult() {
        web.evaluateJavascript("window.__rm_result || 'RUNNING'") { result ->
            val r = result.trim('"')
            if (r == "RUNNING" || r == "") {
                web.postDelayed({ pollResult() }, 500)
                return@evaluateJavascript
            }
            runOnUiThread {
                setButtons(connected)
                when (r) {
                    "ADD_SENT" -> {
                        status.text = "Solicitud enviada; falta confirmarla"
                        details.text = "La página aceptó la llamada, pero esta integración no verificó el estado final del router. Compruébalo en su interfaz antes de considerar bloqueada la MAC."
                    }
                    "DELETE_SENT" -> {
                        status.text = "Solicitud de desbloqueo enviada; falta confirmarla"
                        details.text = "La página aceptó la llamada, pero esta integración no verificó el estado final del router. Compruébalo en su interfaz."
                    }
                    "NOT_FOUND" -> {
                        status.text = "Esa MAC no está en la lista"
                        details.text = "No se encontró $pendingMac en las entradas actuales."
                    }
                    "NO_MAC_INPUT" -> {
                        status.text = "No encontré el campo Source MAC"
                        details.text = "El router usa un campo distinto en esta versión del firmware."
                    }
                    "NO_MAC_PAGE" -> {
                        status.text = "No encontré la página MAC Filter"
                        details.text = "La interfaz del router todavía no está en MAC Filter."
                    }
                    "NO_ADD_FUNCTION" -> {
                        status.text = "No encontré la función de bloqueo"
                        details.text = "La página MAC Filter no expuso AddEntry()."
                    }
                    "NO_DELETE_FUNCTION" -> {
                        status.text = "No encontré la función de desbloqueo"
                        details.text = "La página MAC Filter no expuso DelEntry()."
                    }
                    else -> {
                        if (r.startsWith("ADD_ERROR:") || r.startsWith("DELETE_ERROR:")) {
                            status.text = "El router rechazó la operación"
                            details.text = r
                        } else {
                            status.text = "La operación terminó con respuesta desconocida"
                            details.text = r
                        }
                    }
                }
            }
        }
    }

    private fun jsQuote(value: String): String {
        return "'" + value.replace("\\", "\\\\").replace("'", "\\'") + "'"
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
