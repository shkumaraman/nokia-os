package com.example.engine

import com.example.data.ContactEntity
import com.example.nativeos.NokiaNativeBridge
import java.text.Normalizer
import java.util.Locale

data class SmsSegmentInfo(
    val parts: Int,
    val remainingInPart: Int,
    val totalChars: Int,
    val septetOrUnitCount: Int,
    val singlePartLimit: Int,
    val multiPartLimit: Int,
    val isUnicode: Boolean
)

/**
 * Classic Nokia Series 40 SMS & MMS encoding, character-support, and size calculator.
 * Encoding, segmentation, MMS sizing, and vCard 2.1 formatting are delegated to the pure C++20
 * Nokia OS core (`NokiaTelephonyService`) via [NokiaNativeBridge].
 * - GSM 7-bit: 160 chars single part, 153 chars/part concatenated (extension chars ^ { } \ [ ~ ] | € cost 2 septets)
 * - UCS-2 Unicode: 70 chars single part, 67 chars/part concatenated
 * - MMS max size cap: 300 KB (authentic S40 OMA MMS 1.2 limit)
 */
object SmsMmsUtils {
    const val MMS_MAX_SIZE_KB = NokiaNativeBridge.MMS_MAX_SIZE_KB
    const val MAX_SMS_CHARS = 918          // 6 concatenated GSM-7 parts (6 * 153)
    const val MAX_SMS_UNICODE_CHARS = 402  // 6 concatenated UCS-2 parts (6 * 67)
    const val MAX_MMS_CHARS = 1000         // Standard Series 40 MMS body limit
    const val MAX_MMS_SUBJECT_CHARS = 64   // Standard Series 40 MMS subject limit
    const val MAX_EMAIL_SUBJECT_CHARS = 100
    const val MAX_EMAIL_BODY_CHARS = 4000
    const val MAX_NOTE_CHARS = 3000        // Classic Nokia Series 40 Notes limit
    const val MAX_NOTE_TITLE_CHARS = 40    // Hidden Note title character limit

    fun maxBodyCharsForType(
        type: String,
        sampleText: String = "",
        characterSupport: String = "Full"
    ): Int = when (type.uppercase(Locale.US)) {
        "EMAIL" -> MAX_EMAIL_BODY_CHARS
        "MMS", "AUDIO" -> MAX_MMS_CHARS
        "NOTE", "NOTES" -> MAX_NOTE_CHARS
        else -> {
            val normalized = applyCharacterSupport(sampleText, characterSupport)
            if (normalized.isNotEmpty() && !isGsm7Text(normalized)) MAX_SMS_UNICODE_CHARS else MAX_SMS_CHARS
        }
    }

    fun maxSubjectCharsForType(type: String): Int = when (type.uppercase(Locale.US)) {
        "EMAIL" -> MAX_EMAIL_SUBJECT_CHARS
        else -> MAX_MMS_SUBJECT_CHARS
    }

    private val GSM_BASIC_SET: Set<Char> = buildSet {
        // ASCII printable 0x20..0x7E excluding extension-only chars
        for (c in ' '..'~') {
            if (c !in setOf('^', '{', '}', '\\', '[', '~', ']', '|', '`')) add(c)
        }
        add('\n')
        add('\r')
        addAll(
            listOf(
                '@', '£', '$', '¥', 'è', 'é', 'ù', 'ì', 'ò', 'Ç', 'Ø', 'ø',
                'Å', 'å', 'Δ', '_', 'Φ', 'Γ', 'Λ', 'Ω', 'Π', 'Ψ', 'Σ', 'Θ',
                'Ξ', 'Æ', 'æ', 'ß', 'É', 'Ä', 'Ö', 'Ñ', 'Ü', '§', '¿', 'ä',
                'ö', 'ñ', 'ü', 'à', '¡'
            )
        )
    }

    private val GSM_EXT_SET = setOf('^', '{', '}', '\\', '[', '~', ']', '|', '€')

    fun isGsm7Text(text: String): Boolean = NokiaNativeBridge.telIsGsm7(text)

    fun applyCharacterSupport(text: String, supportMode: String): String {
        if (!supportMode.equals("Reduced", ignoreCase = true)) return text
        if (isGsm7Text(text)) return text
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFD)
        val out = StringBuilder(text.length)
        for (ch in normalized) {
            if (Character.getType(ch) == Character.NON_SPACING_MARK.toInt()) continue
            when {
                ch in GSM_BASIC_SET || ch in GSM_EXT_SET -> out.append(ch)
                ch == '’' || ch == '‘' -> out.append('\'')
                ch == '“' || ch == '”' -> out.append('"')
                ch == '–' || ch == '—' -> out.append('-')
                ch == '`' -> out.append('\'')
                else -> out.append('?')
            }
        }
        return out.toString()
    }

    fun calculateSmsSegments(rawText: String, characterSupport: String = "Full"): SmsSegmentInfo {
        val text = applyCharacterSupport(rawText, characterSupport)
        val m = NokiaNativeBridge.telSmsSegments(text)
        return SmsSegmentInfo(
            parts = m.parts,
            remainingInPart = m.remainingInPart,
            totalChars = m.totalChars,
            septetOrUnitCount = m.unitCount,
            singlePartLimit = m.singlePartLimit,
            multiPartLimit = m.multiPartLimit,
            isUnicode = m.isUnicode
        )
    }

    fun estimateMmsSizeKb(subject: String, body: String, attachmentSizeKb: Int): Int =
        NokiaNativeBridge.telEstimateMmsKb(subject, body, attachmentSizeKb)

    fun buildVCardPayload(contact: ContactEntity): String =
        NokiaNativeBridge.telBuildVCard(contact.name, contact.phone, contact.phone2, contact.email)

    val MMS_SIZE_PRESETS_KB = listOf(100, 300, 600, 1024)

    fun nextMmsLimitKb(currentKb: Int): Int {
        val idx = MMS_SIZE_PRESETS_KB.indexOf(currentKb)
        return MMS_SIZE_PRESETS_KB[(if (idx >= 0) idx + 1 else 1) % MMS_SIZE_PRESETS_KB.size]
    }

    fun formatMmsLimitLabel(kb: Int): String = if (kb >= 1024) "1 MB" else "$kb KB"

    fun formatSmsCounter(seg: SmsSegmentInfo): String {
        val limit = if (seg.parts <= 1) seg.singlePartLimit else seg.parts * seg.multiPartLimit
        return "${seg.septetOrUnitCount}/$limit (${seg.parts} SMS)"
    }

    fun chargeConfirmMessage(
        type: String,
        recipientCount: Int,
        body: String,
        characterSupport: String = "Full"
    ): String {
        val isMms = type.equals("MMS", true) || type.equals("AUDIO", true)
        return if (isMms) {
            "Send to $recipientCount contacts? $recipientCount MMS will be charged."
        } else {
            val parts = calculateSmsSegments(body, characterSupport).parts.coerceAtLeast(1)
            val totalSms = recipientCount * parts
            "Send to $recipientCount contacts? $totalSms SMS will be charged."
        }
    }

    fun isImageMimeOrName(mimeType: String, fileName: String): Boolean {
        val lowerMime = mimeType.lowercase(Locale.US)
        val lowerName = fileName.lowercase(Locale.US)
        return lowerMime.startsWith("image/") ||
            lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") ||
            lowerName.endsWith(".png") || lowerName.endsWith(".webp") || lowerName.endsWith(".bmp")
    }

    fun isVideoOrAudioMimeOrName(mimeType: String, fileName: String): Boolean {
        val lowerMime = mimeType.lowercase(Locale.US)
        val lowerName = fileName.lowercase(Locale.US)
        return lowerMime.startsWith("video/") || lowerMime.startsWith("audio/") ||
            lowerName.endsWith(".mp4") || lowerName.endsWith(".3gp") || lowerName.endsWith(".mkv") ||
            lowerName.endsWith(".mp3") || lowerName.endsWith(".amr") || lowerName.endsWith(".m4a") ||
            lowerName.endsWith(".wav") || lowerName.endsWith(".ogg")
    }

    /**
     * Non-destructively resizes and JPEG-compresses a local image file to fit inside [maxTargetKb].
     * Returns pair(compressedFile, sizeKb) or null if the file cannot be decoded or shrunk to fit.
     */
    fun compressImageForMms(
        context: android.content.Context,
        sourcePath: String,
        displayName: String,
        maxTargetKb: Int
    ): Pair<java.io.File, Int>? {
        if (maxTargetKb <= 4 || sourcePath.isBlank()) return null
        val src = java.io.File(sourcePath)
        if (!src.exists() || !src.isFile) return null
        return try {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(src.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val outDir = java.io.File(context.cacheDir, "mms_compressed").apply { mkdirs() }
            val baseName = displayName.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "photo" }
            val outFile = java.io.File(outDir, "${baseName}_${System.currentTimeMillis()}.jpg")

            val maxDims = listOf(1024, 800, 640, 480, 320, 240)
            val qualities = listOf(82, 68, 54, 40, 28)
            for (maxDim in maxDims) {
                var sampleSize = 1
                while ((bounds.outWidth / sampleSize) > maxDim * 2 || (bounds.outHeight / sampleSize) > maxDim * 2) {
                    sampleSize *= 2
                }
                val decodeOpts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val decoded = android.graphics.BitmapFactory.decodeFile(src.absolutePath, decodeOpts) ?: continue
                val scale = minOf(1f, maxDim.toFloat() / maxOf(decoded.width, decoded.height).toFloat())
                val scaled = if (scale < 0.99f) {
                    val nw = (decoded.width * scale).toInt().coerceAtLeast(1)
                    val nh = (decoded.height * scale).toInt().coerceAtLeast(1)
                    android.graphics.Bitmap.createScaledBitmap(decoded, nw, nh, true).also {
                        if (it !== decoded) decoded.recycle()
                    }
                } else decoded
                try {
                    for (q in qualities) {
                        java.io.ByteArrayOutputStream().use { baos ->
                            scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, q, baos)
                            val bytes = baos.toByteArray()
                            val kb = ((bytes.size + 1023) / 1024).coerceAtLeast(1)
                            if (kb <= maxTargetKb) {
                                outFile.writeBytes(bytes)
                                return outFile to kb
                            }
                        }
                    }
                } finally {
                    scaled.recycle()
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    fun attachmentLabelForMime(mimeType: String, fileName: String): String {
        val lowerMime = mimeType.lowercase(Locale.US)
        val lowerName = fileName.lowercase(Locale.US)
        return when {
            lowerMime.startsWith("image/") || lowerName.endsWith(".jpg") || lowerName.endsWith(".png") -> "Image"
            lowerMime.startsWith("audio/") || lowerName.endsWith(".amr") || lowerName.endsWith(".mp3") -> "Audio"
            lowerMime.startsWith("video/") || lowerName.endsWith(".3gp") || lowerName.endsWith(".mp4") -> "Video"
            lowerMime.contains("vcard") || lowerName.endsWith(".vcf") -> "Business card"
            else -> "File"
        }
    }
}
