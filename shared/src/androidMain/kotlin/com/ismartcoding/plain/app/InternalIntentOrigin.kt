package com.ismartcoding.plain.app

import android.content.Context
import android.content.Intent
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Marks intents that PlainApp sends to its own exported MainActivity, so internal-only
 * navigation extras (CHAT_TARGET_ID, SHARE_IMAGE_PATH, EXTRA_MEDIA_PATH, and ACTION_VIEW
 * of PlainApp's private share-preview copies) cannot be spoofed by other apps.
 *
 * The marker is a random secret kept in noBackupFilesDir, which other apps cannot read.
 * It survives process restarts, so notification PendingIntents and pinned home-screen
 * shortcuts created earlier keep working.
 */
object InternalIntentOrigin {
    const val EXTRA_INTERNAL_ORIGIN = "com.ismartcoding.plain.extra.INTERNAL_ORIGIN"
    private const val FILE_NAME = "internal_intent_origin"

    @Volatile
    private var cached: String? = null

    fun attach(context: Context, intent: Intent): Intent =
        intent.putExtra(EXTRA_INTERNAL_ORIGIN, secret(context))

    fun isInternal(context: Context, intent: Intent): Boolean {
        val given = runCatching { intent.getStringExtra(EXTRA_INTERNAL_ORIGIN) }.getOrNull() ?: return false
        return matches(given, secret(context))
    }

    internal fun matches(given: String?, expected: String?): Boolean {
        if (given.isNullOrEmpty() || expected.isNullOrEmpty()) return false
        return MessageDigest.isEqual(given.toByteArray(Charsets.UTF_8), expected.toByteArray(Charsets.UTF_8))
    }

    @Synchronized
    private fun secret(context: Context): String {
        cached?.let { return it }
        val file = File(context.noBackupFilesDir, FILE_NAME)
        val existing = runCatching { if (file.isFile) file.readText().trim() else "" }.getOrDefault("")
        val value = if (existing.length >= 32) {
            existing
        } else {
            val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val hex = bytes.joinToString("") { "%02x".format(it) }
            runCatching {
                val tmp = File(file.parentFile, "$FILE_NAME.tmp")
                tmp.writeText(hex)
                if (!tmp.renameTo(file)) {
                    file.writeText(hex)
                    tmp.delete()
                }
            }
            hex
        }
        cached = value
        return value
    }
}
