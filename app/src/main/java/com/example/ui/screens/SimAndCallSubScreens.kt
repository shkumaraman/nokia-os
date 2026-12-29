package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.SimCardAlert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.DeviceSimInfo
import com.example.engine.DeviceSimStatus
import com.example.engine.S40Settings
import com.example.engine.SimToolkitItem
import com.example.ui.S40ListRow
import com.example.ui.ensureVisibleItem
import com.example.ui.theme.S40Mono

@Composable
fun CallDivertSettingsScreen(
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onToggleAllCalls: () -> Unit,
    onToggleIfBusy: () -> Unit,
    onToggleIfNotAnswered: () -> Unit,
    onToggleIfOutOfReach: () -> Unit,
    onEditDivertNumber: () -> Unit,
    onCancelAllDiverts: () -> Unit
) {
    val numLabel = settings.divertNumber.ifBlank { "Not set" }
    val rows = listOf(
        Triple("Divert all voice calls", if (settings.divertAllCalls) "On" else "Off", onToggleAllCalls),
        Triple("Divert if busy", if (settings.divertIfBusy) "On" else "Off", onToggleIfBusy),
        Triple("Divert if not answered", if (settings.divertIfNotAnswered) "On" else "Off", onToggleIfNotAnswered),
        Triple("Divert if out of reach", if (settings.divertIfOutOfReach) "On" else "Off", onToggleIfOutOfReach),
        Triple("Divert to number", numLabel, onEditDivertNumber),
        Triple("Cancel all diverts", "Clear", onCancelAllDiverts)
    )
    val safeIdx = selectedIndex.coerceIn(0, rows.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }

    Column(modifier = Modifier.fillMaxSize().background(settings.theme.screenBg)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(settings.theme.dividerColor.copy(alpha = 0.55f))
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(
                text = if (settings.hasAnyCallDivert) "Call divert active → $numLabel" else "All voice diverts off",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = if (settings.hasAnyCallDivert) settings.theme.accent else settings.theme.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        LazyColumn(state = listState, modifier = Modifier.weight(1f).padding(vertical = 4.dp)) {
            itemsIndexed(rows) { idx, (title, value, action) ->
                S40ListRow(
                    title = title,
                    trailing = value,
                    selected = idx == safeIdx,
                    theme = settings.theme,
                    fontScale = settings.fontScale,
                    onClick = { onSelect(idx); action() }
                )
            }
        }
    }
}

@Composable
fun CallBarringSettingsScreen(
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onToggleOutgoing: () -> Unit,
    onToggleInternational: () -> Unit,
    onToggleIncoming: () -> Unit,
    onCancelAllBarrings: () -> Unit
) {
    val rows = listOf(
        Triple("Outgoing calls", if (settings.callBarring || settings.callBarringOutgoing) "On" else "Off", onToggleOutgoing),
        Triple("International calls", if (settings.callBarringInternational) "On" else "Off", onToggleInternational),
        Triple("Incoming calls", if (settings.callBarringIncoming) "On" else "Off", onToggleIncoming),
        Triple("Cancel all barrings", "Clear", onCancelAllBarrings)
    )
    SimpleSettingsListScreen(rows, settings, selectedIndex, onSelect)
}

@Composable
fun AccessCodesSettingsScreen(
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onChangePin: () -> Unit,
    onChangePin2: () -> Unit,
    onUnblockPinWithPuk: () -> Unit,
    onChangeSecurityCode: () -> Unit
) {
    val rows = listOf(
        Triple("Change PIN code", "${settings.simPinRetriesLeft} tries", onChangePin),
        Triple("Change PIN2 code", "••••", onChangePin2),
        Triple(
            "Unblock PIN (PUK)",
            if (settings.simPukBlocked) "Locked" else "${settings.simPukRetriesLeft} tries",
            onUnblockPinWithPuk
        ),
        Triple("Change security code", "•••••", onChangeSecurityCode)
    )
    SimpleSettingsListScreen(rows, settings, selectedIndex, onSelect)
}

@Composable
fun SimServicesAppScreen(
    settings: S40Settings,
    simInfo: DeviceSimInfo,
    stkTitle: String,
    items: List<SimToolkitItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onActivateItem: (Int) -> Unit
) {
    val theme = settings.theme
    if (settings.flightMode || settings.simPukBlocked || !simInfo.hasReadySim) {
        val statusMsg = when {
            settings.flightMode -> "Turn off Flight mode to access SIM services."
            settings.simPukBlocked || simInfo.status == DeviceSimStatus.PUK_LOCKED -> "SIM blocked. Enter PUK code to unlock SIM."
            simInfo.status == DeviceSimStatus.PIN_LOCKED -> "SIM PIN locked. Unlock SIM first."
            else -> "Insert a SIM card to launch carrier SIM toolkit."
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(theme.screenBg)
                .padding(20.dp)
                .testTag("sim_services_unavailable"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFFD97706).copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.SimCardAlert,
                    contentDescription = "SIM unavailable",
                    tint = Color(0xFFD97706),
                    modifier = Modifier.size(30.dp)
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "SIM services unavailable",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = theme.textPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = statusMsg,
                fontSize = 12.5.sp,
                color = theme.textSecondary,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val safeIdx = if (items.isEmpty()) 0 else selectedIndex.coerceIn(0, items.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, items.size) { if (items.isNotEmpty()) listState.ensureVisibleItem(safeIdx) }
    val opName = simInfo.operatorLabel.ifBlank { settings.operatorName.ifBlank { "Carrier" } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(theme.screenBg)
            .testTag("sim_services_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(theme.dividerColor.copy(alpha = 0.55f))
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.SimCard,
                contentDescription = null,
                tint = theme.accent,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "$opName • $stkTitle",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = theme.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "STK",
                fontFamily = S40Mono,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = theme.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .border(0.8.dp, theme.accent.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            )
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 4.dp)
        ) {
            itemsIndexed(items, key = { _, item -> item.id }) { idx, item ->
                S40ListRow(
                    title = item.title,
                    subtitle = item.subtitle,
                    trailing = item.trailing,
                    selected = idx == safeIdx,
                    theme = theme,
                    fontScale = settings.fontScale,
                    onClick = {
                        onSelect(idx)
                        onActivateItem(idx)
                    }
                )
            }
        }
    }
}
