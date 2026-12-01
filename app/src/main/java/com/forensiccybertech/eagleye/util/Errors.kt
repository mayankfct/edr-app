package com.forensiccybertech.eagleye.util

import com.forensiccybertech.eagleye.network.WriteException
import kotlinx.serialization.SerializationException
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** What went wrong, in terms the UI can react to (icon, title, whether retrying makes sense). */
enum class ErrorKind(val title: String, val retryable: Boolean) {
    Offline("You're offline", true),
    Timeout("The server is slow to respond", true),
    Session("Session expired", false),
    Forbidden("Access denied", false),
    NotFound("Not found", false),
    RateLimited("Too many requests", true),
    Server("Server problem", true),
    BadData("Unexpected response", true),
    Secure("Secure connection failed", false),
    Unknown("Something went wrong", true),
}

class AppError(val kind: ErrorKind, val message: String)

/** Maps any exception thrown by a network call or parser to a user-facing error. Never exposes URLs, stack traces or server internals. */
fun classify(e: Throwable): AppError = when {
    e is WriteException -> when (e.code) {
        401 -> AppError(ErrorKind.Session, e.message)
        403 -> AppError(ErrorKind.Forbidden, e.message)
        404 -> AppError(ErrorKind.NotFound, e.message)
        in 500..599 -> AppError(ErrorKind.Server, e.message)
        else -> AppError(ErrorKind.Unknown, e.message)
    }
    e is HttpException -> when (val c = e.code()) {
        401 -> AppError(ErrorKind.Session, "Your session has expired. Sign in again.")
        403 -> AppError(ErrorKind.Forbidden, "Your account doesn't have permission to view this. Ask an administrator if you need access.")
        404 -> AppError(ErrorKind.NotFound, "This item no longer exists or the feature isn't enabled for your tenant.")
        408 -> AppError(ErrorKind.Timeout, "The server took too long to respond. Try again.")
        429 -> AppError(ErrorKind.RateLimited, "Too many requests. Wait a moment and try again.")
        in 500..599 -> AppError(ErrorKind.Server, "The server had a problem. Try again shortly.")
        else -> AppError(ErrorKind.Unknown, "The server rejected the request ($c).")
    }
    e is SocketTimeoutException -> AppError(ErrorKind.Timeout, "The server took too long to respond. Try again.")
    e is UnknownHostException || e is ConnectException -> AppError(ErrorKind.Offline, "No internet connection. Check your network and try again.")
    e is SSLException -> AppError(ErrorKind.Secure, "Couldn't establish a secure connection. Check the date and time on your device, or your network.")
    e is IOException -> AppError(ErrorKind.Offline, "Network error. Check your connection and try again.")
    e is SerializationException || e is IllegalArgumentException || e is ClassCastException ->
        AppError(ErrorKind.BadData, "The server sent data the app couldn't read. Pull to refresh; if it keeps happening, update the app.")
    else -> AppError(ErrorKind.Unknown, "Couldn't load data. Try again.")
}

fun errorMessage(e: Throwable): String = classify(e).message

private fun http(code: Int): Throwable =
    HttpException(retrofit2.Response.error<Any>(code, "".toResponseBody(null)))

private val EXAMPLES: Map<ErrorKind, List<Throwable>> = mapOf(
    ErrorKind.Offline to listOf(UnknownHostException(), IOException()),
    ErrorKind.Timeout to listOf(SocketTimeoutException(), http(408)),
    ErrorKind.Session to listOf(http(401)),
    ErrorKind.Forbidden to listOf(http(403)),
    ErrorKind.NotFound to listOf(http(404)),
    ErrorKind.RateLimited to listOf(http(429)),
    ErrorKind.Server to listOf(http(500), http(502), http(503)),
    ErrorKind.BadData to listOf(SerializationException("x")),
    ErrorKind.Secure to listOf(SSLException("x")),
)

/** Kind for a message produced by [errorMessage], so a screen that only holds the text can still pick the right heading and icon. */
fun errorKindFor(message: String): ErrorKind =
    EXAMPLES.entries.firstOrNull { (_, ex) -> ex.any { classify(it).message == message } }?.key ?: ErrorKind.Unknown
