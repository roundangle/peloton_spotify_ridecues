# Peloton Bike tablet sideload: handoff

Goal: sideload a browser and Grupetto onto an **original Peloton Bike tablet** using adb from a Mac. We're now doing this **over Wi-Fi (wireless debugging)**, not USB.

## Ground rules (from the original request)

- Install Android platform-tools if missing.
- Start read-only: confirm the device with `adb devices`, then report the Android version and CPU architecture.
- Then recommend a compatible browser, and install it and Grupetto from their **official releases**.
- **Don't** root, unlock the bootloader, flash anything, or uninstall/disable Peloton packages.
- **Show each command that changes the tablet and wait for an explicit OK** before running it.

## Status as of 2026-12-15

Nothing has been changed on the tablet beyond turning on USB debugging and Wireless debugging. **Pairing has not succeeded yet**, so the tablet doesn't trust any Mac.

### Session 1: Mac Studio, USB (blocked)
- platform-tools installed via `brew install --cask android-platform-tools` (adb 1.0.41 / 37.0.3).
- The tablet never showed up on USB at all (not in `adb devices`, `system_profiler SPUSBHostDataType` or `ioreg`). It was connected through a chain of hubs. This was a cable/hub problem, and the USB route has been dropped.

### Session 2: laptop, Wi-Fi (blocked by a macOS permission, now understood)
- platform-tools installed on the laptop too.
- **The tablet has Developer options → Wireless debugging**, which means it runs **Android 11 or later**. Confirm this with getprop once connected.
- The laptop found the tablet's pairing service over mDNS. The tablet's IP was **192.168.4.102**. The eero router assigns IPs, so this could change.
- Every `adb pair` failed with `error: protocol fault (couldn't read status message)`, even with fresh codes and the right port.
- **Root cause: macOS Local Network privacy, not the router or the tablet.** `ping` to *every* device on the local network failed with `sendto: No route to host`, but the router (192.168.4.1) was reachable. Claude Code's shell ran inside VS Code, and VS Code had no Local Network permission. mDNS discovery still worked because `mDNSResponder` is a system service.
- Ruled out on the eero: the tablet and laptop are on the same main network (not guest), on the same mesh unit, the IP matches, and the tablet is online and not paused or blocked. A second "Android" device on the eero is a **Skylight** frame, not the tablet. eero's "Private devices behave a little differently" note only refers to the Mac's private Wi-Fi address, which doesn't matter here.

## Next steps on the Mac Studio

1. **Give Local Network permission** to whichever app runs Claude Code and adb (VS Code, Terminal, iTerm, …): **System Settings → Privacy & Security → Local Network**, turn it on, then **quit and reopen that app**.
2. Put the Mac Studio on the **same main network as the tablet** (not the guest network). Either Wi-Fi or Ethernet to the eero works.
3. Confirm that the Mac can reach the network before pairing. Both of these should succeed:
   ```sh
   which adb || brew install --cask android-platform-tools
   ping -c 2 192.168.4.1                       # router
   ping -c 2 <tablet IP>                       # "No route to host" here = permission still missing
   ```
   (Some devices ignore ping. The real test is `nc -vz -G 3 <tablet IP> <pairing port>`, which should succeed.)
4. On the tablet: **Developer options → Wireless debugging** (turn it back on if needed; it may switch off after a reboot or Wi-Fi change) → **Pair device with pairing code**. Keep the dialog open. The user sends the 6-digit code. Codes expire quickly.
5. Find the pairing and connect ports automatically instead of waiting for the user to type them:
   ```sh
   adb mdns services
   # if that lists nothing, use macOS's own browser:
   dns-sd -B _adb-tls-pairing._tcp local.     # Ctrl-C after a second; note the instance name
   dns-sd -L <instance> _adb-tls-pairing._tcp local.   # shows host:port
   dns-sd -B _adb-tls-connect._tcp local.     # connect service (port differs from pairing)
   ```
6. Pair, then connect. The user sending the code counts as the OK to pair; pairing only adds the Mac as a trusted host.
   ```sh
   adb pair <IP>:<pairing-port> <code>
   adb connect <IP>:<connect-port>    # port shown on the main Wireless debugging screen
   adb devices -l
   ```
7. Read-only checks:
   ```sh
   adb shell getprop ro.build.version.release   # Android version
   adb shell getprop ro.build.version.sdk       # API level
   adb shell getprop ro.product.cpu.abi         # e.g. armeabi-v7a vs arm64-v8a
   adb shell getprop ro.product.cpu.abilist
   adb shell getprop ro.product.model
   ```
8. Choose the browser **after** reading the API level and ABI. Check each candidate APK's `minSdkVersion` and native ABI against the tablet before proposing it (for example with `aapt2 dump badging`, or the vendor's stated requirements).
9. Download APKs only from official release pages into a fresh, empty directory, and record their SHA-256 (`shasum -a 256`).
   - Grupetto: the project's official GitHub Releases page (believed to be `github.com/selalipop/grupetto`; confirm before downloading).
   - Browser: the vendor's own download or release page, not an APK mirror site.
10. For each install, show the exact command and wait for an OK:
    ```sh
    adb install /path/to/app.apk
    ```
    Don't use `-r`/`-d` downgrade flags or `pm uninstall`/`pm disable` on any Peloton package.

## After the installs (optional)

- The user generally wants devices on the network isolated from each other. On eero, isolation means the **guest network**; there's no isolation switch for the main network. The Peloton could move to the guest network once installs are done. Wireless debugging won't work from the main network after that.
- Turn Wireless debugging off when finished.

## Picking this up with Claude Code

Open this repo on the Mac Studio and say: "Read HANDOFF.md and continue from Next steps on the Mac Studio."
