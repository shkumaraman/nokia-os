package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.automirrored.filled.Note
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AlarmEntity
import com.example.data.CalendarEventEntity
import com.example.data.NoteEntity
import com.example.engine.S40Settings
import com.example.model.S40Screen
import com.example.ui.S40ListRow
import com.example.ui.ensureVisibleItem
import com.example.ui.theme.S40Mono
import com.example.viewmodel.OrganizerUiState
import com.example.viewmodel.S40ViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OrganiserHomeScreen(
    settings: S40Settings,
    selectedIndex: Int,
    torchOn: Boolean = false,
    onSelect: (Int) -> Unit,
    onNavigate: (S40Screen) -> Unit,
    onToggleTorch: () -> Unit = {}
) {
    val items: List<Pair<Triple<String, String, androidx.compose.ui.graphics.vector.ImageVector>, S40Screen?>> = listOf(
        Triple("To-do list", "", Icons.Filled.CheckBox) to S40Screen.ToDoList,
        Triple("Notes", "", Icons.AutoMirrored.Filled.Note) to S40Screen.NotesList,
        Triple("Countdown timer", "", Icons.Filled.HourglassBottom) to S40Screen.CountdownTimer,
        Triple("Stopwatch", "", Icons.Filled.Timer) to S40Screen.Stopwatch,
        Triple("Flashlight", if (torchOn) "ON" else "OFF", Icons.Filled.FlashlightOn) to null
    )
    val safeIdx = selectedIndex.coerceIn(0, items.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .testTag("organiser_home_list")
    ) {
        itemsIndexed(items) { idx, (meta, screen) ->
            S40ListRow(
                title = meta.first,
                subtitle = "",
                trailing = meta.second,
                selected = idx == safeIdx,
                theme = settings.theme,
                fontScale = settings.fontScale,
                leading = {
                    Icon(
                        imageVector = meta.third,
                        contentDescription = null,
                        tint = if (idx == safeIdx) Color.White else settings.theme.accent,
                        modifier = Modifier.size(20.dp)
                    )
                },
                onClick = {
                    onSelect(idx)
                    if (screen != null) onNavigate(screen) else onToggleTorch()
                }
            )
        }
    }
}

@Composable
fun AlarmClockScreen(
    alarms: List<AlarmEntity>,
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onToggleAlarm: (AlarmEntity) -> Unit
) {
    val visibleAlarms = if (settings.modelProfile.supportsMultipleAlarms) alarms else alarms.take(1)
    val safeIdx = if (visibleAlarms.isEmpty()) 0 else selectedIndex.coerceIn(0, visibleAlarms.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, visibleAlarms.size) {
        if (visibleAlarms.isNotEmpty()) listState.ensureVisibleItem(safeIdx)
    }
    if (visibleAlarms.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(settings.theme.screenBg)
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No alarms set",
                fontSize = (13f * settings.fontScale).sp,
                color = settings.theme.textSecondary,
                textAlign = TextAlign.Center
            )
        }
    } else {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .background(settings.theme.screenBg)
        ) {
            itemsIndexed(visibleAlarms) { idx, alarm ->
                S40ListRow(
                    title = "${com.example.viewmodel.S40ViewModel.formatTimeForDisplay(alarm.timeHm, settings.time24h)} • ${alarm.label}",
                    subtitle = if (alarm.repeatDaily) "Daily • ${alarm.ringtone}" else "Once • ${alarm.ringtone}",
                    trailing = if (alarm.isEnabled) "ON" else "OFF",
                    selected = idx == safeIdx,
                    theme = settings.theme,
                    fontScale = settings.fontScale,
                    onClick = { onSelect(idx); onToggleAlarm(alarm) }
                )
            }
        }
    }
}

@Composable
fun CalendarMonthScreen(
    events: List<CalendarEventEntity>,
    year: Int = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR),
    monthZeroIndexed: Int = java.util.Calendar.getInstance().get(java.util.Calendar.MONTH),
    selectedDay: Int,
    selectedEventIndex: Int = 0,
    settings: S40Settings,
    onSelectDay: (Int) -> Unit,
    onShiftMonth: (Int) -> Unit = {},
    onSelectEvent: (Int, CalendarEventEntity) -> Unit = { _, _ -> }
) {
    val monthCal = remember(year, monthZeroIndexed) {
        java.util.Calendar.getInstance().apply {
            clear()
            set(year, monthZeroIndexed.coerceIn(0, 11), 1)
        }
    }
    val daysInMonth = remember(year, monthZeroIndexed) {
        monthCal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
    }
    // Convert Calendar.DAY_OF_WEEK (Sun=1..Sat=7) to Monday-first offset (Mon=0..Sun=6)
    val startOffset = remember(year, monthZeroIndexed) {
        (monthCal.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7
    }
    val totalCells = startOffset + daysInMonth
    val weekCount = ((totalCells + 6) / 7).coerceIn(4, 6)
    val monthPrefix = remember(year, monthZeroIndexed) {
        String.format(Locale.US, "%04d-%02d-", year, monthZeroIndexed.coerceIn(0, 11) + 1)
    }
    val monthLabel = remember(year, monthZeroIndexed) {
        SimpleDateFormat("MMMM yyyy", Locale.US).format(monthCal.time)
    }
    val todayCal = remember { java.util.Calendar.getInstance() }
    val isCurrentMonth = year == todayCal.get(java.util.Calendar.YEAR) &&
        monthZeroIndexed == todayCal.get(java.util.Calendar.MONTH)
    val todayDay = todayCal.get(java.util.Calendar.DAY_OF_MONTH)
    val sundayRed = Color(0xFFD32F2F)

    val calEvents = events.filter { it.type != "ToDo" }
    val eventDays = remember(calEvents, monthPrefix) {
        calEvents
            .filter { it.dateIso.startsWith(monthPrefix) }
            .mapNotNull { ev -> ev.dateIso.takeLast(2).toIntOrNull() }
            .toSet()
    }
    val safeSelectedDay = selectedDay.coerceIn(1, daysInMonth)
    val safeEvIdx = if (calEvents.isEmpty()) 0 else selectedEventIndex.coerceIn(0, calEvents.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeEvIdx, calEvents.size) {
        if (calEvents.isNotEmpty()) listState.ensureVisibleItem(safeEvIdx)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("calendar_month_screen")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { onShiftMonth(-1) }
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                        .testTag("calendar_prev_month")
                ) {
                    Text(
                        text = "‹",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = settings.theme.accent
                    )
                }
                Text(
                    text = monthLabel,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = settings.theme.textPrimary
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { onShiftMonth(1) }
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                        .testTag("calendar_next_month")
                ) {
                    Text(
                        text = "›",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = settings.theme.accent
                    )
                }
            }
            Text(
                text = String.format(Locale.US, "%02d/%02d/%04d", safeSelectedDay, monthZeroIndexed + 1, year),
                fontSize = 10.sp,
                fontFamily = S40Mono,
                fontWeight = FontWeight.Bold,
                color = settings.theme.accent
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEachIndexed { idx, dowLabel ->
                val isSunHeader = idx == 6
                Text(
                    text = dowLabel,
                    fontSize = 10.5.sp,
                    fontFamily = S40Mono,
                    fontWeight = FontWeight.Bold,
                    color = if (isSunHeader) sundayRed else settings.theme.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        val cellHeight = if (weekCount >= 6) 22.dp else 25.dp
        for (week in 0 until weekCount) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (dow in 0..6) {
                    val cellIdx = week * 7 + dow
                    val day = cellIdx - startOffset + 1
                    if (day in 1..daysInMonth) {
                        val isSel = day == safeSelectedDay
                        val isToday = isCurrentMonth && day == todayDay
                        val isSunday = dow == 6
                        val hasEv = day in eventDays
                        val dayColor = when {
                            isSel -> Color.White
                            isSunday -> sundayRed
                            else -> settings.theme.textPrimary
                        }
                        val bgColor = when {
                            isSel && isSunday -> sundayRed
                            isSel -> settings.theme.accent
                            else -> Color.Transparent
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(cellHeight)
                                .clip(RoundedCornerShape(4.dp))
                                .background(bgColor)
                                .then(
                                    if (isToday && !isSel) {
                                        Modifier.border(
                                            1.dp,
                                            if (isSunday) sundayRed else settings.theme.accent,
                                            RoundedCornerShape(4.dp)
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable { onSelectDay(day) }
                                .testTag(if (isSunday) "calendar_sunday_$day" else "calendar_day_$day"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "$day",
                                fontSize = 11.sp,
                                fontFamily = S40Mono,
                                fontWeight = if (isSel || isToday || hasEv || isSunday) FontWeight.Bold else FontWeight.Normal,
                                color = dayColor
                            )
                            if (hasEv) {
                                Box(
                                    modifier = Modifier
                                        .size(3.5.dp)
                                        .clip(CircleShape)
                                        .background(if (isSel) Color.White else if (isSunday) sundayRed else settings.theme.accent)
                                )
                            }
                        }
                    } else {
                        Spacer(Modifier.weight(1f).height(cellHeight))
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.8.dp)
                .background(settings.theme.dividerColor)
        )
        if (calEvents.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No entries",
                    fontSize = (12f * settings.fontScale).sp,
                    color = settings.theme.textSecondary,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                itemsIndexed(calEvents) { idx, ev ->
                    S40ListRow(
                        title = "${ev.timeHm} ${ev.title}",
                        subtitle = "${ev.dateIso} • ${ev.type}${if (ev.isDone) " • Done" else ""}",
                        selected = idx == safeEvIdx,
                        theme = settings.theme,
                        fontScale = settings.fontScale,
                        onClick = { onSelectEvent(idx, ev) }
                    )
                }
            }
        }
    }
}

@Composable
fun ToDoListScreen(
    events: List<CalendarEventEntity>,
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onToggleDone: (CalendarEventEntity) -> Unit
) {
    val todos = events.filter { it.type == "ToDo" }
    val safeIdx = if (todos.isEmpty()) 0 else selectedIndex.coerceIn(0, todos.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, todos.size) { if (todos.isNotEmpty()) listState.ensureVisibleItem(safeIdx) }
    if (todos.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(settings.theme.screenBg)
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No to-do items\nPress Options to add task",
                fontSize = (13f * settings.fontScale).sp,
                color = settings.theme.textSecondary,
                textAlign = TextAlign.Center
            )
        }
    } else {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .background(settings.theme.screenBg)
        ) {
            itemsIndexed(todos) { idx, t ->
                S40ListRow(
                    title = (if (t.isDone) "[✓] " else "[ ] ") + t.title,
                    subtitle = t.note.ifBlank { t.dateIso },
                    selected = idx == safeIdx,
                    theme = settings.theme,
                    fontScale = settings.fontScale,
                    onClick = { onSelect(idx); onToggleDone(t) }
                )
            }
        }
    }
}

@Composable
fun NotesListScreen(
    notes: List<NoteEntity>,
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onOpenNote: (NoteEntity) -> Unit
) {
    val safeIdx = if (notes.isEmpty()) 0 else selectedIndex.coerceIn(0, notes.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, notes.size) { if (notes.isNotEmpty()) listState.ensureVisibleItem(safeIdx) }
    if (notes.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(settings.theme.screenBg)
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No notes\nPress Open or Options to write",
                fontSize = (13f * settings.fontScale).sp,
                color = settings.theme.textSecondary,
                textAlign = TextAlign.Center
            )
        }
    } else {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .background(settings.theme.screenBg)
        ) {
            itemsIndexed(notes) { idx, n ->
                S40ListRow(
                    title = n.title.ifBlank { "Note" },
                    subtitle = n.body,
                    selected = idx == safeIdx,
                    theme = settings.theme,
                    fontScale = settings.fontScale,
                    onClick = { onSelect(idx); onOpenNote(n) }
                )
            }
        }
    }
}

@Composable
fun NoteEditScreen(
    existing: NoteEntity?,
    settings: S40Settings,
    editorState: com.example.texteditor.TextEditorState? = null,
    inputModeBadge: String = "Abc"
) {
    val activeState = editorState ?: com.example.texteditor.TextEditorState(
        text = existing?.body ?: "",
        caret = (existing?.body ?: "").length,
        anchor = (existing?.body ?: "").length
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = existing?.title?.ifBlank { "Note" } ?: "New note",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = settings.theme.textPrimary
            )
            Text(
                text = "$inputModeBadge • ${activeState.text.length}",
                fontSize = 11.sp,
                fontFamily = S40Mono,
                color = settings.theme.accent,
                fontWeight = FontWeight.Bold
            )
        }
        com.example.ui.S40TextEditorField(
            state = activeState,
            label = "Note",
            placeholder = "Write note...",
            theme = settings.theme,
            focused = true,
            singleLine = false,
            fontSize = (13.5f * settings.fontScale).sp,
            highContrastFocus = settings.a11yHighContrastFocus,
            highContrastSelection = settings.a11ySelectionHighlight,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun CalculatorScreen(
    org: OrganizerUiState,
    settings: S40Settings,
    onOperator: (String) -> Unit = {},
    onEquals: () -> Unit = {}
) {
    val exprLine = when {
        org.calcPrev != null && org.calcOp != null ->
            "${S40ViewModel.formatCalcNumber(org.calcPrev)} ${S40ViewModel.calcOpLabel(org.calcOp)}"
        org.calcLastExpr.isNotBlank() -> org.calcLastExpr
        else -> " "
    }
    val displayFontSize = when {
        org.calcDisplay.length > 11 -> 17.sp
        org.calcDisplay.length > 9 -> 20.sp
        org.calcDisplay.length > 7 -> 23.sp
        else -> 26.sp
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(horizontal = 8.dp, vertical = 5.dp)
            .testTag("calculator_screen")
    ) {
        val compact = maxHeight < 210.dp
        val padSize = minOf(maxWidth - 18.dp, maxHeight - (if (compact) 72.dp else 82.dp))
            .coerceIn(90.dp, 128.dp)
        val lcdVerticalPad = if (compact) 5.dp else 7.dp

        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Compact LCD readout
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (settings.theme.isDark) settings.theme.dividerColor.copy(alpha = 0.55f) else settings.theme.dividerColor.copy(alpha = 0.38f))
                    .border(1.dp, settings.theme.accent.copy(alpha = 0.6f), RoundedCornerShape(7.dp))
                    .padding(horizontal = 10.dp, vertical = lcdVerticalPad),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (org.calcMemory != null) {
                        Text(
                            text = "M",
                            fontSize = 9.sp,
                            fontFamily = S40Mono,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier
                                .clip(RoundedCornerShape(3.dp))
                                .background(settings.theme.accent)
                                .padding(horizontal = 4.dp, vertical = 0.5.dp)
                        )
                    } else {
                        Spacer(Modifier.size(1.dp))
                    }
                    Text(
                        text = exprLine,
                        fontSize = 10.5.sp,
                        fontFamily = S40Mono,
                        color = settings.theme.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End
                    )
                }
                Text(
                    text = org.calcDisplay,
                    fontSize = displayFontSize,
                    fontFamily = S40Mono,
                    fontWeight = FontWeight.Bold,
                    color = settings.theme.textPrimary,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Compact theme-matched brushed metallic squircle Navi Ring
            CalcNaviPad(
                activeOp = org.calcOp,
                size = padSize,
                theme = settings.theme,
                hapticEnabled = settings.hapticFeedback,
                onOperator = onOperator,
                onEquals = onEquals
            )

            Text(
                text = "0–9 Digits • * Decimal • # Equals",
                fontSize = 9.5.sp,
                color = settings.theme.textSecondary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CalcNaviPad(
    activeOp: String?,
    size: Dp,
    theme: com.example.model.S40ThemePreset,
    hapticEnabled: Boolean,
    onOperator: (String) -> Unit,
    onEquals: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val outerRadius = (size * 0.25f).coerceIn(20.dp, 30.dp)
    val ringRadius = (size * 0.22f).coerceIn(17.dp, 26.dp)
    val centerRadius = (size * 0.14f).coerceIn(12.dp, 18.dp)
    val symbolSize = (size.value * 0.155f).coerceIn(14f, 19f).sp

    // Recessed well themed to match active OS palette
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(outerRadius))
            .background(theme.statusBarBg)
            .border(1.dp, theme.highlightTop.copy(alpha = 0.45f), RoundedCornerShape(outerRadius))
            .padding(3.dp),
        contentAlignment = Alignment.Center
    ) {
        // Brushed theme-colored metallic squircle ring
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(ringRadius))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            theme.highlightTop.copy(alpha = 0.92f),
                            theme.accent,
                            theme.headerBgBottom,
                            theme.highlightTop
                        )
                    )
                )
                .border(0.8.dp, Color.White.copy(alpha = 0.50f), RoundedCornerShape(ringRadius))
                .padding(1.dp)
        ) {
            // Top: +
            CalcRingZone(
                symbol = "+",
                active = activeOp == "+",
                fontSize = symbolSize,
                hapticEnabled = hapticEnabled,
                tag = "calc_btn_plus",
                onClick = { onOperator("+") },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(0.68f)
                    .fillMaxHeight(0.28f)
            )
            // Bottom: −
            CalcRingZone(
                symbol = "−",
                active = activeOp == "-",
                fontSize = symbolSize,
                hapticEnabled = hapticEnabled,
                tag = "calc_btn_minus",
                onClick = { onOperator("-") },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(0.68f)
                    .fillMaxHeight(0.28f)
            )
            // Left: ÷
            CalcRingZone(
                symbol = "÷",
                active = activeOp == "÷",
                fontSize = symbolSize,
                hapticEnabled = hapticEnabled,
                tag = "calc_btn_div",
                onClick = { onOperator("÷") },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth(0.28f)
                    .fillMaxHeight(0.68f)
            )
            // Right: ×
            CalcRingZone(
                symbol = "×",
                active = activeOp == "×",
                fontSize = symbolSize,
                hapticEnabled = hapticEnabled,
                tag = "calc_btn_mul",
                onClick = { onOperator("×") },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxWidth(0.28f)
                    .fillMaxHeight(0.68f)
            )

            // Center glossy deep-blue rounded-square = key inset inside the ring
            val centerInteraction = remember { MutableInteractionSource() }
            val centerPressed by centerInteraction.collectIsPressedAsState()
            val centerScale by animateFloatAsState(
                targetValue = if (centerPressed) 0.92f else 1f,
                animationSpec = spring(stiffness = 780f),
                label = "calc_eq_scale"
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxSize(0.46f)
                    .scale(centerScale)
                    .clip(RoundedCornerShape(centerRadius))
                    .background(
                        Brush.verticalGradient(
                            colors = if (centerPressed) {
                                listOf(theme.highlightTop, theme.softkeyBgBottom)
                            } else {
                                listOf(theme.headerBgTop, theme.statusBarBg)
                            }
                        )
                    )
                    .border(
                        width = 0.9.dp,
                        color = Color.White.copy(alpha = if (centerPressed) 0.85f else 0.45f),
                        shape = RoundedCornerShape(centerRadius)
                    )
                    .testTag("calc_btn_equals")
                    .clickable(
                        interactionSource = centerInteraction,
                        indication = null
                    ) {
                        if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onEquals()
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "=",
                    fontSize = (size.value * 0.175f).coerceIn(15f, 22f).sp,
                    fontFamily = S40Mono,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun CalcRingZone(
    symbol: String,
    active: Boolean,
    fontSize: androidx.compose.ui.unit.TextUnit,
    hapticEnabled: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val highlight = active || pressed
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (highlight) Color(0xFFE0F2FE).copy(alpha = if (pressed) 0.45f else 0.30f)
                else Color.Transparent
            )
            .testTag(tag)
            .clickable(
                interactionSource = interaction,
                indication = null
            ) {
                if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = symbol,
            fontSize = fontSize,
            fontFamily = S40Mono,
            fontWeight = FontWeight.Bold,
            color = if (highlight) Color(0xFF06162E) else Color.White
        )
    }
}

@Composable
fun CountdownTimerScreen(
    org: OrganizerUiState,
    settings: S40Settings
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(14.dp)
            .testTag("countdown_timer_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Countdown Timer",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = settings.theme.textPrimary
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = S40ViewModel.formatDuration(org.timerSecondsLeft),
            fontFamily = S40Mono,
            fontWeight = FontWeight.Bold,
            fontSize = 34.sp,
            color = if (org.timerRunning) settings.theme.accent else settings.theme.textPrimary
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = if (org.timerRunning) "Running" else "Preset ${S40ViewModel.formatDuration(org.timerInitialSeconds)} • Options",
            fontSize = 11.5.sp,
            color = if (org.timerRunning) settings.theme.accent else settings.theme.textSecondary
        )
    }
}

@Composable
fun StopwatchScreen(
    org: OrganizerUiState,
    settings: S40Settings
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(10.dp)
            .testTag("stopwatch_screen"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(6.dp))
        Text(
            text = S40ViewModel.formatStopwatch(org.swMillis),
            fontFamily = S40Mono,
            fontWeight = FontWeight.Bold,
            fontSize = 30.sp,
            color = if (org.swRunning) settings.theme.accent else settings.theme.textPrimary
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (org.swRunning) "Running • Options for Lap" else "Paused • Options for Lap/Reset",
            fontSize = 11.sp,
            color = settings.theme.textSecondary
        )
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.8.dp)
                .background(settings.theme.dividerColor)
        )
        if (org.swLaps.isEmpty()) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No laps recorded",
                    fontSize = 12.sp,
                    color = settings.theme.textSecondary
                )
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                itemsIndexed(org.swLaps) { idx, lap ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Lap ${org.swLaps.size - idx}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = settings.theme.textSecondary
                        )
                        Text(
                            text = S40ViewModel.formatStopwatch(lap),
                            fontSize = 12.sp,
                            fontFamily = S40Mono,
                            fontWeight = FontWeight.SemiBold,
                            color = settings.theme.textPrimary
                        )
                    }
                }
            }
        }
    }
}
