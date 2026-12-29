package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Note
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AlarmEntity
import com.example.data.CalendarEventEntity
import com.example.data.NoteEntity
import com.example.engine.S40Settings
import com.example.model.S40Key
import com.example.model.S40Screen
import com.example.ui.S40ListRow
import com.example.ui.ensureVisibleItem
import com.example.ui.theme.S40Mono
import com.example.viewmodel.OrganizerUiState
import com.example.viewmodel.S40ViewModel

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
        Triple("Alarm clock", "", Icons.Filled.Alarm) to S40Screen.AlarmClock,
        Triple("Calendar", "", Icons.Filled.CalendarMonth) to S40Screen.CalendarMonth,
        Triple("To-do list", "", Icons.Filled.CheckBox) to S40Screen.ToDoList,
        Triple("Notes", "", Icons.Filled.Note) to S40Screen.NotesList,
        Triple("Calculator", "", Icons.Filled.Calculate) to S40Screen.Calculator,
        Triple("Countdown timer", "", Icons.Filled.Timer) to S40Screen.CountdownTimer,
        Triple("Stopwatch", "", Icons.Filled.Timer) to S40Screen.Stopwatch,
        Triple("Flashlight", if (torchOn) "ON" else "OFF", Icons.Filled.FlashlightOn) to null
    )
    val safeIdx = selectedIndex.coerceIn(0, items.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize().background(settings.theme.screenBg)) {
        itemsIndexed(items) { idx, (meta, screen) ->
            S40ListRow(
                title = meta.first,
                subtitle = "",
                trailing = meta.second,
                selected = idx == safeIdx,
                theme = settings.theme,
                leading = {
                    Icon(meta.third, contentDescription = null, tint = if (idx == safeIdx) Color.White else settings.theme.accent, modifier = Modifier.size(15.dp))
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
    onToggleAlarm: (AlarmEntity) -> Unit,
    onAddAlarm: () -> Unit,
    onTestTrigger: (AlarmEntity) -> Unit
) {
    val visibleAlarms = if (settings.modelProfile.supportsMultipleAlarms) alarms else alarms.take(1)
    val safeIdx = if (visibleAlarms.isEmpty()) 0 else selectedIndex.coerceIn(0, visibleAlarms.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, visibleAlarms.size) { if (visibleAlarms.isNotEmpty()) listState.ensureVisibleItem(safeIdx) }
    Column(modifier = Modifier.fillMaxSize().background(settings.theme.screenBg)) {
        LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
            itemsIndexed(visibleAlarms) { idx, alarm ->
                S40ListRow(
                    title = "${alarm.timeHm} • ${alarm.label}",
                    subtitle = if (alarm.repeatDaily) "Daily • ${alarm.ringtone}" else "Once",
                    trailing = if (alarm.isEnabled) "ON" else "OFF",
                    selected = idx == safeIdx,
                    theme = settings.theme,
                    onClick = { onSelect(idx); onToggleAlarm(alarm) }
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(6.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (settings.modelProfile.supportsMultipleAlarms) {
                SmallChipButton("+ Alarm", settings.theme.accent, Color.White, onAddAlarm)
            }
            visibleAlarms.firstOrNull()?.let { a ->
                SmallChipButton("Test ring", Color(0xFFEF6C00), Color.White) { onTestTrigger(a) }
            }
        }
    }
}

@Composable
fun CalendarMonthScreen(
    events: List<CalendarEventEntity>,
    selectedDay: Int,
    settings: S40Settings,
    onSelectDay: (Int) -> Unit,
    onAddEvent: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(settings.theme.screenBg).padding(5.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Month Grid", fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = settings.theme.textPrimary)
            SmallChipButton("+ Entry", settings.theme.accent, Color.White, onAddEvent)
        }
        Spacer(Modifier.height(4.dp))
        // Compact 7x5 day grid
        for (week in 0..4) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                for (dow in 1..7) {
                    val day = week * 7 + dow
                    if (day <= 31) {
                        val isSel = day == selectedDay
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (isSel) settings.theme.accent else Color.Transparent)
                                .clickable { onSelectDay(day) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$day",
                                fontSize = 8.sp,
                                fontFamily = S40Mono,
                                color = if (isSel) Color.White else settings.theme.textPrimary
                            )
                        }
                    } else {
                        Spacer(Modifier.size(22.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        LazyColumn(modifier = Modifier.weight(1f)) {
            itemsIndexed(events.filter { it.type != "ToDo" }) { _, ev ->
                S40ListRow(
                    title = "${ev.timeHm} ${ev.title}",
                    subtitle = "${ev.dateIso} • ${ev.type}",
                    selected = false,
                    theme = settings.theme,
                    onClick = {}
                )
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
    onToggleDone: (CalendarEventEntity) -> Unit,
    onAddTask: () -> Unit
) {
    val todos = events.filter { it.type == "ToDo" }
    val safeIdx = if (todos.isEmpty()) 0 else selectedIndex.coerceIn(0, todos.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, todos.size) { if (todos.isNotEmpty()) listState.ensureVisibleItem(safeIdx) }
    Column(modifier = Modifier.fillMaxSize().background(settings.theme.screenBg)) {
        LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
            itemsIndexed(todos) { idx, t ->
                S40ListRow(
                    title = (if (t.isDone) "[✓] " else "[ ] ") + t.title,
                    subtitle = t.note,
                    selected = idx == safeIdx,
                    theme = settings.theme,
                    onClick = { onSelect(idx); onToggleDone(t) }
                )
            }
        }
        Box(modifier = Modifier.fillMaxWidth().padding(6.dp), contentAlignment = Alignment.CenterEnd) {
            SmallChipButton("+ Task", settings.theme.accent, Color.White, onAddTask)
        }
    }
}

@Composable
fun NotesListScreen(
    notes: List<NoteEntity>,
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onOpenNote: (NoteEntity) -> Unit,
    onNewNote: () -> Unit
) {
    val safeIdx = if (notes.isEmpty()) 0 else selectedIndex.coerceIn(0, notes.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, notes.size) { if (notes.isNotEmpty()) listState.ensureVisibleItem(safeIdx) }
    Column(modifier = Modifier.fillMaxSize().background(settings.theme.screenBg)) {
        LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
            itemsIndexed(notes) { idx, n ->
                S40ListRow(
                    title = n.title,
                    subtitle = n.body,
                    selected = idx == safeIdx,
                    theme = settings.theme,
                    onClick = { onSelect(idx); onOpenNote(n) }
                )
            }
        }
        Box(modifier = Modifier.fillMaxWidth().padding(6.dp), contentAlignment = Alignment.CenterEnd) {
            SmallChipButton("+ New note", settings.theme.accent, Color.White, onNewNote)
        }
    }
}

@Composable
fun NoteEditScreen(
    existing: NoteEntity?,
    settings: S40Settings,
    onSave: (NoteEntity) -> Unit,
    onDelete: (NoteEntity) -> Unit,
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
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = settings.theme.textPrimary
            )
            Text(
                text = "$inputModeBadge • ${activeState.text.length}",
                fontSize = 10.sp,
                fontFamily = S40Mono,
                color = settings.theme.accent,
                fontWeight = FontWeight.Bold
            )
        }
        com.example.ui.S40TextEditorField(
            state = activeState,
            label = "Note",
            placeholder = "Type note using keypad...",
            theme = settings.theme,
            focused = true,
            singleLine = false,
            fontSize = (13.5f * settings.fontScale).sp,
            highContrastFocus = settings.a11yHighContrastFocus,
            highContrastSelection = settings.a11ySelectionHighlight,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "Options: Copy/Cut/Paste/Select • Left/Right: caret",
            fontSize = 9.5.sp,
            color = settings.theme.textSecondary
        )
    }
}

@Composable
fun CalculatorScreen(
    org: OrganizerUiState,
    settings: S40Settings,
    onCalcKey: (S40Key) -> Unit,
    onOp: (String) -> Unit,
    onEval: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().background(settings.theme.screenBg).padding(6.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFFE3EEF8))
                .border(1.dp, settings.theme.accent.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                .padding(8.dp),
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = if (org.calcPrev != null && org.calcOp != null) "${org.calcPrev} ${org.calcOp}" else "",
                fontSize = 8.sp,
                fontFamily = S40Mono,
                color = Color(0xFF456789)
            )
            Text(
                text = org.calcDisplay,
                fontSize = 20.sp,
                fontFamily = S40Mono,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0A1D33),
                textAlign = TextAlign.End
            )
        }
        // Operator strip
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            SmallChipButton("+", settings.theme.accent, Color.White) { onOp("+") }
            SmallChipButton("-", settings.theme.accent, Color.White) { onOp("-") }
            SmallChipButton("×", settings.theme.accent, Color.White) { onOp("×") }
            SmallChipButton("÷", settings.theme.accent, Color.White) { onOp("÷") }
            SmallChipButton("=", Color(0xFF28B84C), Color.White, onEval)
        }
    }
}

@Composable
fun CountdownTimerScreen(
    org: OrganizerUiState,
    settings: S40Settings,
    onToggle: () -> Unit,
    onSetPreset: (Int) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().background(settings.theme.screenBg).padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        Text("Countdown Timer", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = settings.theme.textPrimary)
        Text(
            text = S40ViewModel.formatDuration(org.timerSecondsLeft),
            fontFamily = S40Mono,
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp,
            color = if (org.timerRunning) settings.theme.accent else settings.theme.textPrimary
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallChipButton("30s", settings.theme.textSecondary, Color.White) { onSetPreset(30) }
            SmallChipButton("1m", settings.theme.textSecondary, Color.White) { onSetPreset(60) }
            SmallChipButton("5m", settings.theme.textSecondary, Color.White) { onSetPreset(300) }
        }
        SmallChipButton(if (org.timerRunning) "Pause" else "Start", settings.theme.accent, Color.White, onToggle)
    }
}

@Composable
fun StopwatchScreen(
    org: OrganizerUiState,
    settings: S40Settings,
    onToggle: () -> Unit,
    onLap: () -> Unit,
    onReset: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().background(settings.theme.screenBg).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = S40ViewModel.formatStopwatch(org.swMillis),
            fontFamily = S40Mono,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            color = if (org.swRunning) settings.theme.accent else settings.theme.textPrimary
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallChipButton(if (org.swRunning) "Pause" else "Start", settings.theme.accent, Color.White, onToggle)
            SmallChipButton("Lap", Color(0xFF28B84C), Color.White, onLap)
            SmallChipButton("Reset", Color(0xFFD32F2F), Color.White, onReset)
        }
        Spacer(Modifier.height(6.dp))
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            itemsIndexed(org.swLaps) { idx, lap ->
                Text(
                    "Lap ${org.swLaps.size - idx}: ${S40ViewModel.formatStopwatch(lap)}",
                    fontSize = 9.sp,
                    fontFamily = S40Mono,
                    color = settings.theme.textSecondary,
                    modifier = Modifier.padding(vertical = 1.dp)
                )
            }
        }
    }
}
