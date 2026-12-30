package com.aihub.proxyapp.ui.webview

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL

object AndroidDownloadHelper {

    data class DownloadOutcome(
        val success: Boolean,
        val message: String,
    )

    private fun isGalleryImage(mimeType: String): Boolean {
        val clean = mimeType.substringBefore(';').trim().lowercase()
        return clean.startsWith("image/") &&
            clean != "image/svg+xml" &&
            clean != "image/x-icon" &&
            clean != "image/vnd.microsoft.icon"
    }

    suspend fun downloadHttpUrl(
        context: Context,
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
        profileName: String? = null,
        httpProxy: Pair<String, Int>? = null,
    ): DownloadOutcome = withContext(Dispatchers.IO) {
        val safeMime = mimeType?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
        val guessedName = sanitizeFilename(URLUtil.guessFileName(url, contentDisposition, safeMime))

        val cookies = resolveProfileCookies(url, profileName)

        var conn: HttpURLConnection? = null
        try {
            val targetUrl = URL(url)
            val connection = if (httpProxy != null) {
                val javaProxy = Proxy(
                    Proxy.Type.HTTP,
                    InetSocketAddress(httpProxy.first, httpProxy.second),
                )
                targetUrl.openConnection(javaProxy) as HttpURLConnection
            } else {
                targetUrl.openConnection() as HttpURLConnection
            }

            conn = connection.apply {
                requestMethod = "GET"
                connectTimeout = 20_000
                readTimeout = 30_000
                if (!userAgent.isNullOrBlank()) {
                    setRequestProperty("User-Agent", userAgent)
                }
                if (!cookies.isNullOrBlank()) {
                    setRequestProperty("Cookie", cookies)
                }
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext DownloadOutcome(false, "Download failed (HTTP $code)")
            }
            val finalMime = conn.contentType?.substringBefore(';')?.trim()?.ifBlank { safeMime } ?: safeMime
            val bytes = conn.inputStream.use { it.readBytes() }
            saveBytes(context, guessedName, finalMime, bytes)
        } catch (t: Throwable) {
            DownloadOutcome(false, "Download error: ${t.message ?: t.javaClass.simpleName}")
        } finally {
            conn?.disconnect()
        }
    }

    private fun resolveProfileCookies(url: String, profileName: String?): String? {
        return runCatching {
            if (!profileName.isNullOrBlank() && WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                val profile = ProfileStore.getInstance().getProfile(profileName)
                profile?.cookieManager?.getCookie(url)
            } else {
                CookieManager.getInstance().getCookie(url)
            }
        }.getOrNull()
    }

    suspend fun saveDataUri(
        context: Context,
        dataUri: String,
        suggestedName: String? = null,
    ): DownloadOutcome = withContext(Dispatchers.IO) {
        try {
            val commaIdx = dataUri.indexOf(',')
            if (commaIdx == -1) return@withContext DownloadOutcome(false, "Invalid data URI")
            val meta = dataUri.substring(5, commaIdx)
            val payload = dataUri.substring(commaIdx + 1)
            val mimeType = meta.substringBefore(';').ifBlank { "application/octet-stream" }
            val isBase64 = meta.contains(";base64", ignoreCase = true)
            val bytes = if (isBase64) {
                Base64.decode(payload, Base64.DEFAULT)
            } else {
                payload.toByteArray(Charsets.UTF_8)
            }
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType) ?: "bin"
            val name = sanitizeFilename(
                suggestedName?.takeIf { it.isNotBlank() } ?: "siloai_${System.currentTimeMillis()}.$ext"
            )
            saveBytes(context, name, mimeType, bytes)
        } catch (t: Throwable) {
            DownloadOutcome(false, "Failed to save file: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    fun saveBytes(
        context: Context,
        filename: String,
        mimeType: String,
        bytes: ByteArray,
    ): DownloadOutcome {
        return try {
            val cleanName = sanitizeFilename(filename)
            val toGallery = isGalleryImage(mimeType)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val collection = if (toGallery) {
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                }
                val relDir = if (toGallery) {
                    "${Environment.DIRECTORY_PICTURES}/SiloAI"
                } else {
                    "${Environment.DIRECTORY_DOWNLOADS}/SiloAI"
                }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, cleanName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relDir)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = resolver.insert(collection, values)
                    ?: return DownloadOutcome(false, "Could not create MediaStore entry")

                resolver.openOutputStream(uri)?.use { out: OutputStream ->
                    out.write(bytes)
                    out.flush()
                } ?: return DownloadOutcome(false, "Could not open output stream")

                val doneValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(uri, doneValues, null, null)

                val location = if (toGallery) "Gallery (Pictures/SiloAI)" else "Downloads/SiloAI"
                DownloadOutcome(true, "Saved $cleanName to $location")
            } else {
                val dir = context.getExternalFilesDir(
                    if (toGallery) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_DOWNLOADS
                ) ?: context.filesDir
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, cleanName)
                FileOutputStream(file).use { it.write(bytes) }
                DownloadOutcome(true, "Saved $cleanName to ${file.parentFile?.name ?: "storage"}")
            }
        } catch (t: Throwable) {
            DownloadOutcome(false, "Save failed: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    private fun sanitizeFilename(raw: String): String {
        val cleaned = raw
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
            .trim()
            .take(120)
        return cleaned.ifBlank { "siloai_download_${System.currentTimeMillis()}" }
    }
}
