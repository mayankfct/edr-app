package com.forensiccybertech.eagleye.network

import com.forensiccybertech.eagleye.BuildConfig
import com.forensiccybertech.eagleye.data.EncryptedCookieJar
import com.forensiccybertech.eagleye.data.SessionManager
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit

val AUTH_ORIGIN = "https://${BuildConfig.AUTH_HOST}"

/** The only POSTs the app may send: sign-in, silent token refresh, sign-out (all on the auth host). */
private val AUTH_POST_PATHS = setOf("/api/auth/login", "/api/refresh", "/api/logout")

/** Custom IOA management (rules and rule groups, including assigning devices to groups). */
private val WRITE_PREFIXES = listOf("/api/v1/custom-rules", "/api/v1/custom-rule-groups")
private val WRITE_METHODS = setOf("POST", "PUT", "DELETE")

/** Device and quarantine actions the console offers, matched exactly (never a prefix). Bulk and force-uninstall are not included. */
private val ACTION_ROUTES = listOf(
    "POST" to Regex("^/api/v1/tenants/[^/]+/hosts/[^/]+/(isolate|unisolate|force-update)$"),
    "POST" to Regex("^/api/v1/agents/[^/]+/(restart|uninstall)$"),
    "POST" to Regex("^/api/v1/actions/[^/]+/restore$"),
    "DELETE" to Regex("^/api/v1/actions/[^/]+/[^/]+$"),                      // remove an action-log entry
    "POST" to Regex("^/api/v1/hosts/restart$"),                              // restart all agents (scope in body)
    "POST" to Regex("^/api/v1/tenants/[^/]+/hosts/force-update$"),           // update all agents
    "POST" to Regex("^/api/v1/notifications/recipients$"),
    "PUT" to Regex("^/api/v1/notifications/recipients/[^/]+$"),
    "DELETE" to Regex("^/api/v1/notifications/recipients/[^/]+$"),
    "PUT" to Regex("^/api/v1/tenants/[^/]+/lr/settings$"),                   // live-response consent setting
)

/** True for the only writes the app may send: Custom IOA rules/groups, USB-block rule, and the device actions above. */
fun isAllowedWrite(method: String, path: String): Boolean =
    ACTION_ROUTES.any { (m, rx) -> m == method && rx.matches(path) } ||
        (method in WRITE_METHODS && WRITE_PREFIXES.any { path == it || path.startsWith("$it/") })

/**
 * Allow-list guard: GET/HEAD are always allowed; POST only to the three auth endpoints above; POST/PUT/DELETE only to
 * the Custom IOA endpoints and the exact device-action routes above, on the app host. Everything else is rejected
 * locally with a synthetic 405 and never leaves the device.
 */
class ReadOnlyGuard(private val authHost: String = BuildConfig.AUTH_HOST, private val appHost: String = BuildConfig.APP_HOST) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        val ok = req.method == "GET" || req.method == "HEAD" ||
            (req.method == "POST" && req.url.host == authHost && req.url.encodedPath in AUTH_POST_PATHS) ||
            (req.url.host == appHost && isAllowedWrite(req.method, req.url.encodedPath))
        if (ok) return chain.proceed(req)
        return Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(405)
            .message("Blocked: action not permitted in this client")
            .body("".toResponseBody("text/plain".toMediaType())).build()
    }
}

fun authPost(path: String, jsonBody: String? = null): Request = Request.Builder()
    .url("$AUTH_ORIGIN$path")
    .header("Origin", AUTH_ORIGIN)     // the auth server rejects requests without a same-origin Origin header
    .post((jsonBody ?: "").toRequestBody("application/json".toMediaType()))
    .build()

/**
 * Handles expiry for API calls to the app host:
 *  - 401 {"action":"refresh_required"} -> POST /api/refresh once, then retry the call (same flow as the web console)
 *  - any other 401, or a redirect to login -> session is gone: wipe cookies, go to the login screen
 */
class SessionInterceptor(private val jar: EncryptedCookieJar, private val session: SessionManager) : Interceptor {
    private val lock = Any()
    private val json = Json { isLenient = true }

    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        val resp = chain.proceed(req)
        if (req.url.host != BuildConfig.APP_HOST || !jar.hasSession()) return resp
        if (resp.isRedirect) { resp.close(); session.expire(); return resp }
        if (resp.code != 401) return resp

        val action = runCatching {
            (json.parseToJsonElement(resp.peekBody(8192).string()) as JsonObject)["action"]?.jsonPrimitive?.content
        }.getOrNull()
        if (action != "refresh_required" || req.tag(Retried::class.java) != null) { session.expire(); return resp }

        val refreshed = synchronized(lock) {
            runCatching { chain.proceed(authPost("/api/refresh")).use { it.isSuccessful } }.getOrDefault(false)
        }
        if (!refreshed) { session.expire(); return resp }
        resp.close()
        return chain.proceed(req.newBuilder().tag(Retried::class.java, Retried).build())
    }

    private object Retried
}

class ApiClient(jar: EncryptedCookieJar, session: SessionManager) {
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false)
        .cookieJar(jar)
        .addInterceptor(ReadOnlyGuard())
        .addInterceptor(SessionInterceptor(jar, session))
        .apply {
            if (BuildConfig.DEBUG) addInterceptor(HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
                redactHeader("Cookie"); redactHeader("Set-Cookie")
            })
        }
        .build()

    private val retrofit: Retrofit = Retrofit.Builder().baseUrl(BuildConfig.BASE_URL).client(http).build()

    val alerts: AlertsService = retrofit.create(AlertsService::class.java)
    val stats: StatsService = retrofit.create(StatsService::class.java)
    val hosts: HostsService = retrofit.create(HostsService::class.java)
    val vulns: VulnsService = retrofit.create(VulnsService::class.java)
    val ioa: IoaService = retrofit.create(IoaService::class.java)
    val actions: ActionsService = retrofit.create(ActionsService::class.java)
    val settings: SettingsService = retrofit.create(SettingsService::class.java)
    /** Create/edit/delete for Custom IOA rules and groups; the only writes the guard allows. */
    val writer = IoaWriter(http)
}
