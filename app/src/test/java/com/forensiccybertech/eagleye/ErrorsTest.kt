package com.forensiccybertech.eagleye

import com.forensiccybertech.eagleye.network.WriteException
import com.forensiccybertech.eagleye.util.ErrorKind
import com.forensiccybertech.eagleye.util.classify
import com.forensiccybertech.eagleye.util.errorKindFor
import com.forensiccybertech.eagleye.util.errorMessage
import kotlinx.serialization.SerializationException
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class ErrorsTest {
    private fun http(code: Int) = HttpException(Response.error<Any>(code, "".toResponseBody(null)))

    @Test fun networkProblemsAreOffline() {
        assertEquals(ErrorKind.Offline, classify(UnknownHostException()).kind)
        assertEquals(ErrorKind.Offline, classify(ConnectException()).kind)
        assertEquals(ErrorKind.Offline, classify(IOException("boom")).kind)
    }

    @Test fun timeoutsAreDistinctFromOffline() {
        assertEquals(ErrorKind.Timeout, classify(SocketTimeoutException()).kind)
        assertEquals(ErrorKind.Timeout, classify(http(408)).kind)
    }

    @Test fun tlsFailuresAreNotRetryable() {
        val e = classify(SSLHandshakeException("bad cert"))
        assertEquals(ErrorKind.Secure, e.kind)
        assertFalse(e.kind.retryable)
    }

    @Test fun httpStatusesMapToKinds() {
        assertEquals(ErrorKind.Session, classify(http(401)).kind)
        assertEquals(ErrorKind.Forbidden, classify(http(403)).kind)
        assertEquals(ErrorKind.NotFound, classify(http(404)).kind)
        assertEquals(ErrorKind.RateLimited, classify(http(429)).kind)
        for (c in listOf(500, 502, 503, 504)) assertEquals(c.toString(), ErrorKind.Server, classify(http(c)).kind)
    }

    @Test fun forbiddenAndSessionAreNotRetryable() {
        assertFalse(ErrorKind.Forbidden.retryable)
        assertFalse(ErrorKind.Session.retryable)
        assertTrue(ErrorKind.Server.retryable)
    }

    @Test fun unreadableDataIsBadData() {
        assertEquals(ErrorKind.BadData, classify(SerializationException("x")).kind)
        assertEquals(ErrorKind.BadData, classify(IllegalArgumentException("x")).kind)
        assertEquals(ErrorKind.BadData, classify(ClassCastException()).kind)
    }

    @Test fun writeExceptionsKeepTheirMessage() {
        val e = classify(WriteException(409, "Group already exists"))
        assertEquals("Group already exists", e.message)
        assertEquals(ErrorKind.Unknown, e.kind)
        assertEquals(ErrorKind.Forbidden, classify(WriteException(403, "no")).kind)
        assertEquals(ErrorKind.Server, classify(WriteException(503, "down")).kind)
    }

    @Test fun unknownExceptionsGetAGenericMessage() {
        assertEquals(ErrorKind.Unknown, classify(IllegalStateException("secret internal detail")).kind)
    }

    @Test fun messagesNeverLeakInternals() {
        for (t in listOf(IllegalStateException("password=hunter2"), IOException("https://internal.host/api"), SerializationException("{token:abc}"))) {
            val m = errorMessage(t)
            assertFalse(m, m.contains("hunter2") || m.contains("internal.host") || m.contains("token"))
        }
    }

    @Test fun kindCanBeRecoveredFromTheMessage() {
        for (t in listOf(UnknownHostException(), SocketTimeoutException(), http(403), http(404), http(429), http(500), http(503), SerializationException("x"), SSLHandshakeException("x"))) {
            assertEquals(t.toString(), classify(t).kind, errorKindFor(errorMessage(t)))
        }
        assertEquals(ErrorKind.Unknown, errorKindFor("something we never produced"))
    }
}
