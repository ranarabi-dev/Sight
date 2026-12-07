package com.example.data.remote

import com.example.BuildConfig
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class BrevoAddress(
    val name: String,
    val email: String
)

@JsonClass(generateAdapter = true)
data class BrevoEmailPayload(
    val sender: BrevoAddress,
    val to: List<BrevoAddress>,
    val subject: String,
    val htmlContent: String,
    val textContent: String
)

@JsonClass(generateAdapter = true)
data class BrevoSendResponse(
    val messageId: String? = null
)

@JsonClass(generateAdapter = true)
data class BrevoEventItem(
    val event: String? = null,
    val reason: String? = null,
    val email: String? = null
)

@JsonClass(generateAdapter = true)
data class BrevoSenderItem(
    val name: String? = null,
    val email: String? = null,
    val active: Boolean = false
)

@JsonClass(generateAdapter = true)
data class BrevoSendersResponse(
    val senders: List<BrevoSenderItem> = emptyList()
)

@JsonClass(generateAdapter = true)
data class BrevoAccountResponse(
    val email: String? = null,
    val firstName: String? = null,
    val lastName: String? = null
)

@JsonClass(generateAdapter = true)
data class BrevoEventsResponse(
    val events: List<BrevoEventItem> = emptyList()
)

interface BrevoRetrofitApi {
    @GET("v3/senders")
    suspend fun getSenders(
        @Header("api-key") apiKey: String,
        @Header("accept") accept: String = "application/json"
    ): Response<BrevoSendersResponse>

    @GET("v3/account")
    suspend fun getAccount(
        @Header("api-key") apiKey: String,
        @Header("accept") accept: String = "application/json"
    ): Response<BrevoAccountResponse>

    @POST("v3/smtp/email")
    suspend fun sendTransactionalEmail(
        @Header("api-key") apiKey: String,
        @Header("accept") accept: String = "application/json",
        @Body payload: BrevoEmailPayload
    ): Response<BrevoSendResponse>

    @GET("v3/smtp/statistics/events")
    suspend fun getMessageEvents(
        @Header("api-key") apiKey: String,
        @Header("accept") accept: String = "application/json",
        @Query("messageId") messageId: String,
        @Query("limit") limit: Int = 5
    ): Response<BrevoEventsResponse>
}

class BrevoEmailService(
    private val baseUrl: String = "https://api.brevo.com/",
    private val apiKeyOverride: String? = null
) {
    private val api: BrevoRetrofitApi

    @Volatile
    private var cachedSenderEmail: String? = null

    init {
        val logger = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .addInterceptor(logger)
            .build()

        val moshi = Moshi.Builder()
            .add(KotlinJsonAdapterFactory())
            .build()

        api = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(BrevoRetrofitApi::class.java)
    }

    private fun currentApiKey(): String = (apiKeyOverride ?: BuildConfig.BREVO_API_KEY).trim()

    fun isConfigured(): Boolean {
        val key = currentApiKey()
        return key.isNotEmpty() && key != "MY_BREVO_API_KEY"
    }

    private suspend fun resolveSenderEmail(
        apiKey: String,
        fallbackSignedInEmail: String?
    ): Result<String> {
        cachedSenderEmail?.let { return Result.success(it) }

        var networkFailure: Throwable? = null

        // 1. Fetch verified/active senders configured in the Brevo account
        val sendersResp = try {
            api.getSenders(apiKey = apiKey)
        } catch (e: Exception) {
            networkFailure = e
            null
        }
        if (sendersResp != null) {
            if (sendersResp.code() == 401 || sendersResp.code() == 403) {
                val errBody = sendersResp.errorBody()?.string()?.take(180).orEmpty()
                return Result.failure(
                    IllegalStateException(
                        "Brevo API key was rejected (HTTP ${sendersResp.code()}: $errBody). Create a fresh API v3 key in Brevo (SMTP & API > API Keys), update BREVO_API_KEY in AI Studio Secrets, and rebuild."
                    )
                )
            }
            if (sendersResp.isSuccessful) {
                val senders = sendersResp.body()?.senders.orEmpty()
                val chosen = senders.firstOrNull { it.active && !it.email.isNullOrBlank() && it.email.contains("@") }
                    ?: senders.firstOrNull { !it.email.isNullOrBlank() && it.email.contains("@") }
                val senderEmail = chosen?.email?.trim()
                if (!senderEmail.isNullOrBlank()) {
                    cachedSenderEmail = senderEmail
                    return Result.success(senderEmail)
                }
            }
        }

        // 2. Fallback to the Brevo account login email (created automatically at Brevo signup)
        val accountResp = try {
            api.getAccount(apiKey = apiKey)
        } catch (e: Exception) {
            if (networkFailure == null) networkFailure = e
            null
        }
        if (accountResp != null) {
            if (accountResp.code() == 401 || accountResp.code() == 403) {
                val errBody = accountResp.errorBody()?.string()?.take(180).orEmpty()
                return Result.failure(
                    IllegalStateException(
                        "Brevo API key was rejected (HTTP ${accountResp.code()}: $errBody). Create a fresh API v3 key in Brevo (SMTP & API > API Keys), update BREVO_API_KEY in AI Studio Secrets, and rebuild."
                    )
                )
            }
            if (accountResp.isSuccessful) {
                val accountEmail = accountResp.body()?.email?.trim()
                if (!accountEmail.isNullOrBlank() && accountEmail.contains("@")) {
                    cachedSenderEmail = accountEmail
                    return Result.success(accountEmail)
                }
            }
        }

        if (networkFailure != null) {
            return Result.failure(
                IllegalStateException("Network error contacting Brevo: ${networkFailure.localizedMessage ?: "Check internet connection"}")
            )
        }

        // 3. Final fallback to non-UE signed-in Google email
        val signedIn = fallbackSignedInEmail?.trim().orEmpty()
        if (signedIn.contains("@") && !signedIn.lowercase().endsWith("ue.edu.pk")) {
            return Result.success(signedIn)
        }

        return Result.failure(
            IllegalStateException(
                "No verified sender email found in your Brevo account. Open Brevo > Settings > Senders, Domains & IPs > Senders and verify a sender email."
            )
        )
    }

    suspend fun sendOtpEmail(
        recipientName: String,
        recipientEmail: String,
        otpCode: String,
        fallbackSenderEmail: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val key = currentApiKey()
        if (key.isEmpty() || key == "MY_BREVO_API_KEY") {
            return@withContext Result.failure(
                IllegalStateException(
                    "Brevo API key is not configured. Please add BREVO_API_KEY in the AI Studio Secrets panel."
                )
            )
        }

        val senderResult = resolveSenderEmail(key, fallbackSenderEmail)
        val senderEmail = senderResult.getOrElse { err ->
            return@withContext Result.failure(err)
        }

        val safeName = recipientName.replace("<", "").replace(">", "").ifBlank { "UE Student" }
        val payload = BrevoEmailPayload(
            sender = BrevoAddress(name = "Sight Campus Assist", email = senderEmail),
            to = listOf(BrevoAddress(name = safeName, email = recipientEmail)),
            subject = "Your Sight UE Verification Code: $otpCode",
            htmlContent = """
                <div style="font-family:Arial,sans-serif;padding:24px;background:#f8fafc;color:#0f172a;">
                  <h2 style="color:#0b1f3a;margin-bottom:8px;">Sight — UE Township Campus</h2>
                  <p>Assalam-o-Alaikum $safeName,</p>
                  <p>Use this 6-digit verification code to verify your official <strong>@ue.edu.pk</strong> account:</p>
                  <div style="font-size:32px;font-weight:bold;letter-spacing:8px;color:#0b1f3a;background:#fef3c7;padding:16px 24px;border-radius:12px;display:inline-block;margin:16px 0;">
                    $otpCode
                  </div>
                  <p style="font-size:13px;color:#475569;">This code expires in 10 minutes. If you did not request it, ignore this email.</p>
                </div>
            """.trimIndent(),
            textContent = "Sight UE Township Campus verification code: $otpCode (expires in 10 minutes)."
        )

        return@withContext try {
            val response = api.sendTransactionalEmail(apiKey = key, payload = payload)
            if (!response.isSuccessful) {
                val errBody = response.errorBody()?.string()?.take(240) ?: "HTTP ${response.code()}"
                return@withContext Result.failure(IllegalStateException("Email delivery failed: $errBody"))
            }

            val messageId = response.body()?.messageId
            if (!messageId.isNullOrBlank()) {
                // Verify Brevo did not asynchronously reject the sender or recipient
                delay(1500L)
                val eventsResp = runCatching {
                    api.getMessageEvents(apiKey = key, messageId = messageId)
                }.getOrNull()
                if (eventsResp != null && eventsResp.isSuccessful) {
                    val failureEvent = eventsResp.body()?.events?.firstOrNull { ev ->
                        val kind = ev.event?.lowercase().orEmpty()
                        kind == "error" || kind == "blocked" || kind == "hardbounces" || kind == "invalid"
                    }
                    if (failureEvent != null) {
                        val reason = failureEvent.reason ?: "Brevo rejected sender $senderEmail"
                        return@withContext Result.failure(
                            IllegalStateException("Email rejected by Brevo: $reason")
                        )
                    }
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
