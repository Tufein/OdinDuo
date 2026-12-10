# How OdinDuo works

This page keeps the technical detail out of the [README](../README.md). It describes the tested Odin 3 workaround, not a guarantee for other firmware or devices.

## The problem

During investigation, Android restored the display and input mapping after wake, while the Retroid USB device and host remained runtime-suspended and stopped delivering raw touch events. Preventing runtime autosuspend on the Retroid USB chain kept touch working in the successful physical test.

OdinDuo uses the existing privileged **AYN `PServerBinder` service** to run its bundled shell guard as UID 0. Installing Magisk, unlocking the bootloader or flashing firmware is not needed on the tested stock Odin. This is privileged execution through a vendor service; firmware changes can affect availability.

## The guard

- Matches only USB vendor/product `222a:0001` and the actual ancestor chain under `/sys/devices/platform/soc/a600000.ssusb`.
- Saves original `power/control` values and device identities before setting them to `on`; verifies writes and reapplies them if firmware overwrites them.
- Restores saved settings in reverse order on Stop or detach. Closing the UI does not end the session. It skips removed or replaced USB devices and values changed independently.
- Ties the session to the foreground service's PID, process start time, UID, package name and a unique marker. The service runs in its own `:guard` process and uses Android's `START_STICKY` restart policy. Atomic status snapshots let the reopened UI display the existing session without starting a duplicate guard.
- Allows up to 60 seconds for Android to restart an unexpectedly killed service process; the restarted service adopts the existing guard and keeps the saved USB settings. If no valid owner returns, the guard restores settings and exits. Explicit Stop bypasses this grace period. A separate watchdog handles unexpected worker termination.
- Retains restoration snapshots if a write fails rather than silently discarding them.

## Health and recovery

OdinDuo checks the helper's session heartbeat before reporting protection. If it disappears, the UI shows **Recovering** rather than a historical **Protected** sample. After a grace period, Auto protect confirms USB restoration before relaunching; manual sessions end with an error. Unexpected helper exits are limited to two recovery attempts per 60 seconds of awake uptime. Normal display detach/reconnect is not counted as a failure. The grace period uses Android uptime, excluding deep sleep, so a stale heartbeat immediately after waking does not trigger a restart. Persistent failure or unconfirmed restoration stops the session and leaves diagnostics available. With notifications allowed, a failure notification offers **Retry protection**; the dashboard offers the same action. Retrying must first confirm restoration of any previous session, even if its marker is already missing.

In beta.2, the helper atomically publishes its current WAITING, STARTING or ACTIVE observation alongside its session heartbeat. A busy diagnostic log cannot push the last good power sample outside the read window and cause a healthy helper to stop. Fatal log errors and confirmed shutdown still take precedence.

## Confirmed restoration

Restoration verifies that each written value can be read back unchanged. Read failures, invalid snapshots and mismatched readback retain the snapshots and prevent a successful Stop acknowledgement or new session.

Stock PServer accepted the original 365-character compound Stop request without executing its restoration acknowledgement. This stopped automatic connection handling after detach on the physical Odin. A separate bundled stop helper now performs restoration and writes the unique acknowledgement; the Binder request only launches that helper. It also works with a guard left by an earlier APK. Protection rearms only after successful confirmation, and pending restoration snapshots still block a new session.

The stock-service lookup has a `PrivateApi` lint exception scoped to `VendorBridge.service()`: PServer has no public SDK lookup. The exception is documented rather than removing the vendor dependency; unsupported firmware and Android profiles still fail the availability check.

## What OdinDuo does not change

The global `usbcore.autosuspend` setting is untouched. Runtime USB suspension and system sleep are different mechanisms. The app does not request an Android CPU wake lock, inject touches, alter launcher configuration, or request internet access.

## Automatic connection handling

The running guard detects the Retroid device directly in the USB topology, restores each finished connection before preparing the next, and keeps its foreground notification visible. It does not rely on a cold USB attach broadcast: Android can filter this accessory's boot-HID interface. Open the app and enable Auto protect once; Android force-stop and firmware background restrictions can require reopening it.

Normal Android USB permission is insufficient for this accessory: its boot-HID interface is filtered from the host API on the tested device. This is why OdinDuo uses the vendor service instead of a USB permission dialog.

## Brightness

Automatic brightness synchronisation is **not available on the tested Odin 3 + Retroid Dual Screen setup**. Android reports no SurfaceControl brightness support or backlight for the external display. Three DDC/CI brightness queries over its identified DisplayPort AUX bus returned all-zero responses rather than a valid brightness value. No brightness-setting packets were sent. Retroid [documents dedicated brightness buttons](https://www.goretroid.com/products/retroid-dual-screen-add-on); no usable software brightness controller was established in this investigation.

Use **Screen brightness → Match your screens** for a manual matching guide: show the same image on both screens, adjust the Odin brightness, then use the Retroid display's hardware buttons. Disable adaptive brightness on the Odin for a consistent match.

## Validation limits

Emulator and host tests use a test-only PServer stand-in and temporary USB files. They cannot establish physical Retroid touch delivery, sleep/wake reliability or stock-firmware startup behaviour. Physical checks for each release, and what they do and do not prove, are in [the release notes](releases/).
