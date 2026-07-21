package com.hotelwifi.network

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.CookieJar
import okhttp3.Cookie
import okhttp3.HttpUrl
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class Step(
    val name: String,
    val detail: String = "",
    val success: Boolean? = null
)

data class AuthResult(
    val success: Boolean,
    val message: String,
    val steps: List<Step>
)

class NetworkManager(private val context: Context) {

    companion object {
        private const val USERNAME = "invitados"
        private const val PLAINTEXT_PASSWORD = "hotel127ATEUNL"
        private const val DST = "http://example.com/"
        private const val POPUP = "true"

        private val PORTAL_URLS = listOf(
            "http://172.30.0.1/login",
            "http://unlate.hotel/login",
        )
    }

    private val cookieStore = object : CookieJar {
        private val cookies = mutableMapOf<String, MutableList<Cookie>>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val key = url.host
            this.cookies.getOrPut(key) { mutableListOf() }.apply {
                removeAll { existing -> cookies.any { it.name == existing.name } }
                addAll(cookies)
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            return cookies[url.host]?.filter { !it.hasExpired() } ?: emptyList()
        }

        private fun Cookie.hasExpired(): Boolean {
            return expiresAt < System.currentTimeMillis()
        }
    }

    private val client = OkHttpClient.Builder()
        .cookieJar(cookieStore)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun authenticate(onStep: (Step) -> Unit): AuthResult = withContext(Dispatchers.IO) {
        val steps = mutableListOf<Step>()

        fun emit(step: Step) {
            steps.add(step)
            onStep(step)
        }

        val noRedirectClient = client.newBuilder()
            .followRedirects(false)
            .build()

        for (portalUrl in PORTAL_URLS) {
            emit(Step("Check connectivity", "GET $portalUrl"))
            try {
                val checkRequest = Request.Builder()
                    .url(portalUrl)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36")
                    .build()
                val checkResponse = noRedirectClient.newCall(checkRequest).execute()
                val checkCode = checkResponse.code
                val checkBody = checkResponse.body?.string() ?: ""
                checkResponse.close()

                if (checkCode in listOf(301, 302)) {
                    val location = checkResponse.header("Location") ?: ""
                    if (location.contains("/status")) {
                        emit(Step("Check connectivity", "Redirected to /status — already connected", true))
                        return@withContext AuthResult(true, "Already connected!", steps)
                    }
                }

                if (checkCode == 200 && !checkBody.contains("hexMD5")) {
                    emit(Step("Check connectivity", "HTTP $checkCode, no login form — already connected", true))
                    return@withContext AuthResult(true, "Already connected!", steps)
                }

                emit(Step("Check connectivity", "HTTP $checkCode (need auth)", true))
                break
            } catch (e: Exception) {
                emit(Step("Check connectivity", "Failed: ${e.message} (need auth)", true))
                continue
            }
        }

        var lastError: Exception? = null

        for (baseUrl in PORTAL_URLS) {

            emit(Step("GET login page", "url=$baseUrl"))

            val html: String
            try {
                html = getPage(baseUrl)
                emit(Step("GET login page", "received ${html.length} bytes", true))
            } catch (e: Exception) {
                emit(Step("GET login page", "FAILED: ${e.message}", false))
                lastError = e
                continue
            }

            emit(Step("Extract salt from hexMD5()"))
            val hashedPassword: String
            try {
                val (hash, detail) = hashPassword(html)
                hashedPassword = hash
                emit(Step("Extract salt from hexMD5()", detail, true))
            } catch (e: Exception) {
                emit(Step("Extract salt from hexMD5()", "FAILED: ${e.message}", false))
                lastError = e
                continue
            }

            emit(Step("Hash password", "hash=$hashedPassword", true))

            emit(Step("POST login form", "url=$baseUrl, user=$USERNAME"))
            try {
                val result = postLogin(baseUrl, hashedPassword)
                steps.addAll(result.steps)
                result.steps.forEach { onStep(it) }
                if (result.success) {
                    return@withContext result.copy(steps = steps.toList())
                }
                lastError = Exception(result.message)
            } catch (e: Exception) {
                emit(Step("POST login form", "FAILED: ${e.message}", false))
                lastError = e
                continue
            }
        }

        AuthResult(false, "Error: ${lastError?.message ?: "Could not reach captive portal"}", steps.toList())
    }

    private fun getPage(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36")
            .build()

        val response = client.newCall(request).execute()
        val code = response.code
        val body = response.body?.string() ?: throw Exception("HTTP $code: empty response")
        response.close()

        if (code !in listOf(200, 302, 301)) {
            throw Exception("HTTP $code from $url")
        }
        return body
    }

    private fun hashPassword(html: String): Pair<String, String> {
        val hexMd5Regex = Regex("""hexMD5\(([^)]+)\)""", RegexOption.DOT_MATCHES_ALL)
        val match = hexMd5Regex.find(html)
            ?: throw Exception("No hexMD5() call found in page")

        val args = match.groupValues[1]
        val parts = args.split("document.login.password.value")
        if (parts.size != 2) {
            throw Exception("Unexpected hexMD5 argument structure")
        }

        val prefixStr = parseJsStringLiteral(parts[0].trim().removeSuffix("+").trim())
        val suffixStr = parseJsStringLiteral(parts[1].trim().removePrefix("+").trim())

        val prefixHex = prefixStr.toByteArray(Charsets.ISO_8859_1).joinToString("") { "%02x".format(it) }
        val suffixHex = suffixStr.toByteArray(Charsets.ISO_8859_1).joinToString("") { "%02x".format(it) }

        val prefixBytes = prefixStr.toByteArray(Charsets.ISO_8859_1)
        val passwordBytes = PLAINTEXT_PASSWORD.toByteArray(Charsets.UTF_8)
        val suffixBytes = suffixStr.toByteArray(Charsets.ISO_8859_1)

        val input = prefixBytes + passwordBytes + suffixBytes

        val md5 = MessageDigest.getInstance("MD5")
        val digest = md5.digest(input)
        val hash = digest.joinToString("") { "%02x".format(it) }

        val detail = "prefix=0x$prefixHex (${prefixBytes.size}B), " +
                "suffix=0x$suffixHex (${suffixBytes.size}B), " +
                "hash=$hash"
        return hash to detail
    }

    private fun parseJsStringLiteral(s: String): String {
        val unquoted = s.trim().removeSurrounding("'").removeSurrounding("\"")
        val result = StringBuilder()
        var i = 0
        while (i < unquoted.length) {
            if (unquoted[i] == '\\' && i + 1 < unquoted.length) {
                val next = unquoted[i + 1]
                when {
                    next.isDigit() -> {
                        var octalStr = ""
                        var j = i + 1
                        while (j < unquoted.length && j < i + 4 && unquoted[j].isDigit() && unquoted[j] <= '7') {
                            octalStr += unquoted[j]
                            j++
                        }
                        val code = octalStr.toInt(8)
                        result.append(code.toChar())
                        i = j
                    }
                    next == 'x' || next == 'X' -> {
                        if (i + 3 < unquoted.length) {
                            val hexStr = unquoted.substring(i + 2, i + 4)
                            val code = hexStr.toInt(16)
                            result.append(code.toChar())
                            i += 4
                        } else {
                            result.append(next)
                            i += 2
                        }
                    }
                    else -> {
                        result.append(next)
                        i += 2
                    }
                }
            } else {
                result.append(unquoted[i])
                i++
            }
        }
        return result.toString()
    }

    private fun postLogin(baseUrl: String, hashedPassword: String): AuthResult {
        val steps = mutableListOf<Step>()

        val formBody = FormBody.Builder()
            .add("username", USERNAME)
            .add("password", hashedPassword)
            .add("dst", DST)
            .add("popup", POPUP)
            .build()

        val request = Request.Builder()
            .url(baseUrl)
            .post(formBody)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36")
            .header("Content-Type", "application/x-www-form-urlencoded")
            .header("Referer", baseUrl)
            .build()

        val response = client.newCall(request).execute()
        val code = response.code
        val body = response.body?.string() ?: ""
        response.close()

        val bodyPreview = body.take(200).replace("\n", " ")

        return when {
            code == 200 -> {
                if (body.contains("Estás conectado") || body.contains("Redireccion")) {
                    steps.add(Step("POST login form", "HTTP $code (authenticated), body: $bodyPreview", true))
                    AuthResult(true, "Connected successfully!", steps)
                } else if (body.contains("hexMD5") || body.contains("name=\"login\"")) {
                    steps.add(Step("POST login form", "HTTP $code (login page still shown, auth failed), body: $bodyPreview", false))
                    AuthResult(false, "Auth rejected by portal", steps)
                } else {
                    steps.add(Step("POST login form", "HTTP $code, body: $bodyPreview", true))
                    AuthResult(true, "Connected successfully!", steps)
                }
            }
            code in listOf(301, 302) -> {
                steps.add(Step("POST login form", "HTTP $code (redirect = accepted), body: $bodyPreview", true))
                AuthResult(true, "Connected successfully!", steps)
            }
            else -> {
                steps.add(Step("POST login form", "HTTP $code from $baseUrl, body: $bodyPreview", false))
                AuthResult(false, "Portal returned HTTP $code", steps)
            }
        }
    }
}
