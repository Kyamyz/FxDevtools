package com.kyamz.fxdevtools

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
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
import androidx.compose.foundation.layout.weight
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
        activity.runOnUiThread {
            onEvent(type.take(32), message.take(1200))
        }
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
        while (events.size > 300) events.removeAt(events.lastIndex)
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
                    modifier = Modifier.weight(if (toolsOpen) 0.58f else 1f).fillMaxWidth(),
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
                                    val script = ctx.assets.open("devtools.js").bufferedReader().use { it.readText() }
                                    view.evaluateJavascript(script, null)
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
                                    "JSON.stringify({title:document.title,htmlElements:document.getElementsByTagName('*').length,bodyTextLength:(document.body?.innerText||'').length,links:document.links.length,images:document.images.length,forms:document.forms.length})"
                                ) { value -> addEvent("elements", value ?: "No DOM data") }
                            }
                            if (tab == "Info") {
                                webView?.evaluateJavascript(
                                    "JSON.stringify({title:document.title,url:location.origin+location.pathname,readyState:document.readyState,viewport:innerWidth+'x'+innerHeight,language:document.documentElement.lang})"
                                ) { value -> addEvent("info", value ?: "No page info") }
                            }
                        },
                        onClear = { events.clear() },
                        modifier = Modifier.weight(0.42f).fillMaxWidth()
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
    modifier: Modifier = Modifier
) {
    val tabs = listOf("Console", "Network", "Elements", "Info")
    val filtered = when (selected) {
        "Network" -> events.filter { it.type == "network" }
        "Elements" -> events.filter { it.type == "elements" }
        "Info" -> events.filter { it.type == "info" || it.type == "system" }
        else -> events.filter { it.type.startsWith("console") || it.type == "system" }
    }

    Column(modifier.background(Color(0xFF111116)).padding(top = 6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("FX DEVTOOLS", color = Color(0xFFA78BFA), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onClear) { Text("CLEAR", color = Color.LightGray, fontSize = 10.sp) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 5.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            tabs.forEach { tab ->
                TextButton(
                    onClick = { onSelect(tab) },
                    modifier = Modifier.weight(1f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 2.dp, vertical = 0.dp)
                ) {
                    Text(
                        tab,
                        color = if (selected == tab) Color(0xFFA78BFA) else Color(0xFF9CA3AF),
                        fontSize = 10.sp,
                        fontWeight = if (selected == tab) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (filtered.isEmpty()) {
                item {
                    Text("No events yet. Browse a page to collect inspector data.", color = Color(0xFF9CA3AF), fontSize = 12.sp, modifier = Modifier.padding(12.dp))
                }
            }
            items(filtered) { event ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1B23)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(9.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(event.type.uppercase(), color = Color(0xFFA78BFA), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.weight(1f))
                            Text(event.time, color = Color(0xFF71717A), fontSize = 9.sp)
                        }
                        Text(event.message, color = Color(0xFFE4E4E7), fontSize = 11.sp, lineHeight = 15.sp)
                    }
                }
            }
        }
    }
}
