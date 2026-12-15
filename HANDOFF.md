# Peloton Bike tablet sideload: handoff

Goal: sideload a browser and Grupetto onto an **original Peloton Bike tablet** over USB, using adb from a Mac.

## Ground rules (from the original request)

- Install Android platform-tools if missing.
- Start read-only: confirm the device with `adb devices`, then report the Android version and CPU architecture.
- Then recommend a compatible browser, and install it and Grupetto from their **official releases**.
- **Don't** root, unlock the bootloader, flash anything, or uninstall/disable Peloton packages.
- **Show each command that changes the tablet and wait for an explicit OK** before running it.

## Status as of 2026-12-15 (first Mac)

- [x] platform-tools installed on the first Mac via `brew install --cask android-platform-tools` (adb 1.0.41 / 37.0.3).
- [x] USB debugging turned on on the tablet (Developer options).
- [ ] **Blocked:** the Mac never detected the tablet over USB. `adb devices -l` was empty, and the tablet didn't appear in `system_profiler SPUSBHostDataType` or `ioreg -p IOUSB`. So this is a physical/cable problem, not an adb problem.
  - The "Allow USB debugging?" prompt tapped so far was most likely the warning shown when the setting is turned on. The real host-authorization prompt shows an **RSA key fingerprint** and only appears once a computer connects over a data link.
  - On the first Mac, the tablet was plugged in through a chain of USB hubs.
- Nothing has been changed on the tablet beyond turning on USB debugging.

## Next steps on the laptop

1. Install platform-tools if needed:
   ```sh
   which adb || brew install --cask android-platform-tools
   ```
2. Connect the tablet with a cable **known to carry data** (not charge-only), plugged **directly** into the laptop, with no hub.
3. On the tablet: if a USB notification says "USB for charging", switch it to **File transfer (MTP)**. If nothing happens, toggle USB debugging off and on.
4. Accept the "Allow USB debugging?" prompt that shows the **RSA fingerprint**, and tick "Always allow from this computer".
5. Read-only checks:
   ```sh
   adb devices -l
   system_profiler SPUSBHostDataType   # if adb sees nothing: is the tablet on USB at all?
   adb shell getprop ro.build.version.release   # Android version
   adb shell getprop ro.build.version.sdk       # API level
   adb shell getprop ro.product.cpu.abi         # e.g. armeabi-v7a vs arm64-v8a
   adb shell getprop ro.product.cpu.abilist
   adb shell getprop ro.product.model
   ```
6. Choose the browser **after** reading the API level and ABI. Older Android versions and 32-bit-only ARM devices rule out many current browser builds. Check each candidate APK's `minSdkVersion` and native ABI against the tablet before proposing it (for example with `aapt2 dump badging` from the Android build-tools, or by reading the vendor's stated requirements).
7. Download APKs only from official release pages into a fresh, empty directory, and record their SHA-256 (`shasum -a 256`).
   - Grupetto: the project's official GitHub Releases page (believed to be `github.com/selalipop/grupetto`; confirm before downloading).
   - Browser: the vendor's own download or release page, not an APK mirror site.
8. For each install, show the exact command and wait for an OK. For example:
   ```sh
   adb install /path/to/app.apk
   ```
   Don't use `-r`/`-d` downgrade flags or `pm uninstall`/`pm disable` on any Peloton package.

## Picking this up with Claude Code

Open this repo on the laptop and say: "Read HANDOFF.md and continue from Next steps."
