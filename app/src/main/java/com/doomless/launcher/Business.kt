package com.doomless.launcher

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

@Composable
fun BusinessTab(refresh: Int, open: (AppEntry) -> Unit, go: (Screen) -> Unit) = Page {
    val c = LocalContext.current
    var scanned by remember { mutableStateOf<String?>(null) }
    val scan = rememberLauncherForActivityResult(ScanContract()) { r ->
        r.contents?.trim()?.let { if (it.startsWith("http://", true) || it.startsWith("https://", true)) Device.link(c, it) else scanned = it }
    }
    LaunchedEffect(Unit) { Inbox.load(c) }
    val chats by Inbox.chats.collectAsState()
    val unread = chats.filter { it.unread }
    val approvals by produceState(0, refresh) { value = if (Hq(c).signedIn) runCatching { Hq(c).approvals().size }.getOrDefault(0) else 0 }

    Card(Modifier.clickable { go(Screen.Inbox) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Glyph(Icons.INBOX, 24.dp, C.accent)
            Text("Inbox", Modifier.weight(1f).padding(start = 12.dp), style = Heading)
            if (unread.isNotEmpty()) Text("${unread.size} new", Modifier.background(C.accent, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 3.dp), style = Small.copy(color = C.bg))
        }
        if (unread.isEmpty()) Text(if (remember(refresh) { Inbox.allowed(c) }) "You're all caught up" else "Email, Slack, WhatsApp and texts in one place. Tap to switch it on.", Modifier.padding(top = 10.dp), style = Body.copy(color = C.muted))
        unread.take(3).forEach {
            Row(Modifier.padding(top = 10.dp)) {
                Text(it.name, Modifier.widthIn(max = 130.dp), style = Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(it.last.text.replace('\n', ' '), Modifier.padding(start = 10.dp), style = Body.copy(color = C.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    key(refresh) {
        Tiles { Catalog.ais.forEach { Tile(it.name, icon = { AppIcon(it, 64.dp) }) { open(it) } } }
    }
    Tiles {
        Tile("Ads Tinder", icon = { IconTile(Icons.SWIPE, 64.dp, true) }) { go(Screen.Ads) }
        Tile("Video Editor", icon = { IconTile(Icons.CONTENT, 64.dp, true) }) { go(Screen.Video) }
        Tile("Approvals", approvals, { IconTile(Icons.CHECK, 64.dp, true) }) { go(Screen.Approvals) }
    }
    Tiles {
        Tile("Voice brief", icon = { IconTile(Icons.MIC, 64.dp, true) }) { go(Screen.VoiceBrief) }
        Tile("Morning brief", icon = { IconTile(Icons.BRIEF, 64.dp, true) }) { go(Screen.Brief) }
        Tile(Catalog.phone.name, icon = { AppIcon(Catalog.phone, 64.dp) }) { open(Catalog.phone) }
    }
    Tiles {
        Tile("Camera", icon = { IconTile(Icons.CAMERA, 64.dp) }) { Device.camera(c) }
        Tile("Scan QR", icon = { IconTile(Icons.QR, 64.dp) }) {
            scanned = null
            scan.launch(ScanOptions().setCaptureActivity(ScanActivity::class.java).setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt("Point at a QR code").setBeepEnabled(false).setOrientationLocked(true))
        }
        Spacer(Modifier.width(100.dp))
    }
    scanned?.let { Card(Modifier.padding(top = 8.dp).clickable { scanned = null }) { Text("That code isn't a link. It says:", style = Small); Text(it, Modifier.padding(top = 4.dp), style = Body) } }
}

@Composable
private fun Tiles(content: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, content = content)
