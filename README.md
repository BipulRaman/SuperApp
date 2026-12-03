# SuperApp

A tiny native Android app (Kotlin) that opens **Facebook**, **Instagram**, **X / Twitter**, **LinkedIn** and **Meta Business Suite** in real `WebView`s — cookies, logins, media, uploads and downloads behave like a normal mobile browser.

| Home screen | Site screen |
|---|---|
| Lite mode switch, then compact branded cards, two per row and one per account, short enough that the sites fit without scrolling (a green dot marks the ones already loaded), and **Add account** | Full-screen WebView; toolbar with a menu drawer to switch accounts (Lite mode at its top, link settings and app version at its bottom), close, reload and share |

---

## Why it's fast

- **Tiny:** about 120 KB with no native libraries. One Activity and a few views, so it starts instantly.
- **Sites stay alive:** each site's (and each account's) WebView is created once and then kept, so going back to it is instant and lands exactly where you left it.
- **No waiting on loads:** content shows as soon as it paints, under a slim progress bar.
- **Warm engine:** the WebView engine is pre-warmed right after the first frame, so even the first tap is quick.

Other details: X loads `x.com` directly instead of going through two redirects, and if the page renderer crashes or is killed for memory, SuperApp returns to the grid instead of crashing.

### Battery

Pages only run while a site is on screen:

- **Leaving the app** (home button, screen off, another app) stops all audio and video, then pauses every page's scripts, timers and layout until you're back. SuperApp has no background services, alarms, location access or push, so it does nothing in the background.
- **On the home grid**, every site is paused the same way.
- **Sites you switch away from** stop their audio and video, embedded players (YouTube…) included, and WebView throttles their timers.
- **Battery Saver on:** only one site (one account) stays loaded (opening another closes the rest) and no WebView is pre-warmed. Battery Saver also turns on dark theme, which the sites follow (they always follow the system's light/dark setting); SuperApp's own screens are always dark.
- **Lite mode** (switch at the top of the home screen and of the menu): videos load and play only when you tap them, on every site. The feeds otherwise autoplay videos and download them ahead as you scroll — Facebook's NASA page pulled 20 MB in 30 s even with autoplay blocked — which is where most data and battery go. In Lite mode a video you haven't tapped can't start, doesn't preload, and its player's video downloads wait (without failing) until you tap it; on most sites its stream isn't even connected until then, so tapping one video doesn't load the others. Measured with Lite mode on: 0 bytes of video before a tap on Facebook, X and LinkedIn, and on X a tap loaded only the tapped video; X's feed used 0 MB of video instead of 79.5 MB and a third less CPU. Lite mode itself costs no battery: it does nothing on its own (no timers or polling), only a quick check when a page requests something or a video event happens — on a page without videos the CPU use was the same. Audio also only plays when tapped, and pages are told to save data (`navigator.connection.saveData`). Off by default; SuperApp remembers it.
- **Facebook's page fix** only reacts to changes in Facebook's pinned bars, so it costs next to nothing while the feed scrolls and updates.

---

## Several accounts on a site

Use two Facebook accounts (or Instagram, X, LinkedIn…) side by side, each in a tab of its own:

- **Add one:** tap **Add account** (home screen or menu) and pick the site, or long-press a site's tile → **Add another … account**. The new account opens on the site's sign-in page. Up to 9 accounts per site.
- **Kept apart:** every added account has its own WebView profile: its own cookies and logins, local storage, IndexedDB, cache and service workers, and its pages run in a page renderer of their own. Nothing in it is visible to any other account, and nothing of theirs to it. Its pop-ups ("Continue with Google"…), the links shown over it and its downloads all use its own profile and cookies. A site's first account keeps the storage SuperApp has always used, so existing logins stay.
- **Told apart:** once a site has several accounts, each one's tile, menu row and toolbar chip carry its number on a dot of its own color, and it's named "Account 1", "Account 2"… or by its nickname.
- **Nicknames:** tap the ✎ next to "Account 2" (on its home tile or in the menu), or long-press the account → **Edit nickname**, and type one, e.g. "Work". The toolbar then reads "Facebook · Work". Clear it to go back to "Account 2". A site's only account can have a nickname too (long-press its tile).
- **Remove one:** long-press an added account → **Remove account**. You're signed out right away (its cookies and site data are cleared), and the rest of its data is deleted the next time SuperApp starts. A site's first account can't be removed; sign out on the site instead.
- **Links from other apps:** when the site has several accounts, SuperApp asks which one opens the link ("Open in which Facebook account?", with the link shown); **Cancel** leaves it unopened. A site with one account opens it right away.
- Needs an up-to-date **Android System WebView** (one that supports profiles). On an older one, **Add account** says so, and accounts added earlier don't open rather than share another account's logins.

---

## Meta Business Suite

The **Business Suite** tile opens [Meta Business Suite](https://business.facebook.com/latest/home) to manage your Facebook Pages and Instagram business accounts: posts, inbox, insights.

- **Desktop site.** Meta builds Business Suite for computers and sends phone browsers to its app, so this tile loads it the way Chrome's **Desktop site** option does: Chrome's desktop user agent and matching client hints. Pinch to zoom where its pages are small. The other sites keep their phone versions.
- **Login.** It signs in with Facebook, so its first account shares the login of Facebook's first account (same cookies, like two tabs in a browser): signed in on one, signed in on both. To manage it as another Facebook user, add a Business Suite account (**Add account** → Business Suite), which has a login of its own.
- **Links** to business.facebook.com tapped in other apps open on Business Suite.

---

## Stack

- **Kotlin** on the Android SDK, plus only `androidx.webkit` (for Chrome's client hints) — no Compose, AppCompat or start-up initializers
- **minSdk 26** (Android 8.0), **targetSdk 37** (Android 17), edge-to-edge, predictive back
- Android Gradle Plugin 9.4 (built-in Kotlin), Gradle 9.8 wrapper, JDK 17+
- Tests: JUnit + Robolectric

---

## Project layout

Everything lives inside [app/](app/) — it is a single-module Gradle project. The repo root only holds repo-wide metadata.

```
SuperApp/                                  # repo root: metadata only
├─ README.md, LICENSE, CODE_OF_CONDUCT.md, .gitignore, .gitattributes
├─ .github/workflows/
│  ├─ build-and-release.yml                # builds the signed APK when a GitHub Release is published
│  └─ setup-keystore.yml                   # one-time: prints keystore for repo secret
└─ app/                                    # the Android project — run all Gradle commands here
   ├─ settings.gradle.kts, build.gradle.kts, gradle.properties, proguard-rules.pro
   ├─ gradlew, gradlew.bat, gradle/wrapper/
   └─ src/
      ├─ main/
      │  ├─ AndroidManifest.xml
      │  ├─ java/com/example/superapp/
      │  │  ├─ MainActivity.kt             # switches screens, lifecycle, back navigation, accounts
      │  │  ├─ data/Sites.kt               # the sites shown on the home grid (and which load as a desktop site)
      │  │  ├─ data/Accounts.kt            # each site's accounts: its first one + the ones added (kept across restarts)
      │  │  ├─ home/HomeScreen.kt          # a tile per account + "already loaded" dots + Add account
      │  │  ├─ browser/
      │  │  │  ├─ Tabs.kt                  # one persistent WebView per account (the speed-up) + its pop-ups
      │  │  │  ├─ Profiles.kt              # WebView profiles: each added account's own cookies and site data
      │  │  │  ├─ WebViews.kt              # WebView settings
      │  │  │  ├─ ChromeIdentity.kt        # look exactly like Chrome: user agent + client hints (phone, or Desktop site)
      │  │  │  ├─ BrowserScreen.kt         # toolbar (menu, account title, close, reload, share) + progress bar
      │  │  │  ├─ SiteDrawer.kt            # menu drawer: Home + every account + Add account, app version
      │  │  │  ├─ ShareLinks.kt            # cleans shared links: tracking parameters, click-tracking redirects
      │  │  │  ├─ WebShare.kt              # the sites' own Share buttons → Android's share sheet
      │  │  │  ├─ LongPress.kt             # long-press menu for links and images
      │  │  │  ├─ LiteMode.kt              # Lite mode: videos load and play only when tapped, save-data hint
      │  │  │  ├─ PageTweaks.kt            # per-site page fixes (hides Facebook's "Open app" banners)
      │  │  │  ├─ IncomingLinks.kt         # site links tapped in other apps (WhatsApp…) + Android 12+ link approval
      │  │  │  ├─ ExternalLinks.kt         # which links leave the app, and how
      │  │  │  ├─ FileChooser.kt           # <input type="file"> uploads (files, camera, camcorder)
      │  │  │  ├─ CaptureProvider.kt       # private file for camera captures (minimal FileProvider)
      │  │  │  ├─ Downloads.kt             # downloads via DownloadManager
      │  │  │  └─ FullscreenVideo.kt       # fullscreen <video>
      │  │  └─ ui/                         # compact home tiles, site colors, account badges and dialogs, Lite mode switch, system bars / insets
      │  └─ res/
      │     ├─ drawable/                   # vector icons: launcher layers, site glyphs, toolbar
      │     ├─ mipmap-anydpi/ic_launcher.xml  # adaptive launcher icon (+ themed monochrome layer)
      │     └─ layout/, values*/, xml/     # screens, colors, strings, themes, backup rules
      └─ test/java/com/example/superapp/   # JVM + Robolectric tests (mirrors the packages above)
```

---

## Run locally

Requires **JDK 17+** and the **Android SDK** (Android Studio installs both). Open the `app/` folder in Android Studio and press Run, or:

```powershell
cd app
.\gradlew installDebug          # build + install on a connected device/emulator
.\gradlew testDebugUnitTest     # unit + Robolectric tests
```

To add or change sites, edit [app/src/main/java/com/example/superapp/data/Sites.kt](app/src/main/java/com/example/superapp/data/Sites.kt):

```kotlin
Site(id = "youtube", name = "YouTube", url = "https://m.youtube.com/", colors = intArrayOf(0xFFFF0000.toInt()))
```

`icon` is optional — without one the tile shows the first letter of the name. Icons are vector drawables in `app/src/main/res/drawable/` (24×24 viewport, white). `linkHosts` (optional) lists the hosts whose links, tapped in other apps, open on that site; add the same hosts to the link intent filters in [AndroidManifest.xml](app/src/main/AndroidManifest.xml) (a test checks they match). A host named outright wins over another site's `*.` pattern. `desktop = true` loads the site as Chrome's **Desktop site** (for web apps that send phones to their app).

---

## Releasing an APK

APKs are built **only when a GitHub Release is published**. Pushes and merges to `main` never build or publish anything.

### Updates

The app never checks for updates itself. Release APKs are signed with a permanent key, and each release has a higher `versionCode`, so a user with SuperApp already installed just installs the newer APK and Android updates the app in place, keeping their logins.

That only holds while the key stays the same. It lives in the repository secret `DEBUG_KEYSTORE_BASE64` (alias `androiddebugkey`, password `android`), and a release build fails if the secret is missing or the APK ends up signed with any other key. **Never delete or replace that secret**: an APK signed with a different key can't update existing installs — people would have to uninstall first and lose their logins.

### One-time setup — generate a stable signing keystore

Only needed for a fresh fork; this repo already has its key.

1. Push this repo to GitHub.
2. Go to **Actions → "Setup signing keystore (run once)" → Run workflow**.
3. Open the finished run and find the **"Print setup instructions"** step. It prints a base64 block between `BEGIN` / `END` markers.
4. Go to **Settings → Secrets and variables → Actions → New repository secret**:
   - **Name:** `DEBUG_KEYSTORE_BASE64`
   - **Value:** the base64 block from step 3 (no surrounding whitespace)
5. Save, keep a private backup of the keystore, and delete the workflow run (its log contains the key).

The keystore is **never committed to the repo** — only in the secret.

### Publish a release

1. **Releases → Draft a new release**, create a tag with a semantic version such as `v1.2.3` (or `1.2.3`) on the commit you want to ship, and **Publish**.
2. [.github/workflows/build-and-release.yml](.github/workflows/build-and-release.yml) runs the tests and Android Lint, builds the minified release APK, signs it, and attaches it to that release as `SuperApp-v1.2.3.apk` (usually within a few minutes).

The tag version is stamped into the APK: `versionName` = `1.2.3`, `versionCode` = `10203` (major × 10000 + minor × 100 + patch), so every newer version installs as an update over older ones. If the tag isn't in that format, or minor/patch reach 100, the release build fails.

**Install it:** download the APK from the release, copy it to your phone and tap to install (allow "Install unknown apps" once). If SuperApp is already installed, this updates it in place and keeps your logins.

### Build locally

```powershell
cd app
.\gradlew assembleRelease
```

The APK lands at `app/build/outputs/apk/release/SuperApp-release.apk`. Without extra configuration it is signed with your local debug key. To sign with the stable keystore instead, set `SUPERAPP_KEYSTORE` to the keystore path (and, if they differ from the Android defaults, `SUPERAPP_KEYSTORE_PASSWORD`, `SUPERAPP_KEY_ALIAS`, `SUPERAPP_KEY_PASSWORD`). Pass `-PversionCode=<n> -PversionName=<x.y.z>` to set the version.

---

## Before you publish — checklist

- `applicationId` in [app/build.gradle.kts](app/build.gradle.kts) — **must be globally unique** for the Play Store (e.g. `com.<you>.superapp`). Changing it makes it a different app: existing installs won't upgrade in place.
- App name: `app_name` in [app/src/main/res/values/strings.xml](app/src/main/res/values/strings.xml).
- Launcher icon: vector layers `ic_launcher_background.xml` / `ic_launcher_foreground.xml` / `ic_launcher_monochrome.xml` in `app/src/main/res/drawable/`.

---

## Notes & limitations

- **Android only** (8.0+).
- **No permissions to grant.** SuperApp only declares internet access, which Android grants at install without asking. It never asks for the camera, microphone, location, contacts or storage, and sites' requests for them are always refused. Uploads go through the system file picker or camera app, so only what you pick is shared. Downloads land in Downloads (Android 10+) or in SuperApp's own folder (Android 8–9); either way the download notification opens them.
- **Logins.** Sites refuse or redirect logins when they spot an embedded WebView, so SuperApp identifies itself exactly like Chrome for Android on the same engine version: Chrome's User-Agent string *and* matching User-Agent Client Hints (`Sec-CH-UA*` headers, `navigator.userAgentData`), which WebView would otherwise fill with "Android WebView". Sign-in buttons that open a pop-up ("Continue with Google/Apple") get a real window over the site, linked back to it like in Chrome; back or the page itself closes it. Pop-ups the user didn't tap for are blocked.
- **Cookies live inside SuperApp** (sandboxed by the package id), separate from Chrome; each added account's in a profile of its own (see [Several accounts on a site](#several-accounts-on-a-site)). They are excluded from backups and device transfers.
- **Memory.** Opened accounts stay loaded for instant switching (paused while hidden, see [Battery](#battery)). The sites' first accounts share one page renderer (each added account has its own), so phones with less than 6 GB of RAM keep only the 2–3 most recently used ones loaded (opening another closes the least recently used one). If a renderer still crashes or is killed, the accounts it ran close and SuperApp returns to the grid. To close one yourself, tap **✕** (left of reload): it's unloaded and SuperApp returns to the grid; you stay logged in, and opening it again loads it fresh.
- **Uploads** use the system file picker, plus the camera/camcorder when a site accepts photos or videos.
- **Facebook's "Open app" nags** are hidden: its "Open app" buttons, and the bar pinned to the bottom of the screen when that button is all it holds (the comment box and dialogs stay). A small script ([PageTweaks.kt](app/src/main/java/com/example/superapp/browser/PageTweaks.kt)) is injected into facebook.com pages only (not Business Suite's), before Facebook's own scripts run. Similar fixes for other sites go in the same file.
- **Sharing** (top-right) sends just the current page's link (no title or text). Every link SuperApp shares or copies is cleaned of tracking in its query string, while parameters the page needs (post ids, `v=`, `t=`…) stay:
  - who referred you or where it was shared from: `ref`, `referrer`, `ref_src`, Instagram's `igsh`, X's `s`/`t`, YouTube's and Spotify's `si`, Facebook's `mibextid`/`wtsid`;
  - ad-click and analytics tags: `utm_*`, `fbclid`, `gclid`, `gad_*`, `msclkid`, Matomo's `mtm_*`/`pk_*`, HubSpot's, Mailchimp's, Marketo's and similar;
  - the sites' own trackers: Facebook's `__cft__`/`__tn__`, LinkedIn's `trk`/`rcm`, TikTok's and Reddit's share ids…;
  - click-tracking redirects (Facebook's and Messenger's `l.php?u=`, Instagram's, LinkedIn's, YouTube's, Google's `/url?q=`) are replaced by the link they lead to.
- **The sites' own Share buttons** ("Share via…", "More options") open Android's share sheet too. They use the Web Share API (`navigator.share`), which WebView lacks, so SuperApp provides it on Facebook (Business Suite included), Instagram, X and LinkedIn pages only, and only after a tap. Just the link goes out, cleaned as above — any title or text the page adds is left out. Nothing on the phone becomes visible to the page.
- **Long-press** a link to open it in your browser, copy it or share it (cleaned as above), or an image to save it to Downloads or copy its address. Pages that handle long presses themselves (e.g. reactions) keep doing so.
- **Links from other apps.** Facebook, Instagram, X / Twitter, LinkedIn and Business Suite links tapped in WhatsApp, Gmail, Messages… open in SuperApp, on that site (if it has several accounts, you pick which one). If it's already open, the link opens over it, so the page you were on stays as it was; back closes the link and returns to the app you tapped it in. Links to other sites still open in your browser.
  - **Android 12 and newer** only send these links to an app you approve. Once: open the menu → **Open links in SuperApp** (it shows Off / On) → **Add link** → tick every link → **Add**. On Android 11 and older, pick SuperApp (and **Always**) the first time you tap such a link.
  - If the official Facebook, Instagram, X or LinkedIn app is installed, it claims its links first and Android greys them out under **Add link**. In that app's App info → **Open by default**, choose **In your browser** (on older Android, turn off **Open supported links**) to free them for SuperApp.
  - Only plain `http`/`https` links on those sites' hosts are accepted, and they're reloaded over `https` from the checked host, so a crafted link can't slip another site into a site's tab.
- **Links to other apps** open those apps, only when you tap them, so pages can't bounce you out of SuperApp on their own: `intent:`, `mailto:`, `tel:`, store links…, and, like in Chrome, web links an installed app owns — WhatsApp (so a site's **Share to WhatsApp** opens WhatsApp), YouTube, Maps…. Links to Facebook (Business Suite included), Instagram, X / Twitter and LinkedIn, and links within the site you're on, always stay in SuperApp.

---

## License

MIT — do whatever you want.
