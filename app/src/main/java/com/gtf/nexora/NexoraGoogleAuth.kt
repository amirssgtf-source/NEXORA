package com.gtf.nexora

import android.app.Activity
import android.content.Intent
import android.content.Context
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.firebase.auth.GoogleAuthProvider

object NexoraGoogleAuth {
    fun client(context: Context) = GoogleSignIn.getClient(
        context,
        GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestIdToken(context.getString(R.string.default_web_client_id))
            .build()
    )

    fun isConfigured(context: Context): Boolean {
        val id = context.getString(R.string.default_web_client_id)
        return id.endsWith(".apps.googleusercontent.com") && !id.startsWith("REPLACE_")
    }

    fun credential(data: Intent?) =
        GoogleAuthProvider.getCredential(GoogleSignIn.getSignedInAccountFromIntent(data).result?.idToken, null)

    fun isCancelled(resultCode: Int) = resultCode != Activity.RESULT_OK
}
