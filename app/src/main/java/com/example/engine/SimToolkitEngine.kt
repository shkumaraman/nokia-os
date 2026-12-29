package com.example.engine

import com.example.nativeos.NokiaNativeBridge

sealed interface GsmMmiCommand {
    data object ShowImei : GsmMmiCommand
    data class UnblockPinWithPuk(val puk: String, val newPin: String, val confirmPin: String) : GsmMmiCommand
    data class ChangePin(val oldPin: String, val newPin: String, val confirmPin: String) : GsmMmiCommand
    data class ActivateDivertAll(val targetNumber: String) : GsmMmiCommand
    data object QueryDivertAll : GsmMmiCommand
    data object CancelDivertAll : GsmMmiCommand
    data object CancelAllDiverts : GsmMmiCommand
    data object QueryCallBarring : GsmMmiCommand
    data class UssdServiceCode(val code: String) : GsmMmiCommand
}

enum class SimToolkitAction {
    OPEN_SUBMENU,
    SHOW_INFO,
    DIAL_NUMBER,
    OPEN_ACCESS_CODES,
    OPEN_CALL_DIVERT,
    TOGGLE_CELL_INFO,
    LAUNCH_REAL_STK
}

data class SimToolkitItem(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val trailing: String = "",
    val action: SimToolkitAction = SimToolkitAction.SHOW_INFO,
    val payload: String = "",
    val children: List<SimToolkitItem> = emptyList()
)

object SimToolkitEngine {

    fun parseGsmMmiCommand(raw: String): GsmMmiCommand? {
        val parsed = NokiaNativeBridge.telParseMmi(raw)
        return when (parsed.type) {
            NokiaNativeBridge.MmiCommandType.SHOW_IMEI -> GsmMmiCommand.ShowImei
            NokiaNativeBridge.MmiCommandType.QUERY_DIVERT_ALL -> GsmMmiCommand.QueryDivertAll
            NokiaNativeBridge.MmiCommandType.CANCEL_DIVERT_ALL -> GsmMmiCommand.CancelDivertAll
            NokiaNativeBridge.MmiCommandType.CANCEL_ALL_DIVERTS -> GsmMmiCommand.CancelAllDiverts
            NokiaNativeBridge.MmiCommandType.QUERY_CALL_BARRING -> GsmMmiCommand.QueryCallBarring
            NokiaNativeBridge.MmiCommandType.UNBLOCK_PIN_PUK ->
                GsmMmiCommand.UnblockPinWithPuk(parsed.arg1, parsed.arg2, parsed.arg3)
            NokiaNativeBridge.MmiCommandType.CHANGE_PIN ->
                GsmMmiCommand.ChangePin(parsed.arg1, parsed.arg2, parsed.arg3)
            NokiaNativeBridge.MmiCommandType.ACTIVATE_DIVERT_ALL ->
                GsmMmiCommand.ActivateDivertAll(parsed.arg1)
            NokiaNativeBridge.MmiCommandType.USSD_CODE ->
                GsmMmiCommand.UssdServiceCode(parsed.arg1)
            NokiaNativeBridge.MmiCommandType.NONE -> null
        }
    }

    fun buildStkRootMenu(
        settings: S40Settings,
        simInfo: DeviceSimInfo,
        radioState: DeviceRadioState = DeviceRadioState()
    ): List<SimToolkitItem> {
        val opName = simInfo.operatorLabel.ifBlank { "No service" }
        val netLabel = radioState.networkLabel.ifBlank { "None" }
        val signalText = "${radioState.signalBars}/4 bars"
        return buildList {
            if (simInfo.hasStkApp) {
                add(
                    SimToolkitItem(
                        id = "stk_launch_real",
                        title = "Open carrier SIM Toolkit",
                        subtitle = "Open SIM services",
                        trailing = "Open",
                        action = SimToolkitAction.LAUNCH_REAL_STK
                    )
                )
            }
            add(
                SimToolkitItem(
                    id = "stk_account",
                    title = "Network & SIM status",
                    subtitle = "$opName • $signalText",
                    trailing = ">",
                    action = SimToolkitAction.OPEN_SUBMENU,
                    children = listOf(
                        SimToolkitItem(
                            id = "stk_cell_info",
                            title = "Cell info display",
                            subtitle = "Real OS signal & network",
                            trailing = if (settings.flightMode || simInfo.isAirplaneMode) "Off" else netLabel,
                            action = SimToolkitAction.TOGGLE_CELL_INFO
                        ),
                        SimToolkitItem(
                            id = "stk_data_info",
                            title = "Mobile data status",
                            subtitle = if (radioState.hasCellularData) "Connected ($netLabel)" else "Not connected",
                            trailing = if (radioState.hasCellularData) "ON" else "OFF",
                            action = SimToolkitAction.SHOW_INFO,
                            payload = "Operator: $opName\nMobile data: ${if (radioState.hasCellularData) "Connected" else "Disconnected"}\nWi-Fi: ${if (radioState.hasWifi) "Connected" else "Off"}\nNetwork: $netLabel\nSignal: $signalText"
                        )
                    )
                )
            )
            add(
                SimToolkitItem(
                    id = "stk_services",
                    title = "Service numbers",
                    subtitle = "SDN & operator helpline",
                    trailing = ">",
                    action = SimToolkitAction.OPEN_SUBMENU,
                    children = listOf(
                        SimToolkitItem(
                            id = "stk_sdn_care",
                            title = "Customer care",
                            subtitle = "Dial 198",
                            trailing = "Call",
                            action = SimToolkitAction.DIAL_NUMBER,
                            payload = "198"
                        ),
                        SimToolkitItem(
                            id = "stk_sdn_vm",
                            title = "Voice mailbox",
                            subtitle = "Dial 121",
                            trailing = "Call",
                            action = SimToolkitAction.DIAL_NUMBER,
                            payload = "121"
                        ),
                        SimToolkitItem(
                            id = "stk_sdn_sos",
                            title = "Emergency (SOS)",
                            subtitle = "Dial 112",
                            trailing = "Call",
                            action = SimToolkitAction.DIAL_NUMBER,
                            payload = "112"
                        )
                    )
                )
            )
            add(
                SimToolkitItem(
                    id = "stk_call_divert",
                    title = "Call forwarding",
                    subtitle = if (settings.hasAnyCallDivert) "Active" else "Off",
                    trailing = ">",
                    action = SimToolkitAction.OPEN_CALL_DIVERT
                )
            )
            add(
                SimToolkitItem(
                    id = "stk_sim_security",
                    title = "SIM PIN & PUK codes",
                    subtitle = if (settings.pinRequest) "PIN lock On" else "PIN lock Off",
                    trailing = ">",
                    action = SimToolkitAction.OPEN_ACCESS_CODES
                )
            )
            add(
                SimToolkitItem(
                    id = "stk_sim_card_status",
                    title = "SIM card details",
                    subtitle = opName,
                    trailing = "Info",
                    action = SimToolkitAction.SHOW_INFO,
                    payload = "SIM state: ${simInfo.status.name}\nOperator: $opName\nSignal: $signalText\nNetwork: $netLabel\nSystem STK app: ${if (simInfo.hasStkApp) "Installed" else "Not available"}"
                )
            )
        }
    }

    fun resolveStkPath(
        root: List<SimToolkitItem>,
        path: List<String>
    ): Pair<String, List<SimToolkitItem>> {
        var currentList = root
        var currentTitle = "SIM services"
        for (id in path) {
            val found = currentList.firstOrNull { it.id == id } ?: break
            if (found.children.isNotEmpty()) {
                currentTitle = found.title
                currentList = found.children
            }
        }
        return currentTitle to currentList
    }
}
