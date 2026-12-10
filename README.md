# OdinDuo

Keep your **Retroid Dual Screen touchscreen working through sleep and wake on the AYN Odin 3**.

OdinDuo applies a temporary USB power-management workaround through the stock AYN service. Its English Material 3 dashboard follows your wallpaper colours and offers system, light and dark themes. Enable **Auto protect** once to keep it ready for every display connection.

![OdinDuo 1.0 dashboard in dark mode, shown in an Android 15 emulator](docs/screenshots/landscape-dark.png)

## Download

- **Stable:** [OdinDuo 2.0.1](https://github.com/Tufein/OdinDuo/releases/tag/v2.0.1). The signed, non-debuggable APK keeps the same package and signing certificate for an in-place update from 2.0.0 or 1.1.0. A SHA-256 checksum accompanies the download.
- **Beta:** [OdinDuo 2.0.2-beta.4](docs/releases/2.0.2-beta.4.md) is a **source pre-release**. It has a calmer dashboard and a readable support summary, but **no APK is attached** and it has not been checked on physical hardware. Build it from source if you want to try it.

Private signing keys are never published. The stable 2.0.1 release remains the recommended download.

## Quick start

1. Open **OdinDuo** and turn on **Auto protect**, or tap **Start protection** for a single session.
2. Connect the Retroid Dual Screen and wait for **Protected**.
3. Return to your launcher. Protection continues when you swipe OdinDuo out of recent apps and during sleep.
4. Unplug the display: its original USB power settings return. With Auto protect on, OdinDuo stays ready for the next connection.

Want a shortcut? Open **Check setup** and add the OdinDuo tile to Android Quick Settings. Tapping it enables Auto protect or stops protection; long-press opens the app.

## Updating

Install the new APK over the existing app. If a helper from an earlier version is still running, the dashboard shows **Update needed**. Tap **Update protection** once: OdinDuo restores the saved USB settings, starts the new helper and keeps your Auto protect choice. Nothing is replaced silently.

- Updating from 2.0.0 or 1.1.0 to stable 2.0.1 keeps the existing signing certificate.
- The 2.0.2 betas use a new signing certificate. Read [the beta notes](docs/releases/2.0.2-beta.4.md) before installing one over stable; a clean reinstall may be required after a successful Stop.
- Stop protection before uninstalling. Android's **Force stop** or **Active apps → Stop** can still end the app; reopen OdinDuo to resume.

## If something looks wrong

- **The Odin screen stays black while the Retroid shows Android.** Unplug the Retroid to recover the main screen, then open **Screen connection help**. Disable the Odin setting that turns off the built-in screen when an external display connects (wording such as “turn off screen”). See [the troubleshooting evidence](docs/troubleshooting/main-display-blackout.md).
- **Touch stops after sleep or a reconnect.** Check that the dashboard says **Protected**. If it does not, tap **Retry protection** or start a new session. For the reconnect check, Auto protect must be on or you must start a new manual session.
- **Protection stops when you close the app.** Open **Check setup** and review notifications, background restrictions and battery optimisation. Firmware can apply additional background limits.
- **The dashboard says “Update needed”.** Tap **Update protection** once. Your Auto protect setting is kept.
- **The AYN service is unavailable.** OdinDuo needs the stock AYN service on an Odin 3; it cannot protect other devices or profiles.

**Share diagnostics** from **Help & diagnostics** when you report a problem. The export now starts with a short support summary and suggested next step, followed by bounded logs. Nothing is sent automatically.

## What it does

- **Auto protect** is off by default. Enabling it starts a visible foreground service that waits for the display, including while the app is closed. It requests restoration of this opted-in mode after reboot and app updates. No USB power settings change while it is waiting.
- **Start protection** runs one session. **Stop protection** ends the session and switches Auto protect off too, then restores the saved USB power settings.
- **Session history** keeps a bounded local timeline that you can clear. **Connection & wake test** records which manual checks passed without saving touch coordinates.
- **Details** on the dashboard shows the background helper, session time, display, battery, last update and app version when you need them. The main card stays focused on the current state and next action.
- **Appearance** offers system, light and dark mode. **Screen brightness → Match your screens** explains manual matching; automatic brightness sync is unavailable on the tested setup.
- The app has **no internet permission** and sends nothing on its own.

## Compatibility

Tested on an AYN Odin 3 running Android 15, firmware `Odin3_V1.0.0.187_20260616_193307_user`, with the Retroid touchscreen `222a:0001`. Other devices, firmware versions and USB topologies are unverified. Android 13 or newer is required, but the stock AYN service and the expected Odin 3 USB topology must also be present.

**Battery:** keeping USB awake may use extra battery, including during sleep. Battery impact has not been measured. This prevents the observed failure during an active session; it is not a guaranteed recovery method for a touchscreen that has already stopped responding.

## How it works

The short version: Android lets the Retroid USB link runtime-suspend, and touch stops arriving after wake. OdinDuo's bundled shell guard keeps the Retroid USB chain awake while protection is running, records the original power settings, and restores them on Stop or unplug. It runs through the stock AYN `PServerBinder` service, so no Magisk, bootloader unlock or firmware flash is needed on the tested Odin.

Read the full explanation — guard matching, session ownership, restoration checks, recovery behaviour, USB filtering and brightness findings — in [docs/how-it-works.md](docs/how-it-works.md).

## Build and test

Requirements: **JDK 17 or newer**, Android SDK **platform 36**, build-tools **36.0.0**, and platform-tools for ADB installation. The Gradle wrapper downloads the build tool automatically.

```sh
./app/build.sh                  # debug APK
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
./tools/check.sh
```

`./app/build.sh release` needs a private signing key; do not commit or publish it. See [CONTRIBUTING.md](CONTRIBUTING.md) for the policy checks, emulator suite and physical-device expectations. GitHub Actions runs the debug build, instrumentation build, unit tests, lint and shell checks on every pull request.

## Diagnostics and removal

Use **Help & diagnostics → Share diagnostics** for a bounded report with device, firmware, setup checks, display state and session history. The report omits serial numbers, account information and installed-app lists; session tokens are redacted.

For developer builds, collect device logs with the Odin's explicit ADB serial:

```sh
adb -s YOUR_ODIN_SERIAL shell run-as nl.retroid.touchguard cat files/power-guard.txt
adb -s YOUR_ODIN_SERIAL shell run-as nl.retroid.touchguard cat files/guard-events.txt
```

`run-as` is intentionally unavailable in the non-debuggable release. `./capture.sh YOUR_ODIN_SERIAL before-sleep` and `tools/collect-usb-open-test.py` save bounded output in the ignored `capture/` directory; review captures before sharing.

If restoration reports a failure, export diagnostics. **Retry protection** first retries the old restoration and starts a new session only after confirmation. Do not delete `/data/local/tmp/retroid-power-guard-state` to bypass an unresolved restoration.

To remove OdinDuo, tap **Stop protection**, wait for confirmed restoration, then uninstall `nl.retroid.touchguard`.

## Validation

Stable 2.0.1 was checked on stock Odin 3 hardware: in-place update, service restart, recents dismissal, notification Retry and unattended Auto protect startup after reboot/unlock passed. The tester confirmed touch through three sleep/wake cycles and two reconnects; the bounded recording does not independently verify every wake. See [the 2.0.1 release notes](docs/releases/2.0.1.md) for the full evidence and limits.

The 2.0.2 beta builds add resumable onboarding, screen-connection help, display diagnostics and the ask-first helper update. They have **not** been validated on physical hardware, no signed APK has been published, and VirusTotal scanning is pending. See the [beta.4 notes](docs/releases/2.0.2-beta.4.md).

## Credits and references

- [Crypt0Shmipt0's Odin 3 RDS USB-pinning approach](https://github.com/Crypt0Shmipt0/odin3-rds-touch-fix/blob/48a49f5ca4417682b0a931157947e63579e61a40/scripts/rds_usbpin.sh) informed the power-management workaround. OdinDuo adds chain scoping, original-state restoration and session ownership.
- [AurelioB's ClusterTune PServer implementation](https://github.com/AurelioB/ClusterTune/blob/4920c5a82925772f5765dbee1f4679242a72cada/app/src/main/java/com/aure/clustertune/root/RootExec.kt), which credits **FeralAI's O2P Tweaks**, documents the stock Binder wire format used by OdinDuo's independent adapter.
- [Linux 6.6 USB power management](https://docs.kernel.org/6.6/driver-api/usb/power-management.html) explains runtime autosuspend and `power/control`.
- [AOSP UsbHostManager](https://android.googlesource.com/platform/frameworks/base/+/master/services/usb/java/com/android/server/usb/UsbHostManager.java) documents boot-HID filtering.
- [Android service restart and task-removal behaviour](https://developer.android.com/reference/android/app/Service#START_STICKY) and [Android user-initiated stopping](https://developer.android.com/develop/background-work/services/fgs/handle-user-stopping) explain the lifecycle used in 0.5.0.
- [Android special-use foreground services](https://developer.android.com/develop/background-work/services/fgs/service-types#special-use) and [dynamic colours](https://developer.android.com/develop/ui/views/theming/dynamic-colors) describe the Android APIs used by the app.
- [Android Quick Settings tiles](https://developer.android.com/develop/ui/views/quicksettings-tiles) describes the protected system tile and user-controlled add flow used in 1.1 beta.
- [Material Components for Android](https://github.com/material-components/material-components-android/releases/tag/1.14.0) supplies the Material 3 interface.
- [AOSP LocalDisplayAdapter](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/services/core/java/com/android/server/display/LocalDisplayAdapter.java) implements the external display backlight adapter inspected during the brightness investigation.

Independent community project; not affiliated with AYN or Retroid. Original OdinDuo source is available under the [MIT licence](LICENSE). External projects and bundled dependencies retain their respective licences; see [NOTICE.md](NOTICE.md).

## Security

See [SECURITY.md](SECURITY.md) for how to report a vulnerability and which secrets this project stores.

## Documentation

[Contributing](CONTRIBUTING.md) · [How it works](docs/how-it-works.md) · [Security](SECURITY.md) · [Changelog](CHANGELOG.md) · [Roadmap](ROADMAP.md) · [Release notes](docs/releases)
