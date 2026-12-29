package com.example.engine

import com.example.data.ContactEntity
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
 * - GSM 7-bit: 160 chars single part, 153 chars/part concatenated (extension chars ^ { } \ [ ~ ] | € cost 2 septets)
 * - UCS-2 Unicode: 70 chars single part, 67 chars/part concatenated
 * - MMS max size cap: 300 KB (authentic S40 OMA MMS 1.2 limit)
 */
object SmsMmsUtils {
    const val MMS_MAX_SIZE_KB = 300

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

    fun isGsm7Text(text: String): Boolean {
        for (c in text) {
            if (c !in GSM_BASIC_SET && c !in GSM_EXT_SET) return false
        }
        return true
    }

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
        val isGsm = isGsm7Text(text)
        val singleLimit = if (isGsm) 160 else 70
        val multiLimit = if (isGsm) 153 else 67
        val unitCount = if (isGsm) {
            var count = 0
            for (c in text) {
                count += if (c in GSM_EXT_SET) 2 else 1
            }
            count
        } else {
            text.length
        }

        if (unitCount == 0) {
            return SmsSegmentInfo(
                parts = 1,
                remainingInPart = singleLimit,
                totalChars = 0,
                septetOrUnitCount = 0,
                singlePartLimit = singleLimit,
                multiPartLimit = multiLimit,
                isUnicode = !isGsm
            )
        }
        return if (unitCount <= singleLimit) {
            SmsSegmentInfo(
                parts = 1,
                remainingInPart = singleLimit - unitCount,
                totalChars = text.length,
                septetOrUnitCount = unitCount,
                singlePartLimit = singleLimit,
                multiPartLimit = multiLimit,
                isUnicode = !isGsm
            )
        } else {
            val parts = ((unitCount - 1) / multiLimit) + 1
            val remaining = (parts * multiLimit) - unitCount
            SmsSegmentInfo(
                parts = parts,
                remainingInPart = remaining,
                totalChars = text.length,
                septetOrUnitCount = unitCount,
                singlePartLimit = singleLimit,
                multiPartLimit = multiLimit,
                isUnicode = !isGsm
            )
        }
    }

    fun estimateMmsSizeKb(subject: String, body: String, attachmentSizeKb: Int): Int {
        val textBytes = subject.toByteArray(Charsets.UTF_8).size + body.toByteArray(Charsets.UTF_8).size
        val textKb = if (textBytes == 0) 0 else ((textBytes + 512 + 1023) / 1024).coerceAtLeast(1)
        return textKb + attachmentSizeKb.coerceAtLeast(0)
    }

    fun buildVCardPayload(contact: ContactEntity): String = buildString {
        appendLine("BEGIN:VCARD")
        appendLine("VERSION:2.1")
        appendLine("FN:${contact.name}")
        appendLine("TEL;CELL:${contact.phone}")
        if (contact.phone2.isNotBlank()) appendLine("TEL;WORK:${contact.phone2}")
        if (contact.email.isNotBlank()) appendLine("EMAIL:${contact.email}")
        append("END:VCARD")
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
