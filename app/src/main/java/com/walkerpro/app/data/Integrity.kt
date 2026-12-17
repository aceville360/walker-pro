package com.walkerpro.app.data

import android.content.Context
import com.walkerpro.app.BuildConfig
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.StandardIntegrityManager
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Play Integrity (standard requests).
 *
 * Requires:
 *  - BuildConfig.PLAY_INTEGRITY_CLOUD_PROJECT (GCP project number)
 *  - the app's package + signing cert registered in Play Console
 *  - Play Integrity API enabled on that project
 *
 * Without a configured project the token is null and the server runs in
 * shadow mode (verdict recorded, not blocking).
 */
object Integrity {

    suspend fun token(context: Context, requestHash: String): String? {
        val project = BuildConfig.PLAY_INTEGRITY_CLOUD_PROJECT
        if (project.isBlank()) return null
        return try {
            val manager = IntegrityManagerFactory.createStandard(context)
            val prepared: StandardIntegrityManager.StandardIntegrityTokenProvider =
                suspendCancellableCoroutine { cont ->
                    manager.prepareIntegrityToken(
                        StandardIntegrityManager.PrepareIntegrityTokenRequest.builder()
                            .setCloudProjectNumber(project.toLong())
                            .build()
                    ).addOnSuccessListener { cont.resume(it) }
                        .addOnFailureListener { cont.resumeWith(Result.failure(it)) }
                }
            suspendCancellableCoroutine { cont ->
                prepared.request(
                    StandardIntegrityManager.StandardIntegrityTokenRequest.builder()
                        .setRequestHash(requestHash)
                        .build()
                ).addOnSuccessListener { cont.resume(it.token()) }
                    .addOnFailureListener { cont.resumeWith(Result.failure(it)) }
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun requestHash(installationId: String, localDate: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest("$installationId|$localDate".toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
