package com.example.platform

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import android.webkit.WebChromeClient
import java.util.Locale

/**
 * Zero-permission Android system file picker categories used across Nokia S40.
 *
 * Play-policy compliant:
 * - Images / Videos / Media use Android Photo Picker (PickVisualMedia)
 * - Documents / Audio / Java apps (.jar/.jad) / All files use SAF OpenDocument
 * - Browser `<input type="file">` uses FileChooserParams.createIntent() / SAF fallback
 */
enum class S40PickKind(val displayLabel: String) {
    ALL("Any file"),
    IMAGE("Image"),
    VIDEO("Video"),
    MEDIA("Photo or video"),
    AUDIO("Audio"),
    JAVA_APP("Java app (.jar / .jad)"),
    DOCUMENT("Document")
}

object S40FilePicker {

    fun mimeTypesFor(kind: S40PickKind): Array<String> = when (kind) {
        S40PickKind.ALL -> arrayOf("*/*")
        S40PickKind.IMAGE -> arrayOf("image/*")
        S40PickKind.VIDEO -> arrayOf("video/*")
        S40PickKind.MEDIA -> arrayOf("image/*", "video/*")
        S40PickKind.AUDIO -> arrayOf("audio/*")
        S40PickKind.JAVA_APP -> arrayOf(
            "application/java-archive",
            "text/vnd.sun.j2me.app-descriptor",
            "application/octet-stream",
            "*/*"
        )
        S40PickKind.DOCUMENT -> arrayOf(
            "application/pdf",
            "text/plain",
            "text/html",
            "text/csv",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/zip"
        )
    }

    /**
     * Resolves WebView `FileChooserParams.acceptTypes` (which can mix MIME types,
     * comma-separated values, and dot extensions like `.jar`, `.pdf`, `.jpg`) into
     * clean Android MIME types. Defaults to wildcard MIME type when empty or unrecognized.
     */
    fun resolveBrowserAcceptTypes(rawAcceptTypes: Array<String>?): Array<String> {
        if (rawAcceptTypes == null || rawAcceptTypes.isEmpty()) return arrayOf("*/*")
        val resolved = linkedSetOf<String>()
        for (entry in rawAcceptTypes) {
            val parts = entry.split(',')
            for (part in parts) {
                val token = part.trim().lowercase(Locale.US)
                if (token.isEmpty()) continue
                when {
                    token == "*/*" -> resolved.add("*/*")
                    token.contains('/') -> resolved.add(token)
                    token.startsWith('.') && token.length > 1 -> {
                        val ext = token.removePrefix(".")
                        val mapped = when (ext) {
                            "jar" -> "application/java-archive"
                            "jad" -> "text/vnd.sun.j2me.app-descriptor"
                            "jpg", "jpeg" -> "image/jpeg"
                            "png" -> "image/png"
                            "gif" -> "image/gif"
                            "webp" -> "image/webp"
                            "mp4" -> "video/mp4"
                            "3gp" -> "video/3gpp"
                            "mp3" -> "audio/mpeg"
                            "wav" -> "audio/wav"
                            "ogg" -> "audio/ogg"
                            "m4a" -> "audio/mp4"
                            "pdf" -> "application/pdf"
                            "txt" -> "text/plain"
                            "zip" -> "application/zip"
                            else -> runCatching {
                                MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                            }.getOrNull()
                        }
                        if (!mapped.isNullOrBlank()) {
                            resolved.add(mapped)
                        } else {
                            resolved.add("*/*")
                        }
                    }
                    else -> resolved.add("*/*")
                }
            }
        }
        return if (resolved.isEmpty()) arrayOf("*/*") else resolved.toTypedArray()
    }

    /**
     * Returns true when every requested MIME type is an image or video type,
     * allowing the zero-permission Android Photo Picker to be used.
     */
    fun shouldUsePhotoPicker(acceptTypes: Array<String>): Boolean {
        val cleaned = acceptTypes.map { it.trim().lowercase(Locale.US) }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return false
        return cleaned.all { it.startsWith("image/") || it.startsWith("video/") }
    }

    /**
     * Builds an Android SAF / system chooser Intent matching WebView `FileChooserParams`.
     */
    fun buildBrowserChooserIntent(params: WebChromeClient.FileChooserParams?): Intent {
        val acceptTypes = resolveBrowserAcceptTypes(params?.acceptTypes)
        val allowMultiple = params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
        val useDefaultSingle = acceptTypes.size == 1 && acceptTypes[0] == "*/*"

        val safIntent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = if (acceptTypes.size == 1) acceptTypes[0] else "*/*"
            if (acceptTypes.size > 1) {
                putExtra(Intent.EXTRA_MIME_TYPES, acceptTypes)
            }
            if (allowMultiple) {
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val platformIntent = runCatching { params?.createIntent() }.getOrNull()
        val chosenBase = if (platformIntent != null && !useDefaultSingle) {
            platformIntent.apply {
                if (allowMultiple) putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            safIntent
        }

        val title = params?.title?.takeIf { it.isNotBlank() }
            ?: if (allowMultiple) "Choose files" else "Choose file"
        return Intent.createChooser(chosenBase, title)
    }

    /**
     * Parses both single-file (`data.data`) and multi-file (`data.clipData`)
     * results from Android file pickers. Returns null on cancellation or failure.
     */
    fun parseFileChooserResult(resultCode: Int, data: Intent?): Array<Uri>? {
        if (resultCode != Activity.RESULT_OK || data == null) return null
        val clip = data.clipData
        if (clip != null && clip.itemCount > 0) {
            val uris = buildList {
                for (i in 0 until clip.itemCount) {
                    val uri = clip.getItemAt(i)?.uri
                    if (uri != null) add(uri)
                }
            }
            if (uris.isNotEmpty()) return uris.toTypedArray()
        }
        val single = data.data
        return if (single != null) arrayOf(single) else null
    }
}
