package com.doomless.launcher

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun Page(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(top = 28.dp, bottom = 12.dp),
    content = content,
)

@Composable
fun Field(value: String, label: String, hint: String, modifier: Modifier = Modifier, secret: Boolean = false, minHeight: Int = 52, onChange: (String) -> Unit) = BasicTextField(
    value, onChange, modifier.fillMaxWidth().semantics { contentDescription = label },
    textStyle = Body, cursorBrush = SolidColor(C.accent), singleLine = minHeight <= 52,
    visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
    keyboardOptions = if (secret) KeyboardOptions(keyboardType = KeyboardType.Password) else KeyboardOptions.Default,
    decorationBox = { inner ->
        Box(Modifier.fillMaxWidth().heightIn(min = minHeight.dp).background(C.raised, RoundedCornerShape(20.dp)).padding(horizontal = 18.dp, vertical = 14.dp)) {
            if (value.isEmpty()) Text(hint, style = Body.copy(color = C.muted))
            inner()
        }
    },
)

/** A picture kept in Growth HQ (behind the sign-in). */
@Composable
fun HqImage(path: String, label: String, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Crop) {
    val c = LocalContext.current
    val bmp by produceState<Bitmap?>(null, path) { value = runCatching { Hq(c).image(path) }.getOrNull() }
    bmp?.let { Image(it.asImageBitmap(), label, modifier, contentScale = scale) } ?: Box(modifier.background(C.raised))
}

@Composable
fun SignInScreen(prasanna: Boolean, onBack: () -> Unit, onDone: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(if (prasanna) Store(c).ccUrl else Store(c).hqUrl) }
    var password by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val name = if (prasanna) "Prasanna Control Center" else "Growth HQ"
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
        TopBar(name, onBack)
        Text(if (prasanna) "Sign in once, and Prasanna lives here." else "Sign in once to swipe real ads.", Modifier.padding(vertical = 16.dp), style = Title)
        Field(url, "$name address", "https://", Modifier.padding(bottom = 12.dp)) { url = it }
        Field(password, "Password", "Your $name password", secret = true) { password = it }
        problem?.let { Text(it, Modifier.padding(top = 12.dp), style = Body.copy(color = C.accent)) }
        Pill(if (busy) "Signing in…" else "Sign in", true, Modifier.padding(top = 20.dp).fillMaxWidth()) {
            if (busy || password.isEmpty()) return@Pill
            busy = true
            scope.launch {
                problem = if (prasanna) Cc(c).signIn(url, password) else Hq(c).signIn(url, password)
                busy = false
                if (problem == null) onDone() else if (problem == "Wrong password") password = ""
            }
        }
        Text("The phone keeps the sign-in, not the password. It lasts 60 days.", Modifier.padding(top = 14.dp), style = Small)
    }
}

/** For tools that need Growth HQ when it isn't connected. */
@Composable
fun NeedsHq(line: String, onSignIn: () -> Unit) = Column(Modifier.padding(top = 20.dp)) {
    Text(line, style = Body.copy(color = C.muted))
    Pill("Connect Growth HQ", true, Modifier.padding(top = 18.dp), onSignIn)
}

@Composable
fun Tile(name: String, badge: Int = 0, icon: @Composable () -> Unit, onClick: () -> Unit) = Column(
    Modifier.width(100.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick).padding(vertical = 10.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Box {
        icon()
        if (badge > 0) Box(Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-6).dp).background(C.ink, RoundedCornerShape(12.dp)).padding(horizontal = 7.dp, vertical = 2.dp)) {
            Text("$badge", style = Small.copy(color = C.bg))
        }
    }
    Text(name, Modifier.padding(top = 9.dp), style = Small.copy(color = C.ink))
}

@Composable
fun NeedsPrasanna(line: String, onSignIn: () -> Unit) = Column(Modifier.padding(top = 20.dp)) {
    Text(line, style = Body.copy(color = C.muted))
    Pill("Connect Prasanna", true, Modifier.padding(top = 18.dp), onSignIn)
}
