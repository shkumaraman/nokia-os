package com.example.platform

import android.app.Activity
import android.content.Intent
import android.net.Uri
import java.util.Locale

/**
 * Zero-permission Android system file picker categories used by the thin host.
 *
 * Play-policy compliant:
 * - Images / Videos / Media use Android Photo Picker (PickVisualMedia)
 * - Documents / Audio / Java apps (.jar/.jad) / All files use SAF OpenDocument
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

    fun kindForMimeHint(mimeHint: String): S40PickKind {
        val clean = mimeHint.trim().lowercase(Locale.US)
        return when {
            clean == "image/*" -> S40PickKind.IMAGE
            clean == "video/*" -> S40PickKind.VIDEO
            clean.contains("image") && clean.contains("video") -> S40PickKind.MEDIA
            clean.startsWith("audio/") -> S40PickKind.AUDIO
            clean.contains("java-archive") || clean.contains("jad") || clean.contains(".jar") -> S40PickKind.JAVA_APP
            clean.startsWith("application/pdf") || clean.startsWith("text/") -> S40PickKind.DOCUMENT
            else -> S40PickKind.ALL
        }
    }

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

    fun guessMimeFromName(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "bmp" -> "image/bmp"
            "mp4", "m4v" -> "video/mp4"
            "3gp" -> "video/3gpp"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "ogg" -> "audio/ogg"
            "m4a", "aac" -> "audio/mp4"
            "jar" -> "application/java-archive"
            "jad" -> "text/vnd.sun.j2me.app-descriptor"
            "pdf" -> "application/pdf"
            "txt", "log" -> "text/plain"
            "html", "htm" -> "text/html"
            "csv" -> "text/csv"
            "zip" -> "application/zip"
            else -> "application/octet-stream"
        }
    }

    fun resolveBrowserAcceptTypes(rawAcceptTypes: Array<String>?): Array<String> {
        if (rawAcceptTypes == null || rawAcceptTypes.isEmpty()) return arrayOf("*/*")
        val resolved = linkedSetOf<String>()
        for (entry in rawAcceptTypes) {
            for (part in entry.split(',')) {
                val token = part.trim().lowercase(Locale.US)
                if (token.isEmpty()) continue
                when {
                    token == "*/*" -> resolved.add("*/*")
                    token.contains('/') -> resolved.add(token)
                    token.startsWith('.') && token.length > 1 -> resolved.add(guessMimeFromName("file$token"))
                    else -> resolved.add("*/*")
                }
            }
        }
        return if (resolved.isEmpty()) arrayOf("*/*") else resolved.toTypedArray()
    }

    fun shouldUsePhotoPicker(acceptTypes: Array<String>): Boolean {
        val cleaned = acceptTypes.map { it.trim().lowercase(Locale.US) }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return false
        return cleaned.all { it.startsWith("image/") || it.startsWith("video/") }
    }

    fun buildBrowserChooserIntent(
        rawAcceptTypes: Array<String>? = null,
        allowMultiple: Boolean = false,
        chooserTitle: String? = null
    ): Intent {
        val acceptTypes = resolveBrowserAcceptTypes(rawAcceptTypes)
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
        val title = chooserTitle?.takeIf { it.isNotBlank() }
            ?: if (allowMultiple) "Choose files" else "Choose file"
        return Intent.createChooser(safIntent, title)
    }

    fun parseFileChooserResult(resultCode: Int, data: Intent?): Array<Uri>? {
        if (resultCode != Activity.RESULT_OK || data == null) return null
        val clip = data.clipData
        if (clip != null && clip.itemCount > 0) {
            val uris = buildList {
                for (i in 0 until clip.itemCount) {
                    clip.getItemAt(i)?.uri?.let(::add)
                }
            }
            if (uris.isNotEmpty()) return uris.toTypedArray()
        }
        val single = data.data
        return if (single != null) arrayOf(single) else null
    }
}
