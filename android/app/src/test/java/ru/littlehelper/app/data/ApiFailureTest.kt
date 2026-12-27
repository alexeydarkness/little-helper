package ru.littlehelper.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class ApiFailureTest {
    @Test
    fun networkErrorsHaveDistinctMessagesWithoutRawDiagnostics() {
        val failures = listOf(
            ConnectException("internal"),
            SocketTimeoutException("internal"),
            UnknownHostException("internal"),
            SSLHandshakeException("internal"),
        ).map { it.toApiFailure() }
        assertEquals(4, failures.map { it.message }.distinct().size)
        failures.forEach {
            assertFalse(it.message.orEmpty().contains("internal"))
        }
    }

    @Test
    fun retryOnlyTransientFailures() {
        assertTrue(SocketTimeoutException().toApiFailure().retryable)
        assertTrue(ApiFailure("Unavailable", status = 503).retryable)
        assertFalse(SSLHandshakeException("certificate").toApiFailure().retryable)
        assertFalse(ApiFailure("Not found", status = 404).retryable)
    }
}
