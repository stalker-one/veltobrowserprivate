# Velto-Browser

**Velto-Browser** is an adaptive, privacy-first Android & Desktop-mode web browser built in Kotlin and Jetpack Compose (Material Design 3), powered by a live Chromium `WebView` engine, **Velto Shield**, **Firebase Cloud Sync**, and **Gemini AI** via Firebase AI Logic.

---

## Core Features

### 1. Adaptive Dual-Mode Interface
- **Android Fullscreen Mode:** Edge-to-edge mobile layout with top or one-handed bottom address bar, Material 3 bottom navigation bar, slide-out navigation drawer, voice search overlay, and quick actions sheet.
- **Desktop Browser UI:** Multi-tab strip with smooth auto-scroll (`LazyRow`), window controls, omnibox with inline Velto Shield counter, bookmarks bar, page zoom controls (`75%–150%`), and 3-dot desktop menu—automatically enabled on tablets/foldables (`>= 760.dp`) or switchable anytime from the sidebar.

### 2. Fast Tab & Navigation Engine
- **`BrowserEngineState` (`rememberSaveable` + `derivedStateOf`):** Preserves open tabs, active tab selection, back/forward history stacks, and live `WebView` state bundles (`Bundle`) across configuration changes and process recreation while minimizing recompositions during high-frequency tab switching and page loads.
- **`WebViewPool`:** Reuses live `WebView` instances per tab ID for instant tab switching without reloading pages.
- **Visual Tab Switcher:** Grid switcher with `Standard`, `Incognito`, and `All` filter chips, live blocked-tracker counts, and quick Stealth Incognito creation.

### 3. Speed Dial & Brand Recognition
- **Custom Vector Logos & Favicons:** Built-in Canvas vector brand icons for Google, YouTube, GitHub, Wikipedia, Reddit, Stack Overflow, X, and Instagram, plus automatic favicon fetching via Coil for user-added Speed Dial shortcuts.
- **Voice Search & QR Scanner:** One-tap microphone trigger using Android `SpeechRecognizer` (`RECORD_AUDIO`) alongside built-in QR URL entry.

### 4. Velto Shield & Online Extensions Store
- **Active Network Request Blocker:** Intercepts ad networks, analytics endpoints, and YouTube ad/tracking requests inside `WebViewClient.shouldInterceptRequest`.
- **Searchable Online Extensions & AI Discovery:** Install, toggle, or search online extensions—with Gemini AI extension suggestions—including:
  - **YouTube Ad & SponsorBlock Total:** Blocks YouTube ad requests, hides ad banners/overlays, fast-skips & mutes video ads, and auto-skips sponsored segments.
  - **SponsorBlock Auto-Skip, Cookie Hider, AMOLED Web Theme, Reading Font & Focus, Video Speed Boost, UTM & Tracker Stripper, and Dark Reader.**

### 5. Personalization: Themes, Fonts & Design Styles
- **5 Curated Color Themes:** *Velto Ocean*, *Emerald Shield*, *Amethyst Dusk*, *Crimson Sunset*, and *Nordic Slate* (all with Light & Dark modes + Stealth Incognito purple palette).
- **6 Bundled Local Google Fonts:** *Inter Modern*, *Plus Jakarta Sans*, *Space Grotesk*, *Outfit*, *Playfair Display*, and *JetBrains Mono* (stored in `app/src/main/res/font/`).
- **3 Shape Systems:** *Modern Rounded*, *Soft Pill*, and *Crisp Sharp*.

### 6. Firebase Cloud Sync & Gemini AI
- **Google Sign-In + Cloud Firestore:** Authenticates users via Jetpack `CredentialManager` (`GetSignInWithGoogleOption`) and syncs user settings, Speed Dial shortcuts, bookmarks, history, blocked tracker stats, and installed extensions in real time under zero-trust owner-only Firestore rules (`firestore.rules`).
- **Velto AI Assistant & Page Summarizer:** Streams answers and webpage summaries via **Firebase AI Logic** (`Firebase.ai` with App Check, no hardcoded API keys).

### 7. Downloads & In-App Updates
- **Turbo Downloads:** Uses Android's native `DownloadManager` with real-time progress polling in `DownloadsScreen`.
- **In-App GitHub Release Update Checker & Local APK Verifier:** Checks the latest GitHub Release (`Settings → App Updates & GitHub Releases`), downloads compatible APK updates through `DownloadManager`, or inspects local `.apk` files via Android's Storage Access Framework (`OpenDocument`) for package ID (`com.aistudio.veltobrowser.k7m2px`) and version compatibility before opening system Downloads.

---

## Architecture & Project Structure

```text
app/src/main/java/com/example/
├── MainActivity.kt                  # Edge-to-edge entry point & App Check initialization
├── browser/
│   ├── BrowserEngineState.kt        # Saveable tab, history stack & derivedStateOf nav state
│   ├── WebViewPool.kt               # Pooled WebView instances, ad-blocking & JS extensions
│   ├── VoiceSearchHelper.kt         # Android SpeechRecognizer voice-to-text controller
│   └── LocalApkUpdater.kt           # GitHub Releases update checker & local APK verifier
├── data/
│   ├── BrowserRepository.kt         # Firestore real-time sync & Firebase AI Logic client
│   ├── FirestoreModels.kt           # @Keep Firestore DTOs with @DocumentId/@ServerTimestamp
│   └── OnlineExtensionCatalog.kt    # Built-in online extensions catalog
├── firebase/
│   ├── AppCheckHelper.kt            # Play/reCAPTCHA & debug App Check provider setup
│   ├── GoogleAuthHelper.kt          # Credential Manager Google Sign-In & sign-out
│   └── FirestoreErrorHandler.kt     # Structured Firestore diagnostic logging
├── model/
│   └── BrowserModels.kt             # Immutable domain & UI state models
├── ui/
│   ├── VeltoBrowserApp.kt           # Auth gate & dual-shell adaptive browser container
│   ├── components/                  # AndroidChrome, DesktopChrome, Drawer, BrandWidgets, Dialogs
│   ├── screens/                     # StartPage, TabSwitcher, WebPage, Extensions, Settings, etc.
│   └── theme/                       # Material 3 dynamic palettes, typography & shape styles
└── viewmodel/
    └── BrowserViewModel.kt          # MVVM StateFlow orchestration
```

---

## Build, Firebase & CI/CD Setup

### Local Build
- **Application ID:** `com.aistudio.veltobrowser.k7m2px`
- **Minimum SDK:** Android 7.0 (`minSdk = 24`)
- **Target / Compile SDK:** Android 16 (`compileSdk = 36`, `targetSdk = 36`)

```bash
gradle :app:assembleDebug
gradle :app:compileDebugUnitTestKotlin
```

### Firebase Configuration
- `app/google-services.json` and `app/src/main/res/values/firebase_applet_config.xml` configure Firebase Auth, App Check, Firebase AI Logic, and the named Cloud Firestore database.
- `firestore.rules` enforces strict owner-only read/write access under `/users/{userId}/...` with field allowlists, type validation, and immutable timestamps.

### Automated GitHub Release APK Workflow
Pushing to `main` or `master` (or running `workflow_dispatch`) triggers `.github/workflows/release-apk.yml`, which:
1. Prepares a consistent signing keystore (`ANDROID_KEYSTORE_BASE64` secret or cached fallback) so APK updates never hit package signature conflicts.
2. Restores `GOOGLE_SERVICES_JSON` from repository secrets if not committed.
3. Builds `:app:assembleDebug` with `-PversionCode=${{ github.run_number }}` and `-PversionName=1.1.${{ github.run_number }}`.
4. Publishes `Velto-Browser.apk` directly to GitHub Releases for in-app update checking and download.
