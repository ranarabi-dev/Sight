package com.example

import com.example.data.remote.BrevoEmailService
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress

class BrevoEmailServiceTest {
    private lateinit var server: HttpServer
    private lateinit var baseUrl: String

    private var sendersStatus = 200
    private var sendersBody = """{"senders":[{"name":"Sight","email":"verified@example.org","active":true}]}"""
    private var accountStatus = 200
    private var accountBody = """{"email":"owner@example.org"}"""
    private var sendStatus = 201
    private var sendBody = """{"messageId":"<msg-123>"}"""
    private var eventsBody = """{"events":[{"event":"delivered"}]}"""
    private var capturedSenderInPayload: String? = null

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v3/senders") { exchange ->
            val bytes = sendersBody.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(sendersStatus, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.createContext("/v3/account") { exchange ->
            val bytes = accountBody.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(accountStatus, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.createContext("/v3/smtp/email") { exchange ->
            capturedSenderInPayload = exchange.requestBody.bufferedReader().readText()
            val bytes = sendBody.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(sendStatus, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.createContext("/v3/smtp/statistics/events") { exchange ->
            val bytes = eventsBody.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}/"
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun sendsOtpUsingVerifiedBrevoSender() = runBlocking {
        val service = BrevoEmailService(baseUrl = baseUrl, apiKeyOverride = "xkeysib-test-key")
        val res = service.sendOtpEmail(
            recipientName = "Ali",
            recipientEmail = "ali@ue.edu.pk",
            otpCode = "123456",
            fallbackSenderEmail = "ali@ue.edu.pk"
        )
        assertTrue(res.isSuccess)
        assertTrue(capturedSenderInPayload.orEmpty().contains("verified@example.org"))
    }

    @Test
    fun surfaces401KeyNotFoundErrorClearly() = runBlocking {
        sendersStatus = 401
        sendersBody = """{"message":"Key not found","code":"unauthorized"}"""
        val service = BrevoEmailService(baseUrl = baseUrl, apiKeyOverride = "xkeysib-bad-key")
        val res = service.sendOtpEmail(
            recipientName = "Ali",
            recipientEmail = "ali@ue.edu.pk",
            otpCode = "123456",
            fallbackSenderEmail = "ali@ue.edu.pk"
        )
        assertTrue(res.isFailure)
        val msg = res.exceptionOrNull()?.message.orEmpty()
        assertTrue(msg.contains("401"))
        assertTrue(msg.contains("Key not found"))
    }

    @Test
    fun fallsBackToAccountEmailWhenSendersListIsEmpty() = runBlocking {
        sendersBody = """{"senders":[]}"""
        accountBody = """{"email":"signup@example.org"}"""
        val service = BrevoEmailService(baseUrl = baseUrl, apiKeyOverride = "xkeysib-test-key")
        val res = service.sendOtpEmail(
            recipientName = "Ali",
            recipientEmail = "ali@ue.edu.pk",
            otpCode = "654321",
            fallbackSenderEmail = null
        )
        assertTrue(res.isSuccess)
        assertTrue(capturedSenderInPayload.orEmpty().contains("signup@example.org"))
    }

    @Test
    fun catchesAsyncBrevoSenderRejectionEvent() = runBlocking {
        eventsBody = """{"events":[{"event":"error","reason":"Validate your sender or authenticate your domain"}]}"""
        val service = BrevoEmailService(baseUrl = baseUrl, apiKeyOverride = "xkeysib-test-key")
        val res = service.sendOtpEmail(
            recipientName = "Ali",
            recipientEmail = "ali@ue.edu.pk",
            otpCode = "654321"
        )
        assertTrue(res.isFailure)
        assertEquals(
            "Email rejected by Brevo: Validate your sender or authenticate your domain",
            res.exceptionOrNull()?.message
        )
    }
}
