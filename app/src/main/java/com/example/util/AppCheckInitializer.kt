package com.example.util

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import kotlinx.coroutines.tasks.await

private const val TAG = "AppCheckInit"

// App Check contract keys defined by Firebase SDK and the runtime harness.
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

enum class AppCheckProviderMode {
    UNINITIALIZED,
    DEBUG_WITH_INTENT_TOKEN,
    DEBUG_LOCAL_SECRET,
    RECAPTCHA_ENTERPRISE,
    MISSING_SITE_KEY,
    INIT_ERROR
}

object AppCheckDiagnostics {
    @Volatile
    var providerMode: AppCheckProviderMode = AppCheckProviderMode.UNINITIALIZED
        internal set

    @Volatile
    var hasInjectedDebugToken: Boolean = false
        internal set

    @Volatile
    var initError: String? = null
        internal set

    @Volatile
    var lastTokenError: String? = null
        internal set
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        val appCheck = FirebaseAppCheck.getInstance()

        if (BuildConfig.DEBUG) {
            val persistenceKey = FirebaseApp.getInstance().persistenceKey
            val prefs = context.getSharedPreferences(
                "$DEBUG_STORE_PREFIX$persistenceKey",
                Context.MODE_PRIVATE
            )
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                // Synchronous commit ensures token is persisted before provider factory initialization.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                AppCheckDiagnostics.hasInjectedDebugToken = true
                AppCheckDiagnostics.providerMode = AppCheckProviderMode.DEBUG_WITH_INTENT_TOKEN
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else {
                if (prefs.getString(DEBUG_SECRET_KEY, null).isNullOrBlank()) {
                    prefs.edit()
                        .putString(DEBUG_SECRET_KEY, java.util.UUID.randomUUID().toString())
                        .commit()
                }
                if (!AppCheckDiagnostics.hasInjectedDebugToken) {
                    AppCheckDiagnostics.providerMode = AppCheckProviderMode.DEBUG_LOCAL_SECRET
                }
                Log.w(TAG, "No debug token found in Intent extra.")
            }

            appCheck.installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance(),
                true
            )
            AppCheckDiagnostics.initError = null
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    appCheck.installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey),
                        true
                    )
                    AppCheckDiagnostics.providerMode = AppCheckProviderMode.RECAPTCHA_ENTERPRISE
                    AppCheckDiagnostics.initError = null
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    AppCheckDiagnostics.providerMode = AppCheckProviderMode.MISSING_SITE_KEY
                    AppCheckDiagnostics.initError = "recaptcha_site_key resource string is blank."
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                AppCheckDiagnostics.providerMode = AppCheckProviderMode.MISSING_SITE_KEY
                AppCheckDiagnostics.initError = "recaptcha_site_key string resource not found in package."
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
            }
        }

        // Pre-warm App Check attestation token in background so first AI request has a valid token ready
        appCheck.getAppCheckToken(false)
            .addOnSuccessListener {
                AppCheckDiagnostics.lastTokenError = null
                Log.d(TAG, "App Check token pre-warmed successfully.")
            }
            .addOnFailureListener { err ->
                AppCheckDiagnostics.lastTokenError = err.localizedMessage ?: err.message ?: err.javaClass.simpleName
                Log.w(TAG, "App Check token pre-warm warning: ${err.message}")
            }
    } catch (e: Exception) {
        AppCheckDiagnostics.providerMode = AppCheckProviderMode.INIT_ERROR
        AppCheckDiagnostics.initError = e.localizedMessage ?: e.message ?: e.javaClass.simpleName
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

fun readLocalAppCheckDebugSecret(context: Context): String? {
    if (!BuildConfig.DEBUG) return null
    return runCatching {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        context.getSharedPreferences("$DEBUG_STORE_PREFIX$persistenceKey", Context.MODE_PRIVATE)
            .getString(DEBUG_SECRET_KEY, null)
            ?.takeIf { it.isNotBlank() }
    }.getOrNull()
}

suspend fun ensureAppCheckTokenReady(forceRefresh: Boolean = false): Result<String> {
    val initErr = AppCheckDiagnostics.initError
    if (!initErr.isNullOrBlank()) {
        return Result.failure(IllegalStateException(initErr))
    }
    return try {
        val tokenResult = FirebaseAppCheck.getInstance().getAppCheckToken(forceRefresh).await()
        val token = tokenResult.token
        if (token.isBlank()) {
            val msg = "App Check returned an empty token."
            AppCheckDiagnostics.lastTokenError = msg
            Result.failure(IllegalStateException(msg))
        } else {
            AppCheckDiagnostics.lastTokenError = null
            Result.success(token)
        }
    } catch (e: Exception) {
        val msg = e.localizedMessage ?: e.message ?: e.javaClass.simpleName
        AppCheckDiagnostics.lastTokenError = msg
        Log.w(TAG, "ensureAppCheckTokenReady(forceRefresh=$forceRefresh) failed: $msg", e)
        Result.failure(e)
    }
}

