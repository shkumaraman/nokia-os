package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.S40ThemePreset
import com.example.texteditor.TextEditorState
import com.example.ui.theme.S40Mono
import kotlin.math.roundToInt

/**
 * Draws a crisp zero-width Android-style caret line onto a [Text] composable without
 * inserting a glyph into the string (preventing horizontal spacing shifts to the right).
 */
fun Modifier.s40CaretOverlay(
    textLayout: TextLayoutResult?,
    visible: Boolean,
    caretOffset: Int,
    color: Color
): Modifier = drawWithContent {
    drawContent()
    if (!visible) return@drawWithContent
    val layout = textLayout ?: return@drawWithContent
    val textLen = layout.layoutInput.text.length
    val safeOffset = caretOffset.coerceIn(0, textLen)
    val rect = layout.getCursorRect(safeOffset)
    val strokePx = 1.75.dp.toPx()
    val halfStroke = strokePx * 0.5f
    val maxX = (size.width - halfStroke).coerceAtLeast(halfStroke)
    val cx = rect.left.coerceIn(halfStroke, maxX)
    val insetY = 1.dp.toPx()
    val topY = (rect.top + insetY).coerceAtLeast(0f)
    val botY = (rect.bottom - insetY).coerceAtLeast(topY + 4.dp.toPx())
    drawLine(
        color = color,
        start = Offset(cx, topY),
        end = Offset(cx, botY),
        strokeWidth = strokePx,
        cap = StrokeCap.Round
    )
}

/**
 * Reusable S40 keypad-driven text field displaying:
 * - Zero-width Android-style caret overlay at exact grapheme position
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
    val caretColor = if (highContrastFocus) Color(0xFFFFD600) else theme.accent
    val borderColor = when {
        focused && highContrastFocus -> Color(0xFFFFD600)
        focused -> theme.accent
        else -> theme.dividerColor
    }
    val borderWidth = if (focused && highContrastFocus) 2.5.dp else if (focused) 1.5.dp else 0.7.dp

    val raw = state.text
    val caret = state.caret.coerceIn(0, raw.length)
    val displayText: AnnotatedString = if (raw.isEmpty() && !focused) {
        AnnotatedString(placeholder)
    } else if (state.hasSelection && focused) {
        buildAnnotatedString {
            val sStart = state.selectionStart.coerceIn(0, raw.length)
            val sEnd = state.selectionEnd.coerceIn(0, raw.length)
            if (sStart > 0) append(raw.substring(0, sStart))
            pushStyle(SpanStyle(background = selBg, color = selFg, fontWeight = FontWeight.SemiBold))
            append(raw.substring(sStart, sEnd))
            pop()
            if (sEnd < raw.length) append(raw.substring(sEnd))
        }
    } else {
        AnnotatedString(raw)
    }

    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()
    var viewportWidthPx by remember { mutableIntStateOf(0) }
    var viewportHeightPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(caret, raw, focused, singleLine, textLayout, viewportWidthPx, viewportHeightPx) {
        if (!focused || state.hasSelection) return@LaunchedEffect
        val layout = textLayout ?: return@LaunchedEffect
        val safeOffset = caret.coerceIn(0, layout.layoutInput.text.length)
        val rect = layout.getCursorRect(safeOffset)
        if (singleLine && viewportWidthPx > 0) {
            val margin = 12
            val targetX = rect.left.roundToInt()
            if (targetX < hScroll.value + margin) {
                hScroll.scrollTo((targetX - margin).coerceAtLeast(0))
            } else if (targetX > hScroll.value + viewportWidthPx - margin) {
                hScroll.scrollTo((targetX - viewportWidthPx + margin).coerceAtLeast(0))
            }
        } else if (!singleLine && viewportHeightPx > 0) {
            val top = rect.top.roundToInt()
            val bottom = rect.bottom.roundToInt()
            if (top < vScroll.value) {
                vScroll.scrollTo(top.coerceAtLeast(0))
            } else if (bottom > vScroll.value + viewportHeightPx) {
                vScroll.scrollTo((bottom - viewportHeightPx).coerceAtLeast(0))
            }
        }
    }

    val desc = buildString {
        append(label)
        append(": ")
        append(raw.ifEmpty { "empty" })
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
                .onSizeChanged {
                    viewportWidthPx = it.width
                    viewportHeightPx = it.height
                }
                .then(
                    if (singleLine) Modifier.horizontalScroll(hScroll)
                    else Modifier.verticalScroll(vScroll)
                )
        ) {
            Text(
                text = displayText,
                fontSize = fontSize,
                fontFamily = if (mono) S40Mono else null,
                color = if (raw.isEmpty() && !focused) theme.textSecondary.copy(alpha = 0.65f) else theme.textPrimary,
                softWrap = !singleLine,
                maxLines = if (singleLine) 1 else Int.MAX_VALUE,
                overflow = TextOverflow.Clip,
                onTextLayout = { textLayout = it },
                modifier = Modifier
                    .then(if (singleLine) Modifier else Modifier.fillMaxWidth())
                    .s40CaretOverlay(
                        textLayout = textLayout,
                        visible = focused && !state.hasSelection,
                        caretOffset = caret,
                        color = caretColor
                    )
            )
        }
    }
}
