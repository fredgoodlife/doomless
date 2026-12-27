package com.doomless.launcher

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color as AColor
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.journeyapps.barcodescanner.CaptureActivity

/** Decides how far a link may travel. */
object LinkRules {
    private val shortSecond = setOf("co", "com", "org", "net", "gov", "ac", "edu", "ltd", "me")
    private val searchHosts = setOf("bing.com", "duckduckgo.com", "yahoo.com", "ecosia.org", "startpage.com", "baidu.com", "yandex.com")

    fun site(host: String?): String {
        val p = host.orEmpty().lowercase().trimEnd('.').split('.')
        if (p.size <= 2 || p.last().toIntOrNull() != null) return p.joinToString(".")
        return p.takeLast(if (p.last().length == 2 && p[p.size - 2] in shortSecond) 3 else 2).joinToString(".")
    }
    private fun google(site: String) = site.startsWith("google.")
    fun feed(uri: Uri) = site(uri.host) in Catalog.blockedSites && !allowedPart(uri)
    fun signInWindow(uri: Uri) = matches(uri, Catalog.signInWindow)
    private fun allowedPart(uri: Uri) = matches(uri, Catalog.allowedSites)
    private fun matches(uri: Uri, rules: List<String>): Boolean {
        val host = uri.host.orEmpty().lowercase()
        return rules.any { rule ->
            val h = rule.substringBefore('/'); val path = rule.substringAfter('/', "")
            (host == h || host.endsWith(".$h")) && (path.isEmpty() || uri.path.orEmpty().trimStart('/').let { it == path || it.startsWith("$path/") })
        }
    }

    /** Search engines and feed home pages are a way to everywhere, so they never open. */
    fun refused(uri: Uri): Boolean {
        val site = site(uri.host); val path = uri.path.orEmpty().trim('/')
        if (site in searchHosts) return true
        if (google(site)) return uri.host.orEmpty().let { it == site || it == "www.$site" } && (path.isEmpty() || path == "search" || path == "webhp")
        return feed(uri) && path.isEmpty()
    }

    /** May the page opened as [home] go on to [next]? The same website, and for a feed only the same page. */
    fun mayFollow(home: Uri, next: Uri): Boolean {
        if (refused(next)) return false
        if (!feed(home) && matches(next, Catalog.signInServices)) return true
        if (feed(home)) return site(home.host) == site(next.host) && home.path.orEmpty().trimEnd('/') == next.path.orEmpty().trimEnd('/')
        if (google(site(home.host))) return next.host == home.host || next.host == "accounts.google.com"
        return site(home.host) == site(next.host) && !feed(next)
    }
    private val url = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)
    fun find(text: String): List<String> = url.findAll(text).map { it.value.trimEnd('.', ',', ')', ']', '!', '?', ';', ':', '\'') }.distinct().toList()
}

/** One link, one website: no address bar, no search, no tabs. */
class LinkActivity : ComponentActivity() {
    private var link by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(AColor.TRANSPARENT), SystemBarStyle.dark(AColor.TRANSPARENT))
        show(intent)
        setContent {
            val l = link
            if (l == null || l.scheme?.lowercase() !in listOf("http", "https")) finish() else key(l) { LinkPage(l) { finish() } }
        }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); show(intent) }

    private fun show(i: Intent) {
        val u = i.data ?: return
        if (LinkRules.signInWindow(u) && !LinkRules.refused(u) && Device.inControl(this)) { Device.signInWindow(this, u); finish() } else link = u
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LinkPage(first: Uri, onClose: () -> Unit) {
    var home by remember { mutableStateOf<Uri?>(null) } // fixed once the link, and any redirects it makes, has landed
    var title by remember { mutableStateOf(LinkRules.site(first.host)) }
    var note by remember { mutableStateOf(if (LinkRules.refused(first)) "That page isn't available on this phone." else null) }
    var google by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var web by remember { mutableStateOf<WebView?>(null) }
    BackHandler { val w = web; if (w != null && w.canGoBack()) w.goBack() else onClose() }
    Column(Modifier.fillMaxSize().background(C.bg).systemBarsPadding().imePadding()) {
        Row(Modifier.padding(horizontal = 16.dp)) { TopBar(title, onClose) }
        note?.let { Text(it, Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 10.dp), style = Small.copy(color = C.accent)) }
        if (google) Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 14.dp)) {
            Text("Google only signs you in through its own window. Sign in there and carry on in it.", Modifier.padding(bottom = 10.dp), style = Small)
            Pill("Continue with Google", true) { Device.signInWindow(ctx, home ?: first); onClose() }
        }
        if (LinkRules.refused(first)) return@Column
        AndroidView(
            factory = {
                WebView(ctx).apply {
                    web = this
                    setBackgroundColor(AColor.WHITE)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.setSupportMultipleWindows(false)
                    setDownloadListener { _, _, _, _, _ -> note = "Downloads aren't available here." }
                    webViewClient = object : WebViewClient() {
                        private fun allowed(next: Uri): Boolean {
                            val h = home
                            // Before the link has landed only its own redirects can run, but never to a search page.
                            val ok = if (h == null) !LinkRules.refused(next) else LinkRules.mayFollow(h, next)
                            if (!ok) note = "This link only opens ${LinkRules.site((h ?: first).host)}."
                            return ok
                        }
                        override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                            if (!r.isForMainFrame) return r.url.scheme !in listOf("http", "https", "about", "data", "blob")
                            if (r.url.scheme !in listOf("http", "https")) { if (r.hasGesture() || r.isRedirect || home == null) handOver(r.url); return true }
                            if (r.url.host == "accounts.google.com") { google = true; return true }
                            return !allowed(r.url)
                        }
                        // Single-page sites change address without loading, so the address is checked too.
                        override fun doUpdateVisitedHistory(v: WebView, url: String, reload: Boolean) {
                            val h = home ?: return
                            val next = Uri.parse(url)
                            if (next.scheme in listOf("http", "https") && !LinkRules.mayFollow(h, next)) {
                                note = "This link only opens ${if (LinkRules.feed(h)) "one page" else LinkRules.site(h.host)}."
                                v.stopLoading(); v.loadUrl(h.toString())
                            }
                        }
                        override fun onPageFinished(v: WebView, url: String) {
                            val u = Uri.parse(url)
                            if (home == null && u.scheme in listOf("http", "https")) { home = u; title = LinkRules.site(u.host) }
                        }
                        override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) { if (r.isForMainFrame) note = "This page couldn't be loaded." }

                        /** Phone numbers, maps, or an app finishing its sign-in. */
                        private fun handOver(u: Uri) {
                            val i = if (u.scheme == "intent") runCatching { Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME) }.getOrNull() else Intent(Intent.ACTION_VIEW, u)
                            i?.apply { addCategory(Intent.CATEGORY_BROWSABLE); component = null; selector = null; flags = Intent.FLAG_ACTIVITY_NEW_TASK }
                            if (i == null || i.data?.scheme in listOf("file", "content", "javascript") || runCatching { ctx.startActivity(i) }.isFailure) note = "No app on this phone opens that."
                        }
                    }
                    // Growth HQ opens already signed in.
                    val store = Store(ctx)
                    if (store.hqSession != null && first.host == Uri.parse(store.hqUrl).host) CookieManager.getInstance().setCookie(store.hqUrl, store.hqSession + "; HttpOnly; Path=/")
                    loadUrl(first.toString())
                }
            },
            modifier = Modifier.weight(1f).fillMaxWidth(), onRelease = { it.destroy() },
        )
    }
}

/** The QR scanner, upright. */
class ScanActivity : CaptureActivity()
