package com.meowmelody.music.cloud

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.meowmelody.music.BuildConfig
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.handleDeeplinks
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.createSupabaseClient
import kotlinx.coroutines.CancellationException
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
    private val supabaseUrl = BuildConfig.SUPABASE_URL.trim().trimEnd('/')
    private val supabaseAnonKey = BuildConfig.SUPABASE_ANON_KEY.trim()

    // Validate the public project endpoint without constructing the SDK client.
    // Cloud auth is optional and must not add SDK initialization to every offline launch.
    val isConfigured: Boolean = runCatching {
        val parsed = Uri.parse(supabaseUrl)
        parsed.scheme.equals("https", ignoreCase = true) &&
            !parsed.host.isNullOrBlank() &&
            supabaseAnonKey.isNotBlank()
    }.getOrDefault(false)

    private val clientDelegate = lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        if (!isConfigured) {
            null
        } else {
            runCatching {
                createSupabaseClient(
                    supabaseUrl = supabaseUrl,
                    supabaseKey = supabaseAnonKey
                ) {
                    install(Auth) {
                        scheme = AUTH_SCHEME
                        host = AUTH_HOST
                        flowType = io.github.jan.supabase.auth.FlowType.PKCE
                    }
                }
            }.getOrNull()
        }
    }

    private val client get() = clientDelegate.value

    private fun unavailableMessage(clientAvailable: Boolean = false): String? = when {
        !isConfigured -> "Add a valid Supabase HTTPS URL and anon key to enable cloud sync."
        !clientAvailable -> "Cloud sync is unavailable. Local music playback is still available."
        else -> null
    }

    private val mutableState = MutableStateFlow(
        CloudAccountState(
            configured = isConfigured,
            message = unavailableMessage(clientAvailable = isConfigured)
        )
    )
    val state: StateFlow<CloudAccountState> = mutableState.asStateFlow()

    suspend fun refresh() {
        val supabase = client
        val email = try {
            supabase?.auth?.currentUserOrNull()?.email
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        mutableState.value = mutableState.value.copy(
            email = email,
            configured = supabase != null,
            busy = false,
            message = unavailableMessage(clientAvailable = supabase != null)
        )
    }

    suspend fun signInWithGoogle() {
        val supabase = client ?: error(
            unavailableMessage(clientAvailable = false) ?: "Cloud account is not available."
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
        val callbackUri: Uri = intent?.data ?: return
        // Do not instantiate Supabase on normal launcher starts or audio-file VIEW intents.
        if (!callbackUri.scheme.equals(AUTH_SCHEME, ignoreCase = true) ||
            !callbackUri.host.equals(AUTH_HOST, ignoreCase = true)
        ) return

        val supabase = client ?: return
        runCatching { supabase.handleDeeplinks(intent) }
    }

    suspend fun accessToken(): String? {
        return try {
            client?.auth?.currentSessionOrNull()?.accessToken
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    suspend fun setMessage(message: String?, busy: Boolean = false) {
        mutableState.value = mutableState.value.copy(message = message, busy = busy)
    }

    companion object {
        const val AUTH_SCHEME = "meowmelody"
        const val AUTH_HOST = "login"
    }
}
