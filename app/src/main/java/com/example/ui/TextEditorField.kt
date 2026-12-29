package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.S40ThemePreset
import com.example.texteditor.TextEditorState
import com.example.ui.theme.S40Mono

/**
 * Reusable S40 keypad-driven text field displaying:
 * - Accurate caret position anywhere inside the text
 * - Clear text-selection highlighting (supports high-contrast accessibility mode)
 * - Selection-mode badge when actively extending/shrinking a selection
 * - Optional mono font (for phone numbers / URLs)
 * - Accessibility semantics describing value, selection, and mode
 */
@Composable
fun S40TextEditorField(
    state: TextEditorState,
    label: String,
    placeholder: String,
    theme: S40ThemePreset,
    focused: Boolean,
    singleLine: Boolean = false,
    mono: Boolean = false,
    fontSize: TextUnit = 13.5.sp,
    highContrastFocus: Boolean = false,
    highContrastSelection: Boolean = false,
    modifier: Modifier = Modifier
) {
    val selBg = if (highContrastSelection) Color(0xFFFFD600) else theme.accent.copy(alpha = 0.34f)
    val selFg = if (highContrastSelection) Color.Black else theme.textPrimary
    val borderColor = when {
        focused && highContrastFocus -> Color(0xFFFFD600)
        focused -> theme.accent
        else -> theme.dividerColor
    }
    val borderWidth = if (focused && highContrastFocus) 2.5.dp else if (focused) 1.5.dp else 0.7.dp

    val displayText: AnnotatedString = if (state.text.isEmpty() && !focused) {
        AnnotatedString(placeholder)
    } else {
        buildAnnotatedString {
            val raw = state.text
            val caret = state.caret.coerceIn(0, raw.length)
            val sStart = state.selectionStart.coerceIn(0, raw.length)
            val sEnd = state.selectionEnd.coerceIn(0, raw.length)

            if (state.hasSelection && focused) {
                if (sStart > 0) append(raw.substring(0, sStart))
                pushStyle(SpanStyle(background = selBg, color = selFg, fontWeight = FontWeight.SemiBold))
                append(raw.substring(sStart, sEnd))
                pop()
                if (sEnd < raw.length) append(raw.substring(sEnd))
            } else if (focused) {
                append(raw.substring(0, caret))
                pushStyle(
                    SpanStyle(
                        color = if (highContrastFocus) Color(0xFFFFD600) else theme.accent,
                        fontWeight = FontWeight.Bold
                    )
                )
                append("▏")
                pop()
                append(raw.substring(caret))
            } else {
                append(raw)
            }
        }
    }

    val desc = buildString {
        append(label)
        append(": ")
        append(state.text.ifEmpty { "empty" })
        if (state.hasSelection) {
            append(". Selected: ")
            append(state.selectedText)
        } else if (state.isSelectionMode) {
            append(". Selection mode active")
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (focused) theme.accent.copy(alpha = 0.09f) else Color.Transparent)
            .border(borderWidth, borderColor, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .semantics { contentDescription = desc }
    ) {
        if (label.isNotEmpty()) {
            val modeTag = when {
                focused && state.hasSelection -> " • SEL(${state.selectedText.length})"
                focused && state.isSelectionMode -> " • SEL"
                else -> ""
            }
            Text(
                text = label + modeTag,
                fontSize = 11.sp,
                fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
                color = if (focused) theme.accent else theme.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (!singleLine) Modifier.verticalScroll(rememberScrollState()) else Modifier)
        ) {
            Text(
                text = displayText,
                fontSize = fontSize,
                fontFamily = if (mono) S40Mono else null,
                color = if (state.text.isEmpty() && !focused) theme.textSecondary.copy(alpha = 0.65f) else theme.textPrimary,
                maxLines = if (singleLine) 1 else Int.MAX_VALUE,
                overflow = if (singleLine) TextOverflow.Ellipsis else TextOverflow.Clip
            )
        }
    }
}
