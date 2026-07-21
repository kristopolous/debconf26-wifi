# DebConf26 Hotel WiFi
This is two things: 

 * An Android app that auto-authenticates to the Hotel UNL ATE captive portal at DebConf 2026. The portal uses a dynamic per-session salt in a JavaScript MD5 hash.
 * A shell script for your laptop that does the same thing with nodejs and curl.

Result: No more typing that silly password in.

## How the Android app works

1. Checks if you're already online (HTTPS GET to example.com)
2. If not, fetches the login page from `http://172.30.0.1/login`
3. Extracts the per-session salt from the `hexMD5()` call in the page JavaScript
4. Computes `MD5("-" + password + salt)` to produce the hashed password
5. POSTs the login form with `username=invitados` and the computed hash
6. Reports success or failure with a detailed step-by-step log

## Quick start (pre-built APK)

A signed release APK is included in the repo:

```
wget https://raw.githubusercontent.com/kristopolous/debconf26-wifi/main/app-release.apk
```

Or clone and grab it locally:

```
git clone https://github.com/kristopolous/debconf26-wifi.git
# APK is at: app-release.apk
```

Sideload it onto your android phone (enable "Install unknown apps" for your file manager or browser). You can also `adb push` it.

## Shell script (laptops)

`debconf26-hotelwifi.sh` is a standalone Bash version for laptops/desktops. Run it in a terminal on the hotel network and it will authenticate through the same captive portal:

```
chmod +x debconf26-hotelwifi.sh
./debconf26-hotelwifi.sh
```

## Building from source

Open in Android Studio and build normally.

- **Debug APK**: Build > Build Bundle(s) / APK(s) > Build APK(s)
- **Release APK**: Build > Generate Signed Bundle / APK > choose APK

## Requirements

- Android 10+ (API 29)
- No special permissions needed (no camera, no location, no network settings)

## License

This project is licensed under the GNU General Public License v3.0. See [LICENSE](LICENSE) for details.
