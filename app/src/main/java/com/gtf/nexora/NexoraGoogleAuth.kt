package com.gtf.nexora

import android.content.Context
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.firebase.auth.GoogleAuthProvider

object NexoraGoogleAuth {
    fun client(context: Context) = GoogleSignIn.getClient(
        context,
        GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestIdToken(context.getString(R.string.nexora_web_client_id))
            .build()
    )

    fun isConfigured(context: Context): Boolean {
        val id = context.getString(R.string.nexora_web_client_id)
        return id.endsWith(".apps.googleusercontent.com") && !id.startsWith("REPLACE_")
    }
}
