package com.example.data.diagnostics

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.example.BuildConfig
import com.example.R
import com.example.core.AppCheckInitSnapshot
import com.example.core.AppCheckStatusTracker
import com.example.data.ai.SandboxAiModel
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "DiagnosticsCollector"

data class NetworkTelemetry(
    val isConnected: Boolean = false,
    val transportType: String = "Offline",
    val isValidated: Boolean = false,
    val isMetered: Boolean = false,
)

data class AppTelemetry(
    val appName: String,
    val developer: String,
    val versionName: String,
    val versionCode: Int,
    val applicationId: String,
    val buildType: String,
)

data class DeviceTelemetry(
    val androidVersion: String,
    val apiLevel: Int,
    val securityPatch: String,
    val manufacturer: String,
    val model: String,
    val primaryAbi: String,
)

data class FirebaseTelemetry(
    val isInitialized: Boolean,
    val appCount: Int,
    val projectId: String,
    val mobileSdkAppId: String,
    val firestoreDatabaseId: String,
    val authStatus: String,
    val authEmail: String?,
    val authUid: String?,
    val preferredAiModel: String,
    val appCheck: AppCheckInitSnapshot,
)

data class AppCheckProbeResult(
    val latencyMs: Long,
    val tokenPrefix: String,
    val expiresAtFormatted: String,
)

class DiagnosticsCollector(context: Context) {

    private val appContext = context.applicationContext
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    fun readAppTelemetry(): AppTelemetry = AppTelemetry(
        appName = appContext.getString(R.string.app_name),
        developer = appContext.getString(R.string.brand_company),
        versionName = BuildConfig.VERSION_NAME,
        versionCode = BuildConfig.VERSION_CODE,
        applicationId = BuildConfig.APPLICATION_ID,
        buildType = if (BuildConfig.DEBUG) "DEBUG" else "RELEASE",
    )

    fun readDeviceTelemetry(): DeviceTelemetry = DeviceTelemetry(
        androidVersion = Build.VERSION.RELEASE ?: "Unknown",
        apiLevel = Build.VERSION.SDK_INT,
        securityPatch = Build.VERSION.SECURITY_PATCH ?: "Unknown",
        manufacturer = Build.MANUFACTURER.replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString()
        },
        model = Build.MODEL ?: "Unknown",
        primaryAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "Unknown",
    )

    fun readFirebaseTelemetry(): FirebaseTelemetry {
        val apps = runCatching { FirebaseApp.getApps(appContext) }.getOrDefault(emptyList())
        val defaultApp = apps.firstOrNull()
        val dbId = runCatching { appContext.getString(R.string.firestore_database_id) }
            .getOrDefault("Unavailable")
        val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()

        return FirebaseTelemetry(
            isInitialized = defaultApp != null,
            appCount = apps.size,
            projectId = defaultApp?.options?.projectId ?: "Not configured",
            mobileSdkAppId = defaultApp?.options?.applicationId ?: "Not configured",
            firestoreDatabaseId = dbId,
            authStatus = if (currentUser != null) "Authenticated (Google)" else "Signed Out",
            authEmail = currentUser?.email,
            authUid = currentUser?.uid,
            preferredAiModel = SandboxAiModel.GEMINI_35_FLASH_LITE.modelId,
            appCheck = AppCheckStatusTracker.snapshot,
        )
    }

    fun readCurrentNetworkTelemetry(): NetworkTelemetry {
        val activeNetwork = connectivityManager.activeNetwork ?: return NetworkTelemetry()
        val caps = connectivityManager.getNetworkCapabilities(activeNetwork)
            ?: return NetworkTelemetry()
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val isMetered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        val transport = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "Other"
        }
        return NetworkTelemetry(
            isConnected = hasInternet,
            transportType = if (hasInternet) transport else "Offline",
            isValidated = isValidated,
            isMetered = isMetered,
        )
    }

    fun observeNetworkTelemetry(): Flow<NetworkTelemetry> = callbackFlow {
        trySend(readCurrentNetworkTelemetry())

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(readCurrentNetworkTelemetry())
            }

            override fun onLost(network: Network) {
                trySend(readCurrentNetworkTelemetry())
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities,
            ) {
                trySend(readCurrentNetworkTelemetry())
            }
        }

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        runCatching {
            connectivityManager.registerNetworkCallback(request, callback)
        }.onFailure {
            Log.w(TAG, "Failed to register network callback", it)
        }

        awaitClose {
            runCatching { connectivityManager.unregisterNetworkCallback(callback) }
        }
    }

    suspend fun probeAppCheckToken(): Result<AppCheckProbeResult> {
        return try {
            val startMs = SystemClock.elapsedRealtime()
            val token = FirebaseAppCheck.getInstance().getAppCheckToken(false).await()
            val elapsedMs = SystemClock.elapsedRealtime() - startMs
            val formatter = SimpleDateFormat("HH:mm:ss z", Locale.US)
            val expiresStr = formatter.format(Date(token.expireTimeMillis))
            val preview = if (token.token.length > 14) {
                "${token.token.take(10)}…${token.token.takeLast(4)}"
            } else {
                "Verified"
            }
            Result.success(
                AppCheckProbeResult(
                    latencyMs = elapsedMs,
                    tokenPrefix = preview,
                    expiresAtFormatted = expiresStr,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "App Check token probe failed", e)
            Result.failure(e)
        }
    }
}
