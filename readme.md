# PRD: Lightweight Android Captive Portal Auto-Authenticator

## 1. Context & Objective
We are building a single-purpose, lightweight Android application designed to automate login to a local captive portal (`http://172.30.0.1/login`). 

Standard QR codes fail on this network because:
1. Native camera scanners treat QR codes as standard HTTP GET requests.
2. The router's captive portal relies on dynamic JavaScript state (a UUID/nonce generated per session/adapter connection).
3. The auth endpoint requires an HTTP POST request populated with this dynamic nonce.

The application will act as the middleware: binding to the Wi-Fi interface, scraping the dynamic token from the HTML/JS response of a GET request, and submitting the authenticated POST request automatically upon launch or QR trigger.

---

## 2. Target Architecture & Tech Stack
* **Target OS:** Android 10 (API 29) to Android 15 (API 35+)
* **Language:** Kotlin
* **HTTP Client:** OkHttp 4.x (with CookieJar enabled for session persistence)
* **HTML Parsing / Token Extraction:** JSoup or Regex pattern matching
* **QR Scanning Engine:** CameraX + Google ML Kit Barcode Scanning API
* **Custom Scheme / Deep Link:** `hotelwifi://connect`

---

## 3. Core Functional Requirements

### Requirement 1: Wi-Fi Interface Binding (Critical)
Because Android routes unauthenticated Wi-Fi traffic away from primary system sockets and favors cellular data, the app MUST explicitly bind all HTTP network calls to the active Wi-Fi interface.
* Use `ConnectivityManager` and `NetworkRequest.Builder()` specifying `TRANSPORT_WIFI`.
* Execute `connectivityManager.bindProcessToNetwork(wifiNetwork)` prior to initiating any OkHttp calls.

### Requirement 2: Two-Step Authentication Flow
Upon activation (via launch or QR scan), execute the following asynchronous flow:

#### Step A: GET Initial State
1. Perform `GET http://172.30.0.1/login`
2. Retrieve response body and retain session cookies via OkHttp `CookieJar`.
3. Extract dynamic nonce/UUID value from the returned HTML/JS payload using a robust Regex rule (e.g., matching pattern like `var\s+(?:nonce|token|uuid)\s*=\s*["']([^"']+)["']` or hidden form input value).

#### Step B: Form Construction & POST
1. Construct form body with content type `application/x-www-form-urlencoded`.
2. Populate parameters:
   * `username`: `invitados`
   * `password`: `bd7aed4b6a447d7277e2f6cbaebffcb3`
   * `dst`: `http://example.com/`
   * `popup`: `true`
   * `[extracted_nonce_key]`: `[extracted_nonce_value]`
3. Execute `POST http://172.30.0.1/login` using the bound Wi-Fi socket.
4. Verify HTTP 200/302 response status.

### Requirement 3: Entry Points / Invocation
1. **App Launch Auto-Trigger:** App attempts authentication sequence automatically upon cold start if connected to the target SSID/Wi-Fi.
2. **Deep Link / Custom Scheme Handler:** App listens for `hotelwifi://connect` via `AndroidManifest.xml` intent filter.
3. **In-App Camera QR Scanner:** Built-in CameraX scanner that parses any QR containing the target URL/scheme and runs the login sequence without leaving the app.

---

## 4. UI / UX Design
* **Minimalist Single Screen Architecture:**
  * Status indicator text: `[Connecting...]`, `[Extracting Token...]`, `[Connected Successfully!]`, or `[Failed: Error Details]`.
  * Visual indicator: Green checkmark on success, retry button on failure.
  * In-App Camera preview area (collapsible/overlay) for QR scanning.
* Standard Android Toast message on background/deep-link success ("Hotel Wi-Fi Authenticated").

---

## 5. Non-Functional & Security Requirements
* **Permission Requests:** Camera permission (`android.permission.CAMERA`), Access Fine/Coarse Location, and Network State permissions.
* **Non-Blocking Logic:** All networking MUST run off the main thread (Coroutines/Dispatchers.IO).
* **Cleartext Traffic:** Enable `android:usesCleartextTraffic="true"` in `AndroidManifest.xml` because target endpoint uses plain HTTP (`http://172.30.0.1`).

---

## 6. Project Structure Requirements for Claude Code
Please generate:
1. `build.gradle.kts` (App level) with OkHttp, CameraX, MLKit Barcode Scanning, and Coroutines dependencies.
2. `AndroidManifest.xml` with proper intent-filters (`hotelwifi://connect`) and cleartext HTTP settings.
3. `NetworkManager.kt` handling socket binding and the 2-step OkHttp GET/POST flow with Regex token extraction.
4. `MainActivity.kt` with modern Jetpack Compose UI showing connection state, retry logic, and embedded CameraX scanner.
