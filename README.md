# Doomless

The smarter phone for entrepreneurs: a home screen that replaces the standard one on a Pixel.

| Tab | What's on it |
|---|---|
| **Widgets** | Clock, calendar, results (sample numbers until a source is connected) |
| **Goals** | Editable text: vision, mission, top 3 goals for 2027, 3 daily non-negotiables |
| **Business** | Email, Slack, AIs, WhatsApp |
| **Content** | Camera, Ads Tinder (sample ads), AI Video Editor (saves drafts; the AI isn't connected) |

Phone, Maps, Settings and the rest of the approved apps are behind the search button.
Which apps are allowed or blocked is set in `app/src/main/java/com/doomless/launcher/Catalog.kt`.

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
5. Now add your Google account, then tap Slack, WhatsApp and the AIs to install them.

The second command lets Doomless hide feed apps. To undo it: search button → bottom of the list →
**Release control**.

## Builds

Every push is compiled, then used on a virtual Pixel. The app, screenshots and logs land on the
`ci-output` branch. Builds are signed with a **test key** stored in this repo, so make a private key
before selling any phones.
