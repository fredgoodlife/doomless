package com.doomless.launcher

/** Everything that decides what is, and isn't, on the phone lives in this file. */
data class AppEntry(val name: String, val icon: String, val packages: List<String>)

object Icons {
    const val WIDGETS = "M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z"
    const val GOALS = "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8z"
    const val BUSINESS = "M4 8h16v11H4zM9 8V5h6v3M4 13h16"
    const val CONTENT = "M4 6h12v12H4zM16 10l5-3v10l-5-3z"
    const val MENU = "M4 7h16M4 12h16M4 17h16"
    const val SEARCH = "M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM20 20l-4-4"
    const val MAIL = "M3 6h18v12H3zM3 7l9 6 9-6"
    const val SLACK = "M9 3v18M15 3v18M3 9h18M3 15h18"
    const val AI = "M12 3l2.2 5.8L20 11l-5.8 2.2L12 19l-2.2-5.8L4 11l5.8-2.2z"
    const val WHATSAPP = "M4 5h16v11H9l-5 4z"
    const val CAMERA = "M4 8h3l2-3h6l2 3h3v11H4zM12 10.5a3 3 0 1 0 0 6 3 3 0 0 0 0-6z"
    const val SWIPE = "M7 5h10v14H7zM3 8v8M21 8v8"
    const val PHONE = "M6 3h4l1.5 5-2.5 1.5a11 11 0 0 0 5.5 5.5L16 12.5l5 1.5v4a2 2 0 0 1-2 2A16 16 0 0 1 4 5a2 2 0 0 1 2-2z"
    const val CALENDAR = "M4 6h16v14H4zM4 10h16M8 3v4M16 3v4"
    const val MAPS = "M12 21s-6-5.5-6-10a6 6 0 0 1 12 0c0 4.5-6 10-6 10zM12 9.5a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3z"
    const val BROWSER = "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18"
    const val SETTINGS = "M4 7h10M18 7h2M4 17h2M10 17h10M16 5v4M8 15v4"
    const val BACK = "M15 5l-7 7 7 7"
    const val CROSS = "M6 6l12 12M18 6L6 18"
    const val DASHBOARD = "M4 20V11M10 20V4M16 20v-6M22 20H2"
    const val INBOX = "M4 13l3-8h10l3 8v6H4zM4 13h5l1 3h4l1-3h5"
    const val CHECK = "M5 12l5 5 9-10"
    const val BRIEF = "M12 7a5 5 0 1 0 0 10 5 5 0 0 0 0-10zM12 1v2M12 21v2M1 12h2M21 12h2M4 4l1.500 1.500M18.500 18.500L20 20M4 20l1.500-1.500M18.500 5.500L20 4"
    const val PLAY = "M8 5l11 7-11 7z"
    const val NEXT = "M9 5l7 7-7 7"
    const val QR = "M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h2v2h-2zM18 14h2v2h-2zM14 18h2v2h-2zM18 18h2v2h-2z"
    const val PLUS = "M12 5v14M5 12h14"
    const val SEND = "M4 12l16-8-5 16-4-6zM11 14l9-10"
    const val MIC = "M12 3a3 3 0 0 0-3 3v5a3 3 0 0 0 6 0V6a3 3 0 0 0-3-3zM6 11a6 6 0 0 0 12 0M12 17v4"
    const val STOP = "M7 7h10v10H7z"
    const val MUSIC = "M9 18V5l10-2v13M9 18a3 3 0 1 1-6 0 3 3 0 0 1 6 0zM19 16a3 3 0 1 1-6 0 3 3 0 0 1 6 0z"
    const val PODCAST = "M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6zM11 15l-1 6h4l-1-6M6 17a8 8 0 1 1 12 0"
    const val BRUSH = "M20 4L10 14M20 4l-7 12-3-2zM10 14c-3 0-3 5-7 5 4 3 9 1 9-3"
    const val PALETTE = "M12 3a9 9 0 1 0 0 18c2 0 1.500-2.500 1-3.500-.6-1.500.4-2.500 2-2.500h2.500A3.500 3.500 0 0 0 21 11.500C21 6.500 17 3 12 3zM8 11h.01M11 7.500h.01M15.500 8.500h.01"
    const val RADAR = "M12 3a9 9 0 1 0 9 9M12 8a4 4 0 1 0 4 4M12 12l8-8"
    const val SHARE = "M12 15V4M8 8l4-4 4 4M5 13v7h14v-7"
    const val TREND = "M4 18l6-6 4 4 6-9M15 7h5v5"
    const val RESEARCH = "M9 3h6M10 3v6L4.500 18.500A1.700 1.700 0 0 0 6 21h12a1.700 1.700 0 0 0 1.500-2.500L14 9V3M7.500 14h9"
    const val LOCK = "M6 11h12v9H6zM8 11V8a4 4 0 0 1 8 0v3"
    const val SAVE = "M12 20s-8-5-8-11a4.5 4.5 0 0 1 8-2.8A4.5 4.5 0 0 1 20 9c0 6-8 11-8 11z"
}

object Catalog {
    val email = AppEntry("Email", Icons.MAIL, listOf("com.google.android.gm"))
    val slack = AppEntry("Slack", Icons.SLACK, listOf("com.Slack"))
    val whatsapp = AppEntry("WhatsApp", Icons.WHATSAPP, listOf("com.whatsapp", "com.whatsapp.w4b"))
    val messenger = AppEntry("Messenger", Icons.WHATSAPP, listOf("com.facebook.orca"))
    val messages = AppEntry("Messages", Icons.WHATSAPP, listOf("com.google.android.apps.messaging"))

    /** They do the sending and receiving, without an icon of their own: people only see the Inbox. */
    val channels = listOf(email, slack, whatsapp, messenger, messages)
    val ais = listOf(
        AppEntry("Claude", Icons.AI, listOf("com.anthropic.claude")),
        AppEntry("ChatGPT", Icons.AI, listOf("com.openai.chatgpt")),
        AppEntry("Gemini", Icons.AI, listOf("com.google.android.apps.bard")),
    )

    /** Not on a tab, but reachable from search. */
    val utilities = listOf(
        AppEntry("Phone", Icons.PHONE, listOf("com.google.android.dialer", "com.android.dialer")),
        AppEntry("Calendar", Icons.CALENDAR, listOf("com.google.android.calendar", "com.android.calendar")),
        AppEntry("Maps", Icons.MAPS, listOf("com.google.android.apps.maps")),
        AppEntry("Settings", Icons.SETTINGS, listOf("com.android.settings")),
    )
    /** Things to listen to: they have an end, or play while you work. */
    val media = listOf(
        AppEntry("Spotify", Icons.MUSIC, listOf("com.spotify.music")),
        AppEntry("Podcasts", Icons.PODCAST, listOf("au.com.shiftyjelly.pocketcasts", "de.danoeh.antennapod", "fm.castbox.audiobook.radio.podcast", "com.bambuna.podcastaddict")),
    )
    val authy = AppEntry("Authy", Icons.LOCK, listOf("com.authy.authy"))
    val searchable = ais + authy + media + utilities
    val phone = utilities.first { it.name == "Phone" }

    /** Where new versions of Doomless are published. */
    const val UPDATES = "https://raw.githubusercontent.com/fredgoodlife/doomless-releases/main/latest.json"

    /** Whose deck Ads Tinder shows, as Growth HQ calls it. */
    const val client = "prasanna"

    /** Whose notifications land in the unified inbox. */
    val inboxApps = mapOf(
        "com.whatsapp" to "WhatsApp", "com.whatsapp.w4b" to "WhatsApp", "com.Slack" to "Slack",
        "com.google.android.gm" to "Email", "com.facebook.orca" to "Messenger", "com.google.android.apps.messaging" to "Messages",
    )

    /**
     * There is no browser on a Doomless phone: links open in LinkActivity, and these stay hidden.
     * Chrome is the exception. Google only allows its sign-in in a real browser, so Chrome stays on the phone
     * without an icon, and can open nothing but the sign-in pages below.
     */
    val browsers = listOf(
        "com.chrome.beta", "org.mozilla.firefox", "com.opera.browser", "com.opera.mini.native",
        "com.brave.browser", "com.microsoft.emmx", "com.duckduckgo.mobile.android", "com.sec.android.app.sbrowser", "com.vivaldi.browser",
    )

    /** Feed websites. A link to one opens that single page and nothing else; a domain covers everything under it. */
    val blockedSites = listOf(
        "instagram.com", "tiktok.com", "youtube.com", "youtu.be", "twitter.com", "x.com", "facebook.com", "fb.com",
        "reddit.com", "snapchat.com", "pinterest.com", "threads.net", "threads.com",
    )

    /** Where the apps on this phone sign in. These open in Chrome's locked sign-in window. */
    val signInWindow = listOf(
        "accounts.google.com", "auth.openai.com", "auth0.openai.com", "claude.ai", "slack.com",
        "login.microsoftonline.com", "login.live.com", "appleid.apple.com", "idmsa.apple.com",
    )
    /** Sign-in services a website may hand over to inside its own locked page. */
    val signInServices = listOf(
        "login.microsoftonline.com", "login.live.com", "appleid.apple.com", "idmsa.apple.com", "accounts.shopify.com",
        "github.com/login", "auth0.com", "okta.com", "onelogin.com", "facebook.com/login", "facebook.com/login.php", "facebook.com/dialog",
    )

    /** The parts of those sites a business needs: ads managers, sign-in and creator tools. */
    val allowedSites = listOf(
        "business.facebook.com", "adsmanager.facebook.com", "developers.facebook.com", "facebook.com/ads",
        "facebook.com/adsmanager", "facebook.com/business", "facebook.com/login", "facebook.com/login.php",
        "facebook.com/checkpoint", "facebook.com/two_step_verification", "facebook.com/dialog", "facebook.com/privacy/consent",
        "ads.tiktok.com", "business.tiktok.com", "seller.tiktok.com", "seller-uk.tiktok.com",
        "studio.youtube.com", "accounts.youtube.com", "ads.x.com", "ads.twitter.com", "ads.reddit.com",
        "ads.snapchat.com", "ads.pinterest.com", "business.pinterest.com",
    )

    /** Hidden as soon as Doomless controls the phone, including ones that ship with a Pixel. */
    val feeds = listOf(
        "com.instagram.android", "com.instagram.barcelona", "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill", "com.google.android.youtube", "com.twitter.android",
        "com.facebook.katana", "com.reddit.frontpage", "com.snapchat.android", "com.pinterest",
    )
}
