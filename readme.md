# DebConf26 Hotel WiFi

Recklessly vibe coded in about an hour.

An Android app that auto-authenticates to the Hotel UNL ATE captive portal at DebConf 2026. Standard QR codes don't work because the portal uses a dynamic per-session salt in a JavaScript MD5 hash — this app handles that automatically.

## How it works

1. Checks if you're already online (HTTPS GET to example.com)
2. If not, fetches the login page from `http://172.30.0.1/login`
3. Extracts the per-session salt from the `hexMD5()` call in the page JavaScript
4. Computes `MD5("-" + password + salt)` to produce the hashed password
5. POSTs the login form with `username=invitados` and the computed hash
6. Reports success or failure with a detailed step-by-step log

## Building

Open in Android Studio and build normally.

- **Debug APK**: Build > Build Bundle(s) / APK(s) > Build APK(s)
- **Release APK**: Build > Generate Signed Bundle / APK > choose APK

## Requirements

- Android 10+ (API 29)
- No special permissions needed (no camera, no location, no network settings)

## License

This project is licensed under the GNU General Public License v3.0. See [LICENSE](LICENSE) for details.
