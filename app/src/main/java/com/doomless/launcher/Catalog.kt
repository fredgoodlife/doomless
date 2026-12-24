package com.doomless.launcher

/** Everything that decides what is, and isn't, on the phone lives in this file. */
data class AppEntry(val name: String, val icon: String, val packages: List<String>)

object Icons {
    const val WIDGETS = "M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z"
    const val GOALS = "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8z"
    const val BUSINESS = "M4 8h16v11H4zM9 8V5h6v3M4 13h16"
    const val CONTENT = "M4 6h12v12H4zM16 10l5-3v10l-5-3z"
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
    const val SAVE = "M12 20s-8-5-8-11a4.5 4.5 0 0 1 8-2.8A4.5 4.5 0 0 1 20 9c0 6-8 11-8 11z"
}

object Catalog {
    val email = AppEntry("Email", Icons.MAIL, listOf("com.google.android.gm"))
    val slack = AppEntry("Slack", Icons.SLACK, listOf("com.Slack"))
    val whatsapp = AppEntry("WhatsApp", Icons.WHATSAPP, listOf("com.whatsapp", "com.whatsapp.w4b"))
    val ais = listOf(
        AppEntry("Claude", Icons.AI, listOf("com.anthropic.claude")),
        AppEntry("ChatGPT", Icons.AI, listOf("com.openai.chatgpt")),
        AppEntry("Gemini", Icons.AI, listOf("com.google.android.apps.bard")),
    )

    /** Not on a tab, but reachable from search. */
    val utilities = listOf(
        AppEntry("Phone", Icons.PHONE, listOf("com.google.android.dialer", "com.android.dialer")),
        AppEntry("Messages", Icons.WHATSAPP, listOf("com.google.android.apps.messaging")),
        AppEntry("Calendar", Icons.CALENDAR, listOf("com.google.android.calendar", "com.android.calendar")),
        AppEntry("Maps", Icons.MAPS, listOf("com.google.android.apps.maps")),
        AppEntry("Browser", Icons.BROWSER, listOf("com.android.chrome")),
        AppEntry("Settings", Icons.SETTINGS, listOf("com.android.settings")),
    )
    val searchable = listOf(email, slack, whatsapp) + ais + utilities

    /** Hidden as soon as Doomless controls the phone, including ones that ship with a Pixel. */
    val feeds = listOf(
        "com.instagram.android", "com.instagram.barcelona", "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill", "com.google.android.youtube", "com.twitter.android",
        "com.facebook.katana", "com.reddit.frontpage", "com.snapchat.android", "com.pinterest",
    )
}
