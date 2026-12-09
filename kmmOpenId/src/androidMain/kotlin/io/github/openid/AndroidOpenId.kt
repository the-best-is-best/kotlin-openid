package io.github.openid

import android.app.Activity
import io.github.kmmcrypto.KMMCrypto
import kotlinx.coroutines.suspendCancellableCoroutine
import net.openid.appauth.AppAuthConfiguration
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.TokenResponse
import net.openid.appauth.connectivity.ConnectionBuilder
import net.openid.appauth.connectivity.DefaultConnectionBuilder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class AndroidOpenId(
    /** Connect timeout (ms) for token requests. Defaults to AppAuth's 15s. */
    private val connectTimeoutMs: Int = DEFAULT_TIMEOUT_MS,
    /** Read timeout (ms) for token requests. Defaults to AppAuth's 15s. */
    private val readTimeoutMs: Int = DEFAULT_TIMEOUT_MS,
) {

    private val kmmCrypto = KMMCrypto()

    private val connectionBuilder = ConnectionBuilder { uri ->
        (DefaultConnectionBuilder.INSTANCE.openConnection(uri)).apply {
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
        }
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 15_000
    }



    fun handleLogoutResult(result: androidx.activity.result.ActivityResult): Boolean {
        return result.resultCode == Activity.RESULT_OK
    }

    suspend fun handleAuthResult(result: androidx.activity.result.ActivityResult): AuthResult? {
        val data = result.data
        if (data != null) {
            val response = AuthorizationResponse.fromIntent(data)
            val error = AuthorizationException.fromIntent(data)

            if (response != null) {
                return exchangeAuthorizationCode(response)
            } else if (error != null) {
                handleAuthError(error)
            }
        }
        saveData(null)
        return null
    }

    private suspend fun exchangeAuthorizationCode(response: AuthorizationResponse): AuthResult? {
        val tokenRequest = response.createTokenExchangeRequest()
        val authService = AuthorizationService(
            applicationContext,
            AppAuthConfiguration.Builder()
                .setConnectionBuilder(connectionBuilder)
                .build()
        )

        return suspendCancellableCoroutine { cont ->
            authService.performTokenRequest(tokenRequest) { tokenResponse, exception ->
                if (tokenResponse != null) {
                    val authResult = handleTokenResponse(tokenResponse)
                    saveData(authResult)
                    if (authResult != null) {

                        cont.resume(authResult)

                    } else {
                        cont.resume(null)

                    }
                } else if (exception != null) {
                    cont.resumeWithException(exception)
                } else {
                    cont.resume(null)
                }
            }
        }
    }

    private fun handleAuthError(error: AuthorizationException) {
        println("Authorization error: ${error.message}")
    }

    private fun handleTokenResponse(tokenResponse: TokenResponse?): AuthResult? {
        val accessToken = tokenResponse?.accessToken
        val refreshToken = tokenResponse?.refreshToken
        val idToken = tokenResponse?.idToken

        return if (accessToken != null && refreshToken != null && idToken != null)
            AuthResult(accessToken, refreshToken, idToken)
        else null
    }

    private fun saveData(data: AuthResult?) {

        if (data != null) {
            val jsonString = kotlinx.serialization.json.Json.encodeToString(data)

            kmmCrypto.saveData(AuthOpenId.key, AuthOpenId.group, jsonString)
            println("data saved")
        } else {
            kmmCrypto.saveData(AuthOpenId.key, AuthOpenId.group, "")
            println("data removed")
        }
    }


}


