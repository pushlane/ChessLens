package com.example.data.remote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom

object LichessAuthManager {

    const val CLIENT_ID = "com.aistudio.chesslab.qvkmtp"
    const val REDIRECT_URI = "com.aistudio.chesslab.qvkmtp://oauth/callback"
    const val SCOPES = "study:read preference:read puzzle:read"

    data class PkceRequest(
        val verifier: String,
        val state: String,
        val authUrl: Uri
    )

    fun createPkceRequest(): PkceRequest {
        val verifier = randomUrlSafe(64)
        val state = randomUrlSafe(24)
        val challenge = sha256Base64Url(verifier)

        val uri = Uri.parse("https://lichess.org/oauth").buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", CLIENT_ID)
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("scope", SCOPES)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("state", state)
            .build()

        return PkceRequest(verifier = verifier, state = state, authUrl = uri)
    }

    fun launchBrowserAuth(context: Context, authUrl: Uri) {
        val intent = Intent(Intent.ACTION_VIEW, authUrl).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: android.content.ActivityNotFoundException) {
            throw IllegalStateException("Cihazda web tarayıcısı bulunamadı. Lichess kullanıcı adınızla doğrudan giriş yapabilirsiniz.")
        }
    }

    private fun randomUrlSafe(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun sha256Base64Url(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }
}
