package com.kyamz.fxdevtools

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject
import org.json.JSONArray

private data class DevEvent(
    val type: String,
    val message: String,
    val time: String = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { FXBrowserApp() }
    }
}

private class FXDevToolsBridge(
    private val activity: Activity,
    private val onEvent: (String, String) -> Unit
) {
    @JavascriptInterface
    fun post(type: String, message: String) {
        activity.runOnUiThread { onEvent(type.take(32), message.take(1200)) }
    }

    @JavascriptInterface
    fun network(payload: String) {
        activity.runOnUiThread { onEvent("network", payload.take(180000)) }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun FXBrowserApp() {
    val context = LocalContext.current
    val activity = context as Activity
    val events = remember { mutableStateListOf<DevEvent>() }
    var address by remember { mutableStateOf("https://www.google.com") }
    var pageUrl by remember { mutableStateOf("") }
    var pageTitle by remember { mutableStateOf("New tab") }
    var loading by remember { mutableStateOf(false) }
    var toolsOpen by remember { mutableStateOf(false) }
    var selectedTool by remember { mutableStateOf("Console") }
    var webView by remember { mutableStateOf<WebView?>(null) }
    val addEvent: (String, String) -> Unit = { type, message ->
        events.add(0, DevEvent(type, message))
        while (events.size > 5000) events.removeAt(events.lastIndex)
    }

    var pendingExport by remember { mutableStateOf("") }
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                    it.write(pendingExport)
                } ?: throw IllegalStateException("Unable to open selected destination")
                addEvent("system", "Network JSON exported successfully")
            } catch (error: Exception) {
                addEvent("console:error", "Export failed: " + error.message)
            }
        }
        pendingExport = ""
    }

    fun navigate(raw: String) {
        val value = raw.trim()
        if (value.isEmpty()) return
        val target = when {
            value.startsWith("https://", true) || value.startsWith("http://", true) -> value
            value.contains(" ") || !value.contains(".") -> "https://www.google.com/search?q=" + java.net.URLEncoder.encode(value, "UTF-8")
            else -> "https://$value"
        }
        address = target
        webView?.loadUrl(target)
    }

    BackHandler(enabled = webView?.canGoBack() == true) {
        webView?.goBack()
    }

    MaterialTheme(
        colorScheme = androidx.compose.material3.darkColorScheme(
            primary = Color(0xFFA78BFA),
            background = Color(0xFF09090B),
            surface = Color(0xFF15151B),
            onBackground = Color(0xFFF4F4F5),
            onSurface = Color(0xFFF4F4F5)
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF09090B)
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().background(Color(0xFF111116)).padding(horizontal = 6.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { webView?.goBack() }, enabled = webView?.canGoBack() == true) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    IconButton(onClick = { webView?.goForward() }, enabled = webView?.canGoForward() == true) {
                        Icon(Icons.Default.ArrowForward, contentDescription = "Forward", tint = Color.White)
                    }
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text("Search or enter URL", fontSize = 13.sp) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { navigate(address) }),
                        shape = RoundedCornerShape(14.dp)
                    )
                    IconButton(onClick = { navigate(address) }) {
                        Icon(Icons.Default.Search, contentDescription = "Go", tint = Color(0xFFA78BFA))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().background(Color(0xFF0E0E12)).padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (loading) "LOADING" else "FX BROWSER",
                        color = if (loading) Color(0xFFFBBF24) else Color(0xFFA78BFA),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { webView?.loadUrl("https://www.google.com") }) {
                        Icon(Icons.Default.Home, contentDescription = null, tint = Color.LightGray)
                        Text("Home", color = Color.LightGray)
                    }
                    IconButton(onClick = { webView?.reload() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Reload", tint = Color.LightGray)
                    }
                    IconButton(onClick = { toolsOpen = !toolsOpen }) {
                        Icon(
                            if (toolsOpen) Icons.Default.Close else Icons.Default.BugReport,
                            contentDescription = "DevTools",
                            tint = Color(0xFFA78BFA)
                        )
                    }
                }

                AndroidView(
                    modifier = Modifier.weight(if (toolsOpen) 0.54f else 1f).fillMaxWidth(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.loadsImagesAutomatically = true
                            settings.javaScriptCanOpenWindowsAutomatically = false
                            settings.setSupportMultipleWindows(false)
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            addJavascriptInterface(FXDevToolsBridge(activity, addEvent), "FXDevToolsBridge")
                            // Install before page scripts execute; onPageFinished is too late for APIs
                            // that fire during initial document loading (for example /api/find).
                            val earlyScript = ctx.assets.open("devtools.js").bufferedReader().use { it.readText() }
                            androidx.webkit.WebViewCompat.addDocumentStartJavaScript(
                                this,
                                earlyScript,
                                setOf("*")
                            )
                            webChromeClient = object : WebChromeClient() {
                                override fun onConsoleMessage(message: android.webkit.ConsoleMessage): Boolean {
                                    addEvent("console:" + message.messageLevel().name.lowercase(), message.message())
                                    return true
                                }

                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    pageTitle = title ?: "Untitled page"
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    val scheme = request.url.scheme?.lowercase()
                                    return scheme != "http" && scheme != "https"
                                }

                                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                                    loading = true
                                    pageUrl = url
                                    address = url
                                }

                                override fun onPageFinished(view: WebView, url: String) {
                                    loading = false
                                    pageUrl = url
                                    address = url
                                    // Instrumentation is already installed at document start.
                                }

                                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                    if (request.isForMainFrame) {
                                        loading = false
                                        addEvent("console:error", "Page load error: ${error.description}")
                                    }
                                }
                            }
                            loadUrl(address)
                            webView = this
                        }
                    }
                )

                if (toolsOpen) {
                    DevToolsPanel(
                        events = events,
                        selected = selectedTool,
                        onSelect = { tab ->
                            selectedTool = tab
                            if (tab == "Elements") {
                                webView?.evaluateJavascript(
                                    "JSON.stringify(Array.from(document.querySelectorAll('body *')).slice(0,80).map((e)=>({tag:e.tagName.toLowerCase(),id:e.id||'',className:typeof e.className==='string'?e.className.slice(0,90):'',text:(e.innerText||e.textContent||'').trim().replace(/\\s+/g,' ').slice(0,90)})))"
                                ) { value -> addEvent("elements", value ?: "No DOM data") }
                            }
                            if (tab == "Info") {
                                webView?.evaluateJavascript(
                                    "JSON.stringify({title:document.title,url:location.href.split('?')[0].split('#')[0],readyState:document.readyState,viewport:innerWidth+' × '+innerHeight,screen:screen.width+' × '+screen.height,language:document.documentElement.lang||'not set',charset:document.characterSet,images:document.images.length,links:document.links.length,scripts:document.scripts.length})"
                                ) { value -> addEvent("info", value ?: "No page info") }
                            }
                        },
                        onClear = {
                            if (selectedTool == "Network") events.removeAll { it.type == "network" }
                            else events.clear()
                        },
                        onExport = {
                            val networkEvents = events.filter { it.type == "network" }
                            val root = JSONObject()
                            root.put("app", "FX DevTools")
                            root.put("type", "network-export")
                            root.put("exportedAt", java.time.Instant.now().toString())
                            root.put("page", pageUrl)
                            val requests = JSONArray()
                            networkEvents.forEach { event ->
                                try { requests.put(JSONObject(event.message)) }
                                catch (_: Exception) { requests.put(JSONObject().put("raw", event.message)) }
                            }
                            root.put("totalRequests", requests.length())
                            root.put("requests", requests)
                            pendingExport = root.toString(2)
                            val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
                            exportLauncher.launch("fx-network-" + stamp + ".json")
                        },
                        modifier = Modifier.weight(0.46f).fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun DevToolsPanel(
    events: List<DevEvent>,
    selected: String,
    onSelect: (String) -> Unit,
    onClear: () -> Unit,
    onExport: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = listOf("Console", "Network", "Elements", "Info")
    val filtered = when (selected) {
        "Network" -> events.filter { it.type == "network" }
        "Elements" -> events.filter { it.type == "elements" }
        "Info" -> events.filter { it.type == "info" || it.type == "system" }
        else -> events.filter { it.type.startsWith("console") || it.type == "system" }
    }
    Column(modifier.background(Color(0xFF0D0D12)).padding(top = 5.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("FX DEVTOOLS", color = Color(0xFFA78BFA), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text("$selected · ${filtered.size} entries", color = Color(0xFF71717A), fontSize = 9.sp)
            }
            Spacer(Modifier.weight(1f))
            if (selected == "Network") {
                TextButton(onClick = onExport, enabled = filtered.isNotEmpty()) {
                    Text("EXPORT JSON", color = if (filtered.isNotEmpty()) Color(0xFF86EFAC) else Color(0xFF52525B), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            TextButton(onClick = onClear) {
                Text("CLEAR", color = Color(0xFFA1A1AA), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            tabs.forEach { tab ->
                val count = when (tab) {
                    "Network" -> events.count { it.type == "network" }
                    "Elements" -> events.count { it.type == "elements" }
                    "Info" -> events.count { it.type == "info" || it.type == "system" }
                    else -> events.count { it.type.startsWith("console") || it.type == "system" }
                }
                val active = selected == tab
                Column(
                    modifier = Modifier.weight(1f)
                        .background(if (active) Color(0xFF282238) else Color(0xFF17171D), RoundedCornerShape(8.dp))
                        .padding(vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    TextButton(
                        onClick = { onSelect(tab) },
                        modifier = Modifier.height(22.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 2.dp, vertical = 0.dp)
                    ) {
                        Text(tab, color = if (active) Color(0xFFC4B5FD) else Color(0xFFA1A1AA),
                            fontSize = 10.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                    }
                    Text(count.toString(), color = if (active) Color(0xFFA78BFA) else Color(0xFF71717A), fontSize = 9.sp)
                }
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (filtered.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            when (selected) {
                                "Network" -> "No network activity captured"
                                "Elements" -> "Open Elements to inspect the current page"
                                "Info" -> "Page information will appear here"
                                else -> "Console is clear"
                            },
                            color = Color(0xFF71717A), fontSize = 11.sp
                        )
                        Text("Browse or reload a page to collect data", color = Color(0xFF52525B), fontSize = 9.sp)
                    }
                }
            }
            items(filtered) { event ->
                val isError = event.type.contains("error")
                val isWarning = event.type.contains("warn")
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isError) Color(0xFF2A171B) else Color(0xFF191920)
                    ),
                    shape = RoundedCornerShape(9.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                event.type.uppercase(),
                                color = when {
                                    isError -> Color(0xFFFCA5A5)
                                    isWarning -> Color(0xFFFCD34D)
                                    event.type == "network" -> Color(0xFF93C5FD)
                                    else -> Color(0xFFC4B5FD)
                                },
                                fontSize = 9.sp, fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.weight(1f))
                            Text(event.time, color = Color(0xFF71717A), fontSize = 9.sp)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (event.type == "network") {
                                try {
                                    val item = JSONObject(event.message)
                                    item.optString("method", "GET") + " " + item.optString("url") + "\n" +
                                        (item.opt("status") ?: "—").toString() + " · " +
                                        (item.opt("durationMs") ?: "—").toString() + " ms · " +
                                        item.optString("type", "resource") + "\n" +
                                        item.optString("contentType") + "\\nRequest body: " +
                                        try {
                                            val body = item.optJSONObject("requestBody")
                                            if (body == null) "not available"
                                            else if (body.optBoolean("captured")) body.opt("data")?.toString()?.take(900) ?: "empty"
                                            else body.optString("reason", "not captured")
                                        } catch (_: Exception) { "not available" }
                                } catch (_: Exception) { event.message }
                            } else event.message,
                            color = Color(0xFFE4E4E7), fontSize = 11.sp, lineHeight = 15.sp
                        )
                    }
                }
            }
        }
    }
}
