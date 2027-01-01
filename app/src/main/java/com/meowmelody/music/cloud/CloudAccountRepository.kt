package com.meowmelody.music.cloud

import android.content.Context
import android.content.Intent
import com.meowmelody.music.BuildConfig
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.handleDeeplinks
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.createSupabaseClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CloudAccountState(
    val email: String? = null,
    val configured: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null
)

class CloudAccountRepository(context: Context) {
    private val appContext = context.applicationContext
    val isConfigured: Boolean =
        BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()

    // Cloud sync is optional. Invalid/missing project configuration must never prevent
    // the offline music player from creating its main screen.
    private val client = if (isConfigured) {
        runCatching {
            createSupabaseClient(
                supabaseUrl = BuildConfig.SUPABASE_URL,
                supabaseKey = BuildConfig.SUPABASE_ANON_KEY
            ) {
                install(Auth) {
                    scheme = AUTH_SCHEME
                    host = AUTH_HOST
                    flowType = io.github.jan.supabase.auth.FlowType.PKCE
                }
            }
        }.getOrNull()
    } else null

    private val clientAvailable: Boolean
        get() = client != null

    private fun unavailableMessage(): String? = when {
        !isConfigured -> "Add Supabase URL and anon key to enable cloud sync."
        !clientAvailable -> "Cloud sync configuration is invalid. Local music playback is still available."
        else -> null
    }

    private val mutableState = MutableStateFlow(
        CloudAccountState(
            configured = clientAvailable,
            message = unavailableMessage()
        )
    )
    val state: StateFlow<CloudAccountState> = mutableState.asStateFlow()

    suspend fun refresh() {
        val email = runCatching { client?.auth?.currentUserOrNull()?.email }.getOrNull()
        mutableState.value = mutableState.value.copy(
            email = email,
            configured = clientAvailable,
            busy = false,
            message = unavailableMessage()
        )
    }

    suspend fun signInWithGoogle() {
        val supabase = client ?: error(
            unavailableMessage() ?: "Cloud account is not available."
        )
        mutableState.value = mutableState.value.copy(busy = true, message = "Opening Google sign-in…")
        try {
            supabase.auth.signInWith(Google)
            mutableState.value = mutableState.value.copy(
                busy = false,
                message = "Finish Google sign-in in your browser. Meow Melody will return automatically."
            )
        } catch (error: Throwable) {
            mutableState.value = mutableState.value.copy(busy = false, message = error.message ?: "Google sign-in failed.")
            throw error
        }
    }

    suspend fun signOut() {
        client?.auth?.signOut()
        mutableState.value = mutableState.value.copy(email = null, busy = false, message = "Signed out.")
    }

    fun handleDeepLink(intent: Intent?) {
        if (intent == null) return
        val supabase = client ?: return
        runCatching { supabase.handleDeeplinks(intent) }
    }

    suspend fun accessToken(): String? =
        runCatching { client?.auth?.currentSessionOrNull()?.accessToken }.getOrNull()

    suspend fun setMessage(message: String?, busy: Boolean = false) {
        mutableState.value = mutableState.value.copy(message = message, busy = busy)
    }

    companion object {
        const val AUTH_SCHEME = "meowmelody"
        const val AUTH_HOST = "login"
    }
}
