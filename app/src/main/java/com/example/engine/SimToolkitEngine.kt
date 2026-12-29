package com.example.engine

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
    TOGGLE_CELL_INFO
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
        val code = raw.trim().replace(" ", "")
        if (code == "*#06#") return GsmMmiCommand.ShowImei
        if (code == "*#21#") return GsmMmiCommand.QueryDivertAll
        if (code == "##21#") return GsmMmiCommand.CancelDivertAll
        if (code == "##002#") return GsmMmiCommand.CancelAllDiverts
        if (code == "*#33#") return GsmMmiCommand.QueryCallBarring

        if (code.startsWith("**05*") && code.endsWith("#")) {
            val parts = code.removePrefix("**05*").removeSuffix("#").split("*")
            if (parts.size == 3) {
                return GsmMmiCommand.UnblockPinWithPuk(parts[0], parts[1], parts[2])
            }
        }
        if (code.startsWith("**04*") && code.endsWith("#")) {
            val parts = code.removePrefix("**04*").removeSuffix("#").split("*")
            if (parts.size == 3) {
                return GsmMmiCommand.ChangePin(parts[0], parts[1], parts[2])
            }
        }
        if (code.startsWith("**21*") && code.endsWith("#")) {
            val target = code.removePrefix("**21*").removeSuffix("#").trim()
            if (target.isNotEmpty()) {
                return GsmMmiCommand.ActivateDivertAll(target)
            }
        }
        if ((code.startsWith("*") || code.startsWith("#")) && code.endsWith("#") && code.length in 3..24) {
            return GsmMmiCommand.UssdServiceCode(code)
        }
        return null
    }

    fun buildStkRootMenu(settings: S40Settings, simInfo: DeviceSimInfo): List<SimToolkitItem> {
        val opName = simInfo.operatorLabel.ifBlank { settings.operatorName.ifBlank { "Carrier" } }
        return listOf(
            SimToolkitItem(
                id = "stk_account",
                title = "$opName Info & Alerts",
                subtitle = "Balance, data & SIM alerts",
                trailing = ">",
                action = SimToolkitAction.OPEN_SUBMENU,
                children = listOf(
                    SimToolkitItem(
                        id = "stk_balance_ussd",
                        title = "Main balance check",
                        subtitle = "Run *121# USSD query",
                        trailing = "*121#",
                        action = SimToolkitAction.SHOW_INFO,
                        payload = "$opName USSD (*121#)\nSIM: ${settings.sim1Name}\nStatus: Active SIM ready\nSMS centre: ${settings.smsCenter}"
                    ),
                    SimToolkitItem(
                        id = "stk_data_info",
                        title = "Packet data & APN",
                        subtitle = settings.configApn,
                        trailing = "${settings.packetDataKb} KB",
                        action = SimToolkitAction.SHOW_INFO,
                        payload = "APN: ${settings.configApn}\nMobile data: ${if (settings.mobileDataEnabled) "On" else "Off"}\nSession data: ${settings.packetDataKb} KB"
                    ),
                    SimToolkitItem(
                        id = "stk_cell_info",
                        title = "Cell info display",
                        subtitle = "Network broadcast status",
                        trailing = if (settings.flightMode) "Off" else "Ready",
                        action = SimToolkitAction.TOGGLE_CELL_INFO
                    )
                )
            ),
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
            ),
            SimToolkitItem(
                id = "stk_call_divert",
                title = "Call forwarding",
                subtitle = if (settings.hasAnyCallDivert) "Active" else "Off",
                trailing = ">",
                action = SimToolkitAction.OPEN_CALL_DIVERT
            ),
            SimToolkitItem(
                id = "stk_sim_security",
                title = "SIM PIN & PUK codes",
                subtitle = if (settings.pinRequest) "PIN lock On" else "PIN lock Off",
                trailing = ">",
                action = SimToolkitAction.OPEN_ACCESS_CODES
            ),
            SimToolkitItem(
                id = "stk_sim_card_status",
                title = "SIM card details",
                subtitle = opName,
                trailing = "Info",
                action = SimToolkitAction.SHOW_INFO,
                payload = "Carrier: $opName\nSlot: ${settings.sim1Name} (${settings.dualSimMode})\nPIN attempts left: ${settings.simPinRetriesLeft}/3\nPUK attempts left: ${settings.simPukRetriesLeft}/10\nFixed dialling: ${if (settings.fixedDialling) "On" else "Off"}"
            )
        )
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
