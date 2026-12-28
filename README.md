# Doomless

The smarter phone for entrepreneurs: a home screen that replaces the standard one on a Pixel.

| Tab | What's on it |
|---|---|
| **Dashboard** | Clock, calendar (today first, any week), real results with traffic lights from Growth HQ |
| **Goals** | Vision board (own photos, or made for you), vision, mission, top 3 goals for 2027, 3 daily non-negotiables |
| **Business** | One Inbox for Email, Slack, WhatsApp and texts (those apps have no icon), Claude, ChatGPT, Gemini, Ads Tinder, Video Editor, Approvals, Voice brief, Morning brief, Phone, Camera, Scan QR |

There is no browser. Links and QR codes open in one locked page that can't leave its website, and a link to a
feed opens that single post only. Chrome stays installed without an icon, as a sign-in window that can open sign-in pages only. Phone, Maps, Settings and the phone's own controls are behind the search button.
Which apps, clients and websites are allowed is set in `app/src/main/java/com/doomless/launcher/Catalog.kt`.

## Install on the Pixel

Needs a laptop with [Android platform tools](https://developer.android.com/tools/releases/platform-tools)
and a USB-C cable. The phone must have **no Google account on it yet**.

1. Settings → About phone → tap **Build number** 7 times.
2. Settings → System → Developer options → turn on **USB debugging**. Plug the phone in and tap **Allow**.
3. On the laptop, in the folder with `doomless.apk`:

   ```
   adb install doomless.apk
   adb shell dpm set-device-owner com.doomless.launcher/.AdminReceiver
   ```

   If the second command complains about accounts and you haven't added any, wait a minute and repeat it.

4. Press Home on the phone and choose **Doomless → Always**.
5. Now add your Google account, then set up Email, Slack and WhatsApp under Business → Inbox → Channels, and tap the AIs to install them.

Then let the unified inbox read notifications, and let links from other apps open in Doomless
(both can also be done on the phone later):

```
adb shell cmd notification allow_listener com.doomless.launcher/com.doomless.launcher.InboxService
adb shell cmd role add-role-holder android.app.role.BROWSER com.doomless.launcher
```

**To update** a phone that already runs Doomless: `adb install -r doomless.apk`. Unlock the app store first if it's locked.

The `dpm` command lets Doomless hide feed apps and browsers. To undo it: search button → bottom of the list →
**Release control**.

## Updates without a cable

Doomless reads `latest.json` from the public repo `fredgoodlife/doomless-releases` (only the finished app goes there,
never the code): `{"version": 27, "name": "3.1", "notes": "What's new", "url": "https://…/doomless.apk", "sha256": "…"}`.
`version` must be higher than the one on the phone, and the app must be signed with the same key.

## Builds

Every push is compiled, then used on a virtual Pixel with a pretend Growth HQ (`ci/growth-hq`, made-up numbers). The app, screenshots and logs land on the
`ci-output` branch. Builds are signed with a **test key** stored in this repo, so make a private key
before selling any phones.
