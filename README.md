# Wi-Fi Analyzer (Android)

A modern **Material 3 / Jetpack Compose** Wi-Fi analyzer for Android 10+. One-tap
scanning, detailed network cards, live signal indicators, light/dark themes, and a
legitimate **connect-to-your-own-network** flow built on Android's official APIs.

Everything shown comes straight from the Android Wi-Fi framework. Nothing is
simulated, fabricated, or faked.

---

## Features

- **Dashboard** — nearby networks sorted by signal, with a summary header showing
  the current connection (SSID, RSSI, link speed).
- **Per-network cards** (tap to expand):
  - SSID, BSSID
  - Signal strength (dBm + 4-bar indicator + colour coding)
  - Security type (Open, WEP, WPA, WPA2, WPA3, WPA2/WPA3, Enterprise, OWE)
  - Frequency band (2.4 / 5 / 6 GHz) and channel
  - Connection status
- **Channel graph** — a "Channels" tab draws signal-strength (dBm) vs. channel curves
  for every network, with a 2.4 / 5 GHz band toggle, so you can spot congestion and
  pick a clear channel. Classic Wi-Fi analyzer view, drawn on a Compose `Canvas` from
  live scan data.
- **One-tap scan** with a prominent FAB, live progress bar, and auto-refresh via the
  system `SCAN_RESULTS_AVAILABLE` broadcast.
- **Connect** — enter the password for a network **you own or are authorized to use**;
  the app joins it with `WifiNetworkSpecifier` + `ConnectivityManager.requestNetwork`.
  Android shows its own confirmation dialog, and the app reports the **real**
  success/failure result.
- **Material You** dynamic colour on Android 12+, with a hand-tuned fallback palette.
- Runtime-permission handling for `NEARBY_WIFI_DEVICES` (Android 13+) and location.

---

## What this app deliberately does NOT do

The original brief asked for "testing a list of password combinations" against Wi-Fi
networks. That feature is **intentionally omitted**, for two reasons:

1. **It's a credential-cracking tool.** Iterating password lists against an access
   point is brute-forcing, regardless of framing — so it's out of scope.
2. **It's not possible via official Android APIs anyway.** Android 10+ provides no API
   to rapidly test candidate passphrases against an AP and read pass/fail. The only
   sanctioned path is a full, user-confirmed `WifiNetworkSpecifier` connection
   (seconds each, rate-limited, no raw auth result exposed). "Test a password list" and
   "use official APIs / don't bypass encryption" are mutually exclusive on Android.

Instead, the **Connect** feature covers the legitimate need: joining a network you
control using a password you supply, with honest success/failure reporting.

---

## Build & run

Requires **Android Studio** (Koala / Ladybug or newer) and JDK 17.

1. Open this folder in Android Studio — it will generate the Gradle wrapper JAR and
   `local.properties` (your SDK path) automatically, then sync.
2. Plug in a **physical device** running Android 10+ (Wi-Fi scanning does not work on
   most emulators — they have no real Wi-Fi radio).
3. Run the `app` configuration.

### Command line

If you already have a Gradle 8.9+ install (or generate the wrapper with
`gradle wrapper`):

```powershell
./gradlew assembleDebug
./gradlew installDebug
```

The APK lands in `app/build/outputs/apk/debug/`.

---

## Permissions

| Permission | Why |
| --- | --- |
| `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` | Android ties Wi-Fi scan results to location on API 29–32. |
| `NEARBY_WIFI_DEVICES` (API 33+) | Read scan results without location; flagged `neverForLocation`. |
| `ACCESS_WIFI_STATE` / `CHANGE_WIFI_STATE` | Read Wi-Fi state and issue scan/connect requests. |

No data leaves the device. No analytics, no network calls of our own.

---

## Project layout

```
app/src/main/java/com/wifianalyzer/app/
├─ MainActivity.kt            # Compose host + permission launcher
├─ data/
│  ├─ WifiModels.kt           # WifiNetwork, SecurityType, Band, CurrentConnection
│  ├─ WifiScanner.kt          # scan-result flow, security/band parsing, current link
│  ├─ WifiConnector.kt        # official WifiNetworkSpecifier connect flow
│  └─ WifiPermissions.kt      # version-aware permission set
└─ ui/
   ├─ WifiViewModel.kt        # UI state, scan + connect orchestration
   ├─ DashboardScreen.kt      # scaffold, Networks/Channels tabs, prompts, dialogs
   ├─ components/             # NetworkCard, ConnectDialog, SignalBars, ChannelGraph
   └─ theme/                  # Material 3 colour / type / theme
```

---

## Troubleshooting: "Scanning" but no networks

On **Android 12 and below**, the system hides Wi-Fi scan results whenever the
device's **Location** toggle is off — even with the location permission granted.
The app now detects this and shows a banner with a button to open Location settings.
Turn Location on and the list populates within a few seconds (the app re-reads
results every ~6 s, so you don't need to re-tap Scan). On Android 13+ this isn't
required because the app uses `NEARBY_WIFI_DEVICES`.

## Notes & limitations

- `WifiManager.startScan()` is throttled by Android (≈4 calls / 2 min foreground). When
  rate-limited, the app shows the most recent cached results and tells you so.
- Hidden networks appear as "(hidden network)".
- Android 10+ apps can't toggle Wi-Fi on/off; if Wi-Fi is disabled the app asks you to
  enable it in system settings.
