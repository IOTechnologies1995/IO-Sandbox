package com.example.core

import android.util.Log
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

enum class ErrorCategory(val badge: String) {
    AUTH("AUTH ERROR"),
    APP_CHECK("APP CHECK"),
    NETWORK("NETWORK"),
    AI_QUOTA("AI QUOTA"),
    FIRESTORE("FIRESTORE"),
    TIMEOUT("TIMEOUT"),
    UNKNOWN("RUNTIME"),
}

data class DiagnosticError(
    val category: ErrorCategory,
    val title: String,
    val message: String,
    val guidance: String,
    val rawDetail: String? = null,
)

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?,
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val auth = FirebaseAuth.getInstance()
    val currentUser = auth.currentUser

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

object DiagnosticErrorMapper {

    fun fromAuthError(throwable: Throwable): DiagnosticError {
        val raw = throwable.localizedMessage ?: throwable.toString()
        val lower = raw.lowercase()
        return when {
            throwable is GetCredentialCancellationException -> DiagnosticError(
                category = ErrorCategory.AUTH,
                title = "Google Sign-In Cancelled",
                message = "The sign-in flow was dismissed or cancelled before a Google credential was returned.",
                guidance = "Tap Sign in with Google again and select an active Google account. If this happens immediately without a chooser, verify the APK SHA-1 fingerprint is registered in Firebase.",
                rawDetail = raw,
            )

            throwable is NoCredentialException -> DiagnosticError(
                category = ErrorCategory.AUTH,
                title = "No Google Account Found",
                message = "Credential Manager could not find an eligible Google account on this device.",
                guidance = "Sign in to a Google account in Android Settings or Google Play services, then retry.",
                rawDetail = raw,
            )

            isNetworkCause(throwable, lower) -> DiagnosticError(
                category = ErrorCategory.NETWORK,
                title = "Authentication Network Error",
                message = "Could not reach Google Identity or Firebase Auth servers.",
                guidance = "Verify internet connectivity and DNS resolution in the Diagnostics tab, then retry.",
                rawDetail = raw,
            )

            throwable is FirebaseAuthException -> DiagnosticError(
                category = ErrorCategory.AUTH,
                title = "Firebase Auth Rejected (${throwable.errorCode})",
                message = raw,
                guidance = "Confirm Google Sign-In is enabled in Firebase Authentication and OAuth client IDs match google-services.json.",
                rawDetail = "${throwable.errorCode}: $raw",
            )

            throwable is GetCredentialException -> DiagnosticError(
                category = ErrorCategory.AUTH,
                title = "Credential Manager Error",
                message = raw,
                guidance = "Ensure Google Play services is up to date and default_web_client_id is valid.",
                rawDetail = raw,
            )

            else -> DiagnosticError(
                category = ErrorCategory.AUTH,
                title = "Authentication Failure",
                message = raw,
                guidance = "Review Auth configuration and retry Google Sign-In.",
                rawDetail = raw,
            )
        }
    }

    fun fromAiError(throwable: Throwable): DiagnosticError {
        val raw = collectCauseSummary(throwable)
        val lower = raw.lowercase()
        return when {
            throwable is TimeoutCancellationException -> DiagnosticError(
                category = ErrorCategory.TIMEOUT,
                title = "AI Inference Timed Out",
                message = "Firebase AI Logic did not finish streaming within 60 seconds.",
                guidance = "Try a shorter prompt or verify network latency using the Diagnostics tab.",
                rawDetail = raw,
            )

            isAppCheckCause(lower) -> DiagnosticError(
                category = ErrorCategory.APP_CHECK,
                title = "App Check Attestation Failure (HTTP 403)",
                message = "Firebase AI Logic rejected the request because App Check attestation could not be verified.",
                guidance = "In debug builds, verify FIREBASE_APPCHECK_DEBUG_TOKEN is registered on the Firebase project. Run the App Check probe in Diagnostics to inspect token acquisition.",
                rawDetail = raw,
            )

            isQuotaCause(lower) -> DiagnosticError(
                category = ErrorCategory.AI_QUOTA,
                title = "AI Quota or Rate Limit Exceeded",
                message = "Gemini model quota or requests-per-minute limit was exhausted for this Firebase project.",
                guidance = "Wait briefly before retrying, switch to gemini-3.5-flash-lite, or check Firebase AI Logic quota usage in Firebase Console.",
                rawDetail = raw,
            )

            isNetworkCause(throwable, lower) -> DiagnosticError(
                category = ErrorCategory.NETWORK,
                title = "Network Unavailable for AI Logic",
                message = "Unable to connect to the Firebase AI Logic endpoint.",
                guidance = "Confirm device connectivity is online and validated in the Diagnostics tab.",
                rawDetail = raw,
            )

            else -> DiagnosticError(
                category = ErrorCategory.UNKNOWN,
                title = "Firebase AI Logic Error",
                message = throwable.localizedMessage ?: "AI generation failed.",
                guidance = "Inspect the raw diagnostic trace below and verify model availability in your Firebase project.",
                rawDetail = raw,
            )
        }
    }

    fun fromFirestoreError(throwable: Throwable): DiagnosticError {
        val firestoreEx = generateSequence(throwable) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        val raw = firestoreEx?.message ?: throwable.localizedMessage ?: throwable.toString()
        val lower = raw.lowercase()

        if (firestoreEx != null) {
            return when (firestoreEx.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED -> DiagnosticError(
                    category = ErrorCategory.FIRESTORE,
                    title = "Firestore Permission Denied",
                    message = "Security rules rejected this operation on the provisioned database.",
                    guidance = "Verify you are signed in with Google and that note fields satisfy length/tag constraints (title 1-120 chars, content <= 10,000 chars).",
                    rawDetail = "${firestoreEx.code}: $raw",
                )

                FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED -> DiagnosticError(
                    category = ErrorCategory.AI_QUOTA,
                    title = "Firestore Quota Exceeded",
                    message = "This project reached its Cloud Firestore free-tier usage quota.",
                    guidance = "Free-tier quotas reset daily. Check Spark plan Enterprise edition limits in Firebase Console.",
                    rawDetail = "${firestoreEx.code}: $raw",
                )

                FirebaseFirestoreException.Code.UNAVAILABLE -> DiagnosticError(
                    category = ErrorCategory.NETWORK,
                    title = "Firestore Service Unavailable",
                    message = "Cloud Firestore could not be reached over the network.",
                    guidance = "Check network connectivity in Diagnostics. Cached data remains viewable while offline.",
                    rawDetail = "${firestoreEx.code}: $raw",
                )

                FirebaseFirestoreException.Code.NOT_FOUND -> DiagnosticError(
                    category = ErrorCategory.FIRESTORE,
                    title = "Firestore Resource Not Found",
                    message = "The requested database or document could not be found.",
                    guidance = "Verify R.string.firestore_database_id matches the provisioned Enterprise database.",
                    rawDetail = "${firestoreEx.code}: $raw",
                )

                else -> DiagnosticError(
                    category = ErrorCategory.FIRESTORE,
                    title = "Firestore Error (${firestoreEx.code})",
                    message = raw,
                    guidance = "Check Firestore rules and Diagnostics telemetry for backend health.",
                    rawDetail = "${firestoreEx.code}: $raw",
                )
            }
        }

        return when {
            isAppCheckCause(lower) -> DiagnosticError(
                category = ErrorCategory.APP_CHECK,
                title = "App Check Attestation Failure",
                message = raw,
                guidance = "Run the App Check token probe in Diagnostics to verify attestation.",
                rawDetail = raw,
            )

            isNetworkCause(throwable, lower) -> DiagnosticError(
                category = ErrorCategory.NETWORK,
                title = "Firestore Network Error",
                message = "Unable to reach Cloud Firestore.",
                guidance = "Verify internet connectivity in the Diagnostics tab.",
                rawDetail = raw,
            )

            else -> DiagnosticError(
                category = ErrorCategory.FIRESTORE,
                title = "Cloud Storage Error",
                message = raw,
                guidance = "Ensure you are authenticated and retry the operation.",
                rawDetail = raw,
            )
        }
    }

    fun fromAppCheckError(throwable: Throwable): DiagnosticError {
        val raw = collectCauseSummary(throwable)
        val lower = raw.lowercase()
        return if (isNetworkCause(throwable, lower)) {
            DiagnosticError(
                category = ErrorCategory.NETWORK,
                title = "App Check Network Failure",
                message = "Could not contact Firebase App Check token exchange servers.",
                guidance = "Check internet connectivity and retry the App Check probe.",
                rawDetail = raw,
            )
        } else {
            DiagnosticError(
                category = ErrorCategory.APP_CHECK,
                title = "App Check Token Acquisition Failed",
                message = throwable.localizedMessage ?: "Unable to obtain an App Check attestation token.",
                guidance = "Verify debug token registration (debug builds) or reCAPTCHA Enterprise site key configuration (release builds).",
                rawDetail = raw,
            )
        }
    }

    private fun isAppCheckCause(lower: String): Boolean {
        return lower.contains("app check") ||
            lower.contains("appcheck") ||
            lower.contains("attestation") ||
            lower.contains("403") ||
            lower.contains("forbidden") ||
            lower.contains("firebase-app-check")
    }

    private fun isQuotaCause(lower: String): Boolean {
        return lower.contains("quota") ||
            lower.contains("resource_exhausted") ||
            lower.contains("resource exhausted") ||
            lower.contains("429") ||
            lower.contains("rate limit") ||
            lower.contains("too many requests")
    }

    private fun isNetworkCause(throwable: Throwable, lower: String): Boolean {
        val hasNetworkException = generateSequence(throwable) { it.cause }.any {
            it is UnknownHostException ||
                it is ConnectException ||
                it is SocketTimeoutException ||
                it is IOException
        }
        return hasNetworkException ||
            lower.contains("unable to resolve host") ||
            lower.contains("network error") ||
            lower.contains("no address associated") ||
            lower.contains("failed to connect") ||
            lower.contains("offline") ||
            lower.contains("unavailable")
    }

    private fun collectCauseSummary(throwable: Throwable): String {
        return generateSequence(throwable) { it.cause }
            .take(4)
            .mapNotNull { it.localizedMessage ?: it.javaClass.simpleName }
            .distinct()
            .joinToString(" | ")
    }
}
