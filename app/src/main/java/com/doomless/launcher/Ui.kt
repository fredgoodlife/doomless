package com.doomless.launcher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap

object C {
    val bg = Color(0xFF0B0C0E)
    val card = Color(0xFF131518)
    val raised = Color(0xFF1C1F23)
    val line = Color(0xFF25282D)
    val ink = Color(0xFFF2F3F0)
    val muted = Color(0xFFA9ADA6)
    val accent = Color(0xFFFF6A2B)
    val good = Color(0xFF7BD88F)
}

val Grotesk = FontFamily(Font(R.font.space_grotesk_500, FontWeight.Medium), Font(R.font.space_grotesk_700, FontWeight.Bold))
val Inter = FontFamily(Font(R.font.inter_400, FontWeight.Normal), Font(R.font.inter_500, FontWeight.Medium))

val Title = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 34.sp, letterSpacing = (-0.6).sp, color = C.ink)
val Heading = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.Medium, fontSize = 19.sp, lineHeight = 24.sp, color = C.ink)
val Body = TextStyle(fontFamily = Inter, fontSize = 16.sp, lineHeight = 23.sp, color = C.ink)
val Small = TextStyle(fontFamily = Inter, fontSize = 13.sp, lineHeight = 18.sp, color = C.muted)

@Composable
fun Glyph(d: String, size: Dp = 26.dp, color: Color = C.ink) {
    val path = remember(d) { PathParser().parsePathString(d).toPath() }
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        scale(s, s, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(path, color, style = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** The app's own icon when it is installed, our line icon when it isn't. */
@Composable
fun AppIcon(app: AppEntry, size: Dp = 60.dp) {
    val c = LocalContext.current
    val pkg = Device.installed(c, app)
    val bmp = remember(pkg) {
        pkg?.let { runCatching { c.packageManager.getApplicationIcon(it).toBitmap(168, 168).asImageBitmap() }.getOrNull() }
    }
    if (bmp != null) Image(bmp, null, Modifier.size(size).clip(RoundedCornerShape(size * 0.31f)))
    else IconTile(app.icon, size)
}

@Composable
fun IconTile(d: String, size: Dp = 60.dp, accent: Boolean = false) {
    Box(
        Modifier.size(size).background(if (accent) C.accent else C.raised, RoundedCornerShape(size * 0.31f)),
        contentAlignment = Alignment.Center,
    ) { Glyph(d, size * 0.44f, if (accent) C.bg else C.ink) }
}

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(C.card).padding(20.dp), content = content)

@Composable
fun Pill(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(24.dp)).background(if (selected) C.accent else C.raised)
            .clickable(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = Body.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium, color = if (selected) C.bg else C.ink)) }
}

@Composable
fun RoundButton(icon: String, label: String, accent: Boolean = false, size: Dp = 48.dp, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size / 2)).background(if (accent) C.accent else C.raised)
            .clickable(onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Glyph(icon, size * 0.44f, if (accent) C.bg else C.ink) }
}

@Composable
fun TopBar(title: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundButton(Icons.BACK, "Back", onClick = onBack)
        Text(title, Modifier.weight(1f).padding(start = 14.dp), style = Heading)
        trailing()
    }
}
