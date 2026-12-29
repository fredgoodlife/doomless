package com.doomless.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color as AColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

enum class Screen { Home, SignIn, SignInHq, Inbox, Ads, Video, Designer, Brand, Radar, Social, Focus, Approvals, Brief, VoiceBrief, Search, Apps }

class MainActivity : ComponentActivity() {
    /** Changes whenever the user comes back or an app is added, so icons and events refresh. */
    private var refresh by mutableIntStateOf(0)
    private var homePresses by mutableIntStateOf(0)
    private var goTo by mutableStateOf<Screen?>(null)
    private var chat by mutableStateOf<String?>(null)

    private val packages = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            Device.enforce(c)
            refresh++
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(AColor.TRANSPARENT), SystemBarStyle.dark(AColor.TRANSPARENT))
        registerReceiver(packages, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        })
        CheckJob.schedule(this)
        Updater.relock(this)
        chat = intent.getStringExtra("chat")
        goTo = asked(intent)
        setContent { App(refresh, homePresses, goTo, chat, { chat = null }) { goTo = null } }
    }

    override fun onResume() {
        super.onResume()
        Device.enforce(this)
        refresh++
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) homePresses++
        asked(intent)?.let { goTo = it }
        intent.getStringExtra("chat")?.let { chat = it }
    }

    private fun asked(i: Intent) = i.getStringExtra("screen")?.let { n -> Screen.entries.firstOrNull { it.name == n } }

    override fun onDestroy() {
        unregisterReceiver(packages)
        super.onDestroy()
    }
}

private val tabs = listOf(
    "Dashboard" to Icons.DASHBOARD, "Goals" to Icons.GOALS, "Business" to Icons.BUSINESS, "Research" to Icons.RESEARCH,
)

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun App(refresh: Int, homePresses: Int, goTo: Screen?, chat: String?, onChatShown: () -> Unit, onShown: () -> Unit) {
    var chatToOpen by remember { mutableStateOf<String?>(null) }
    var picture by remember { mutableStateOf<java.io.File?>(null) }
    var boards by remember { mutableIntStateOf(0) }
    var screen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(Screen.Home) } // Android restarts the screen when the wallpaper changes
    var missing by remember { mutableStateOf<AppEntry?>(null) }
    val pager = rememberPagerState { tabs.size }
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val open: (AppEntry) -> Unit = { if (!Device.open(context, it)) missing = it }

    val signIn = { screen = Screen.SignIn }
    val home = { screen = Screen.Home }
    LaunchedEffect(homePresses) {
        if (homePresses > 0) { missing = null; picture = null; screen = Screen.Home; pager.scrollToPage(0) }
    }
    LaunchedEffect(goTo) { if (goTo != null) { screen = goTo; onShown() } }
    LaunchedEffect(chat) { if (chat != null) { chatToOpen = chat; screen = Screen.Inbox; onChatShown() } }
    LaunchedEffect(pager.currentPage) { focus.clearFocus() }
    // A home screen has nowhere to go back to.
    BackHandler { if (screen != Screen.Home) screen = Screen.Home }

    Box(Modifier.fillMaxSize().background(C.bg).systemBarsPadding().imePadding()) {
        when (screen) {
            Screen.Home -> Column(Modifier.fillMaxSize()) {
                HorizontalPager(pager, Modifier.weight(1f)) { page ->
                    when (page) {
                        0 -> DashboardTab(refresh, signIn) { screen = it }
                        1 -> GoalsTab({ picture = it }, boards) { screen = Screen.Focus }
                        2 -> BusinessTab(refresh, open) { screen = it }
                        else -> ResearchTab(refresh, signIn)
                    }
                }
                if (!WindowInsets.isImeVisible) TabBar(
                    current = pager.currentPage,
                    onTab = { scope.launch { pager.scrollToPage(it) } }, // no slide: a tap during it would be lost
                    onSearch = { screen = Screen.Search },
                )
            }
            Screen.SignIn -> SignInScreen(true, home, home)
            Screen.SignInHq -> SignInScreen(false, home) { screen = Screen.Ads }
            Screen.Inbox -> InboxScreen(refresh, chatToOpen, open) { chatToOpen = null; screen = Screen.Home }
            Screen.VoiceBrief -> VoiceBriefScreen(signIn, home)
            Screen.Approvals -> ApprovalsScreen(signIn, home)
            Screen.Brief -> BriefScreen({ screen = it }, home)
            Screen.Ads -> AdsScreen({ screen = Screen.SignInHq }, home)
            Screen.Designer -> StudioScreen(false, signIn, { screen = Screen.Brand }, home)
            Screen.Video -> StudioScreen(true, signIn, { screen = Screen.Brand }, home)
            Screen.Brand -> BrandScreen(signIn, home)
            Screen.Radar -> RadarScreen(signIn, home)
            Screen.Social -> SocialScreen(signIn, home)
            Screen.Focus -> FocusScreen(home)
            Screen.Apps -> AppsScreen(refresh, open, home)
            Screen.Search -> SearchScreen(refresh, open, { screen = Screen.Inbox }) { screen = Screen.Home }
        }
        picture?.let { f -> Box(Modifier.fillMaxSize().background(C.bg)) { PictureScreen(f) { picture = null; boards++ } } }
        missing?.let { MissingApp(it) { missing = null } }
    }
}

@Composable
private fun TabBar(current: Int, onTab: (Int) -> Unit, onSearch: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).clip(RoundedCornerShape(30.dp)).background(C.card).padding(6.dp)) {
            tabs.forEachIndexed { i, (name, icon) ->
                val on = i == current
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(if (on) C.raised else C.card)
                        .selectable(on, role = Role.Tab) { onTab(i) }.padding(vertical = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Glyph(icon, 21.dp, if (on) C.accent else C.muted)
                    Text(name, Modifier.padding(top = 3.dp), style = Small.copy(fontSize = 12.sp, lineHeight = 16.sp, color = if (on) C.ink else C.muted), maxLines = 1, softWrap = false)
                }
            }
        }
        RoundButton(Icons.MENU, "Menu", size = 56.dp, onClick = onSearch)
    }
}
