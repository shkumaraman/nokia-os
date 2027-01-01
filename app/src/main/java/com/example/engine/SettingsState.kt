package com.example.engine

import com.example.model.S40BootStyle
import com.example.model.S40Language
import com.example.model.S40ModelProfile
import com.example.model.S40ProfileId
import com.example.model.S40ThemePreset
import com.example.model.S40Wallpaper
import com.example.nativeos.NokiaNativeBridge

data class ProfileConfig(
    val ringtone: String = "Nokia Tune",
    val ringingType: String = "Ringing", // Ringing, Ascending, Ring once, Beep once, Silent
    val ringVolume: Int = 3, // 0..5
    val vibratingAlert: Boolean = true,
    val messageTone: String = "Message 1",
    val keypadToneLevel: Int = 1, // 0..3
    val warningTones: Boolean = true
) {
    companion object {
        val RINGING_TYPES = listOf("Ringing", "Ascending", "Ring once", "Beep once", "Silent")
        val MESSAGE_TONES = listOf("Message 1", "Message 2", "Beep", "Silent")

        fun defaultFor(profile: S40ProfileId): ProfileConfig {
            val native = NokiaNativeBridge.profileDefaultsFor(profile.id)
            return ProfileConfig(
                ringtone = native.ringtone,
                ringingType = native.ringingType,
                ringVolume = native.ringVolume,
                vibratingAlert = native.vibratingAlert,
                messageTone = native.messageTone,
                keypadToneLevel = native.keypadToneLevel,
                warningTones = native.warningTones
            )
        }
    }
}

data class S40Settings(
    val modelProfile: S40ModelProfile = S40ModelProfile.NOKIA_112FE,
    val theme: S40ThemePreset = S40ThemePreset.NOKIA_BLUE,
    val wallpaper: S40Wallpaper = S40Wallpaper.NOKIA_BLUE,
    val customWallpaperPath: String = "",
    val menuLayout: String = "grid", // grid or list
    val activeStandby: Boolean = false,
    val standbyFontColor: String = "white", // white, black, cyan
    val showNavKeyIcons: Boolean = false,
    val screenSaver: String = "Digital clock",
    val alwaysOnDisplay: Boolean = true,
    val powerSaver: Boolean = true,
    val sleepMode: Boolean = false,
    val fontSize: String = "Medium", // Small, Medium, Large
    val displayResProfile: String = "auto", // auto, 128x160, 240x320, 512x640
    val gameScaleMode: String = "adaptive", // adaptive, aspect_fit, integer, stretch
    val time24h: Boolean = false,
    val dateFormat: String = "dd.MM.yyyy",
    val autoTimeUpdate: Boolean = true,
    val timeZone: String = "GMT+00:00",
    val language: S40Language = S40Language.EN,
    val activeProfile: S40ProfileId = S40ProfileId.GENERAL,
    val ringtone: String = "Nokia Tune",
    val messageTone: String = "Message 1",
    val keypadToneLevel: Int = 1, // 0..3
    val warningTones: Boolean = true,
    val vibratingAlert: Boolean = true,
    val hapticFeedback: Boolean = true,
    val ringVolume: Int = 3, // 0..5
    val ringingType: String = "Ringing", // Ringing, Ascending, Ring once, Beep once, Silent
    val profileConfigs: Map<S40ProfileId, ProfileConfig> = S40ProfileId.entries.associateWith { ProfileConfig.defaultFor(it) },
    val leftSoftShortcut: String = "go_to",
    val rightSoftShortcut: String = "contacts",
    val upShortcut: String = "camera",
    val downShortcut: String = "contacts",
    val leftShortcut: String = "create_sms",
    val rightShortcut: String = "calendar",
    val dualSimMode: String = "Dual SIM", // Dual SIM, SIM 1 only, SIM 2 only
    val sim1Name: String = "SIM 1",
    val sim2Name: String = "SIM 2",
    val defaultCallSim: String = "Ask always", // Ask always, SIM 1, SIM 2
    val defaultSmsSim: String = "Ask always",
    val defaultDataSim: String = "SIM 1",
    val displayBrightness: Int = 5, // 1..5
    val backlightTimeoutSec: Int = 30, // 15, 30, 60, 120
    val clockOffsetMinutes: Long = 0L,
    val alarmSnoozeMinutes: Int = 5, // 1, 3, 5, 10, 15, 20, 30
    val batterySaver: Boolean = false,
    val bluetoothOn: Boolean = false,
    val bluetoothVisible: Boolean = true,
    val bluetoothName: String = "Nokia 112FE",
    val wifiHotspotOn: Boolean = false,
    val wifiHotspotSsid: String = "Nokia-112FE",
    val wifiHotspotPassword: String = "11223344",
    val wifiHotspotSecurity: String = "WPA2-PSK",
    val wifiHotspotClients: Int = 0,
    val mobileDataEnabled: Boolean = true,
    val packetDataConn: String = "When needed",
    val usbMode: String = "Ask on connection",
    val flightMode: Boolean = false,
    val autoKeyguard: Boolean = false,
    val securityKeyguard: Boolean = false,
    val welcomeNote: String = "",
    val callDivert: Boolean = false,
    val callWaiting: Boolean = true,
    val anykeyAnswer: Boolean = false,
    val autoRedial: Boolean = true,
    val speedDialing: Boolean = true,
    val voiceClarity: Boolean = true,
    val summaryAfterCall: Boolean = true,
    val callerId: String = "Network default",
    val pinRequest: Boolean = false,
    val simPinCode: String = "1234",
    val simPinRetriesLeft: Int = 3,
    val simPukCode: String = "12345678",
    val simPukBlocked: Boolean = false,
    val simPukRetriesLeft: Int = 10,
    val simPin2Code: String = "1234",
    val simPuk2Code: String = "87654321",
    val securityCode: String = "12345",
    val divertAllCalls: Boolean = false,
    val divertIfBusy: Boolean = false,
    val divertIfNotAnswered: Boolean = false,
    val divertIfOutOfReach: Boolean = false,
    val divertNumber: String = "",
    val callBarring: Boolean = false,
    val callBarringOutgoing: Boolean = false,
    val callBarringInternational: Boolean = false,
    val callBarringIncoming: Boolean = false,
    val fixedDialling: Boolean = false,
    val closedUserGroup: Boolean = false,
    val headsetAutoAnswer: Boolean = false,
    val chargerLightsOn: Boolean = true,
    val loopsetConnected: Boolean = false,
    val configDefaultName: String = "Nokia Personal",
    val configApn: String = "internet",
    val configProxy: String = "",
    val configProxyPort: Int = 0,
    val configApnUser: String = "",
    val configApnAuth: String = "None",
    val configPreferredBrowser: String = "Nokia Chromium",
    val configTlsRequired: Boolean = true,
    val configActive: Boolean = true,
    val configApnsJson: String = "",
    val configActiveApnId: String = "",
    val bootStyle: S40BootStyle = S40BootStyle.CLASSIC_HANDS,
    val bootSoundEnabled: Boolean = true,
    val bootSkipAllowed: Boolean = true,
    val fastBootEnabled: Boolean = false,
    val crashRecoveryEnabled: Boolean = true,
    val smsDeliveryReports: Boolean = true,
    val smsCenter: String = "+358405202000",
    val smsCharacterSupport: String = "Full",
    val mmsRetrievalMode: String = "Always automatic",
    val mmsDeliveryReports: Boolean = true,
    val mmsAllowAnonymous: Boolean = false,
    val mmsMaxSizeKb: Int = 300,
    val smtpSenderEmail: String = "",
    val smtpSenderName: String = "",
    val smtpHost: String = "",
    val smtpPort: Int = 587,
    val smtpSecurity: String = "STARTTLS",
    val smtpUsername: String = "",
    val smtpPassword: String = "",
    val browserHome: String = "https://www.google.com",
    val browserImages: Boolean = true,
    val browserJs: Boolean = true,
    val browserCookiesEnabled: Boolean = true,
    val browserLowRamMode: Boolean = true,
    val browserZoomPercent: Int = 100,
    val browserTextScalePercent: Int = 100,
    val browserSearchEngine: String = "Google",
    val browserFontSize: String = "Small",
    val operatorName: String = "NOKIA",
    val signalBars: Int = 4, // 0..4
    val batteryBars: Int = 4, // 1..4
    val packetDataKb: Int = 0,
    val lastCallDurationSec: Int = 0,
    val totalDialledSec: Int = 0,
    val totalReceivedSec: Int = 0,
    val predictiveText: Boolean = true,
    val a11yHighContrastFocus: Boolean = false,
    val a11ySelectionHighlight: Boolean = false,
    val a11yPointerSpeed: Float = 1.0f,
    val a11yLongPressMs: Long = 420L,
    val a11yKeyRepeatMs: Long = 140L,
    val a11yAnnouncements: Boolean = true,
    val a11yTtsEnabled: Boolean = false,
    val cameraGridEnabled: Boolean = false,
    val locationEnabled: Boolean = false,
    val locationMode: String = "High accuracy",
    val locationServer: String = "supl.nokia.com",
    val emergencyExtremeAlerts: Boolean = true,
    val emergencySevereAlerts: Boolean = true,
    val emergencyAmberAlerts: Boolean = true,
    val emergencyTestAlerts: Boolean = false,
    val emergencyAlertSound: Boolean = true,
    val emergencyAlertVibrate: Boolean = true
) {
    fun profileConfig(profile: S40ProfileId): ProfileConfig =
        profileConfigs[profile] ?: ProfileConfig.defaultFor(profile)

    val activeProfileConfig: ProfileConfig get() = profileConfig(activeProfile)
    val isSilent: Boolean get() = activeProfileConfig.ringingType == "Silent" || activeProfileConfig.ringVolume == 0
    val effectiveVibrate: Boolean get() = activeProfileConfig.vibratingAlert
    val effectiveRingVolume: Int get() = activeProfileConfig.ringVolume
    val effectiveKeypadTone: Int get() = activeProfileConfig.keypadToneLevel
    val effectiveRingtone: String get() = activeProfileConfig.ringtone
    val effectiveMessageTone: String get() = activeProfileConfig.messageTone
    val effectiveRingingType: String get() = activeProfileConfig.ringingType
    val effectiveWarningTones: Boolean get() = activeProfileConfig.warningTones
    val effectiveNowMillis: Long get() = System.currentTimeMillis() + if (autoTimeUpdate) 0L else clockOffsetMinutes * 60_000L
    val hasAnyCallDivert: Boolean
        get() = divertAllCalls || divertIfBusy || divertIfNotAnswered || divertIfOutOfReach
    val hasAnyCallBarring: Boolean
        get() = callBarring || callBarringOutgoing || callBarringInternational || callBarringIncoming
    val fontScale: Float get() = when (fontSize) {
        "Small" -> 0.90f
        "Large" -> 1.14f
        else -> 1.0f
    }
    val wallpaperDisplayLabel: String
        get() = if (customWallpaperPath.isNotBlank()) {
            java.io.File(customWallpaperPath).name.take(18).ifBlank { "Custom photo" }
        } else {
            wallpaper.displayName
        }

    fun formatDateTime(millis: Long, includeYear: Boolean = false): String {
        val tz = runCatching { java.util.TimeZone.getTimeZone(timeZone) }.getOrNull() ?: java.util.TimeZone.getDefault()
        val timePattern = if (time24h) "HH:mm" else "h:mm a"
        val pattern = if (includeYear) "dd MMM yyyy, $timePattern" else "dd/MM $timePattern"
        return java.text.SimpleDateFormat(pattern, java.util.Locale.US).apply {
            timeZone = tz
        }.format(java.util.Date(millis))
    }

    fun formatShortDateTime(millis: Long, withYear: Boolean = true): String {
        val tz = runCatching { java.util.TimeZone.getTimeZone(timeZone) }.getOrNull() ?: java.util.TimeZone.getDefault()
        val timePattern = if (time24h) "HH:mm" else "h:mm a"
        val pattern = if (withYear) "$dateFormat $timePattern" else "dd/MM $timePattern"
        return runCatching {
            java.text.SimpleDateFormat(pattern, java.util.Locale.US).apply {
                timeZone = tz
            }.format(java.util.Date(millis))
        }.getOrElse {
            java.text.SimpleDateFormat(if (withYear) "dd.MM.yyyy $timePattern" else "dd/MM $timePattern", java.util.Locale.US).apply {
                timeZone = tz
            }.format(java.util.Date(millis))
        }
    }

    fun formatBacklightTimeout(): String = Companion.formatBacklightTimeout(backlightTimeoutSec)

    companion object {
        val ALARM_SNOOZE_CHOICES = listOf(1, 3, 5, 10, 15, 20, 30)

        fun formatBacklightTimeout(sec: Int): String = when (sec) {
            15 -> "15 sec"
            30 -> "30 sec"
            60 -> "1 min"
            120 -> "2 min"
            300 -> "5 min"
            else -> if (sec >= 60 && sec % 60 == 0) "${sec / 60} min" else "${sec} sec"
        }

        fun fromMap(map: Map<String, String>): S40Settings {
            val model = S40ModelProfile.NOKIA_112FE
            val hotspotOn = (map["wifi_hotspot_on"] ?: "false").toBoolean()
            val baseRingtone = map["ringtone"] ?: "Nokia Tune"
            val baseMsgTone = map["message_tone"] ?: "Message 1"
            val baseKeypad = map["keypad_tone_level"]?.toIntOrNull() ?: 1
            val baseWarn = (map["warning_tones"] ?: "true").toBoolean()
            val baseVib = (map["vibrating_alert"] ?: "true").toBoolean()
            val baseVol = map["ring_volume"]?.toIntOrNull() ?: 3
            val baseType = map["ringing_type"] ?: "Ringing"

            val configs = S40ProfileId.entries.associateWith { prof ->
                val def = ProfileConfig.defaultFor(prof)
                val p = "prof_${prof.id}_"
                if (prof == S40ProfileId.GENERAL) {
                    ProfileConfig(
                        ringtone = map["${p}ringtone"] ?: baseRingtone,
                        ringingType = map["${p}ringing_type"] ?: baseType,
                        ringVolume = (map["${p}volume"]?.toIntOrNull() ?: baseVol).coerceIn(0, 5),
                        vibratingAlert = (map["${p}vibrate"] ?: baseVib.toString()).toBoolean(),
                        messageTone = map["${p}msg_tone"] ?: baseMsgTone,
                        keypadToneLevel = (map["${p}keypad"]?.toIntOrNull() ?: baseKeypad).coerceIn(0, 3),
                        warningTones = (map["${p}warning"] ?: baseWarn.toString()).toBoolean()
                    )
                } else {
                    ProfileConfig(
                        ringtone = map["${p}ringtone"] ?: def.ringtone,
                        ringingType = map["${p}ringing_type"] ?: def.ringingType,
                        ringVolume = (map["${p}volume"]?.toIntOrNull() ?: def.ringVolume).coerceIn(0, 5),
                        vibratingAlert = (map["${p}vibrate"] ?: def.vibratingAlert.toString()).toBoolean(),
                        messageTone = map["${p}msg_tone"] ?: def.messageTone,
                        keypadToneLevel = (map["${p}keypad"]?.toIntOrNull() ?: def.keypadToneLevel).coerceIn(0, 3),
                        warningTones = (map["${p}warning"] ?: def.warningTones.toString()).toBoolean()
                    )
                }
            }

            return S40Settings(
                modelProfile = model,
                theme = S40ThemePreset.fromId(map["theme"] ?: model.defaultThemeId),
                wallpaper = S40Wallpaper.fromId(map["wallpaper"] ?: model.defaultWallpaperId),
                customWallpaperPath = map["custom_wallpaper_path"] ?: "",
                menuLayout = map["menu_layout"] ?: "grid",
                activeStandby = (map["active_standby"] ?: model.hasActiveStandbyDefault.toString()).toBoolean(),
                standbyFontColor = map["standby_font_color"] ?: "white",
                showNavKeyIcons = (map["show_nav_icons"] ?: "false").toBoolean(),
                screenSaver = map["screen_saver"] ?: "Digital clock",
                alwaysOnDisplay = map["always_on_display"]?.toBooleanStrictOrNull()
                    ?: !(map["sleep_mode"] ?: "false").toBoolean(),
                powerSaver = (map["power_saver"] ?: "true").toBoolean(),
                sleepMode = (map["sleep_mode"] ?: "false").toBoolean(),
                fontSize = map["font_size"] ?: "Medium",
                displayResProfile = map["display_res_profile"] ?: "auto",
                gameScaleMode = map["game_scale_mode"] ?: "adaptive",
                time24h = (map["time_24h"] ?: "false").toBoolean(),
                dateFormat = map["date_format"] ?: "dd.MM.yyyy",
                autoTimeUpdate = (map["auto_time_update"] ?: "true").toBoolean(),
                timeZone = map["time_zone"] ?: "GMT+05:30",
                language = S40Language.fromCode(map["language"] ?: "en"),
                activeProfile = S40ProfileId.fromId(map["active_profile"] ?: "general"),
                ringtone = baseRingtone,
                messageTone = baseMsgTone,
                keypadToneLevel = baseKeypad,
                warningTones = baseWarn,
                vibratingAlert = baseVib,
                hapticFeedback = (map["haptic_feedback"] ?: "true").toBoolean(),
                ringVolume = baseVol,
                ringingType = baseType,
                profileConfigs = configs,
                leftSoftShortcut = map["left_soft_shortcut"] ?: "go_to",
                rightSoftShortcut = map["right_soft_shortcut"] ?: "contacts",
                upShortcut = map["up_shortcut"] ?: model.defaultUpShortcut,
                downShortcut = map["down_shortcut"] ?: model.defaultDownShortcut,
                leftShortcut = map["left_shortcut"] ?: model.defaultLeftShortcut,
                rightShortcut = map["right_shortcut"] ?: model.defaultRightShortcut,
                dualSimMode = map["dual_sim_mode"] ?: "Dual SIM",
                sim1Name = map["sim1_name"] ?: "SIM 1",
                sim2Name = map["sim2_name"] ?: "SIM 2",
                defaultCallSim = map["default_call_sim"] ?: "Ask always",
                defaultSmsSim = map["default_sms_sim"] ?: "Ask always",
                defaultDataSim = map["default_data_sim"] ?: "SIM 1",
                displayBrightness = (map["display_brightness"]?.toIntOrNull() ?: 5).coerceIn(1, 5),
                backlightTimeoutSec = map["backlight_timeout_sec"]?.toIntOrNull() ?: 30,
                clockOffsetMinutes = map["clock_offset_min"]?.toLongOrNull() ?: 0L,
                alarmSnoozeMinutes = (map["alarm_snooze_min"]?.toIntOrNull() ?: 5).coerceIn(1, 60),
                batterySaver = (map["battery_saver"] ?: "false").toBoolean(),
                bluetoothOn = (map["bluetooth_on"] ?: "false").toBoolean(),
                bluetoothVisible = (map["bluetooth_visible"] ?: "true").toBoolean(),
                bluetoothName = map["bluetooth_name"] ?: model.displayName,
                wifiHotspotOn = hotspotOn,
                wifiHotspotSsid = map["wifi_hotspot_ssid"] ?: "Nokia-112FE",
                wifiHotspotPassword = map["wifi_hotspot_password"] ?: "11223344",
                wifiHotspotSecurity = map["wifi_hotspot_security"] ?: "WPA2-PSK",
                wifiHotspotClients = if (hotspotOn) (map["wifi_hotspot_clients"]?.toIntOrNull() ?: 1) else 0,
                mobileDataEnabled = (map["mobile_data_enabled"] ?: "true").toBoolean(),
                packetDataConn = map["packet_data_conn"] ?: "When needed",
                usbMode = map["usb_mode"] ?: "Ask on connection",
                flightMode = (map["flight_mode"] ?: "false").toBoolean(),
                autoKeyguard = (map["auto_keyguard"] ?: "false").toBoolean(),
                securityKeyguard = (map["security_keyguard"] ?: "false").toBoolean(),
                welcomeNote = map["welcome_note"] ?: "",
                callDivert = (map["call_divert"] ?: "false").toBoolean(),
                callWaiting = (map["call_waiting"] ?: "true").toBoolean(),
                anykeyAnswer = (map["anykey_answer"] ?: "false").toBoolean(),
                autoRedial = (map["auto_redial"] ?: "true").toBoolean(),
                speedDialing = (map["speed_dialing"] ?: "true").toBoolean(),
                voiceClarity = (map["voice_clarity"] ?: "true").toBoolean(),
                summaryAfterCall = (map["summary_after_call"] ?: "true").toBoolean(),
                callerId = map["caller_id"] ?: "Network default",
                pinRequest = (map["pin_request"] ?: "false").toBoolean(),
                simPinCode = map["sim_pin_code"] ?: "1234",
                simPinRetriesLeft = (map["sim_pin_retries"]?.toIntOrNull() ?: 3).coerceIn(0, 3),
                simPukCode = map["sim_puk_code"] ?: "12345678",
                simPukBlocked = (map["sim_puk_blocked"] ?: "false").toBoolean(),
                simPukRetriesLeft = (map["sim_puk_retries"]?.toIntOrNull() ?: 10).coerceIn(0, 10),
                simPin2Code = map["sim_pin2_code"] ?: "1234",
                simPuk2Code = map["sim_puk2_code"] ?: "87654321",
                securityCode = map["security_code"] ?: "12345",
                divertAllCalls = (map["divert_all_calls"] ?: "false").toBoolean(),
                divertIfBusy = (map["divert_if_busy"] ?: "false").toBoolean(),
                divertIfNotAnswered = (map["divert_if_not_answered"] ?: "false").toBoolean(),
                divertIfOutOfReach = (map["divert_if_out_of_reach"] ?: "false").toBoolean(),
                divertNumber = map["divert_number"] ?: "",
                callBarring = (map["call_barring"] ?: "false").toBoolean(),
                callBarringOutgoing = (map["barring_outgoing"] ?: "false").toBoolean(),
                callBarringInternational = (map["barring_international"] ?: "false").toBoolean(),
                callBarringIncoming = (map["barring_incoming"] ?: "false").toBoolean(),
                fixedDialling = (map["fixed_dialling"] ?: "false").toBoolean(),
                closedUserGroup = (map["closed_user_group"] ?: "false").toBoolean(),
                headsetAutoAnswer = (map["headset_auto_answer"] ?: "false").toBoolean(),
                chargerLightsOn = (map["charger_lights_on"] ?: "true").toBoolean(),
                loopsetConnected = (map["loopset_connected"] ?: "false").toBoolean(),
                configDefaultName = map["config_default_name"] ?: "Nokia Personal",
                configApn = map["config_apn"] ?: "internet",
                configProxy = map["config_proxy"] ?: "",
                configProxyPort = (map["config_proxy_port"]?.toIntOrNull() ?: 0).coerceIn(0, 65535),
                configApnUser = map["config_apn_user"] ?: "",
                configApnAuth = map["config_apn_auth"] ?: "None",
                configPreferredBrowser = map["config_preferred_browser"] ?: "Nokia Chromium",
                configTlsRequired = (map["config_tls_required"] ?: "true").toBoolean(),
                configActive = (map["config_active"] ?: "true").toBoolean(),
                configApnsJson = map["config_apns_json"] ?: "",
                configActiveApnId = map["config_active_apn_id"] ?: "",
                bootStyle = S40BootStyle.fromId(map["boot_style"] ?: "classic_hands"),
                bootSoundEnabled = (map["boot_sound"] ?: "true").toBoolean(),
                bootSkipAllowed = (map["boot_skip"] ?: "true").toBoolean(),
                fastBootEnabled = (map["fast_boot"] ?: "false").toBoolean(),
                crashRecoveryEnabled = (map["crash_recovery"] ?: "true").toBoolean(),
                smsDeliveryReports = (map["sms_delivery_reports"] ?: "true").toBoolean(),
                smsCenter = map["sms_center"] ?: "+358405202000",
                smsCharacterSupport = map["sms_character_support"] ?: "Full",
                mmsRetrievalMode = map["mms_retrieval_mode"] ?: "Always automatic",
                mmsDeliveryReports = (map["mms_delivery_reports"] ?: "true").toBoolean(),
                mmsAllowAnonymous = (map["mms_allow_anonymous"] ?: "false").toBoolean(),
                mmsMaxSizeKb = (map["mms_max_size_kb"]?.toIntOrNull() ?: 300).let {
                    if (it in setOf(100, 300, 600, 1024)) it else 300
                },
                smtpSenderEmail = map["smtp_sender_email"] ?: "",
                smtpSenderName = map["smtp_sender_name"] ?: "",
                smtpHost = map["smtp_host"] ?: "",
                smtpPort = (map["smtp_port"]?.toIntOrNull() ?: 587).coerceIn(1, 65535),
                smtpSecurity = map["smtp_security"] ?: "STARTTLS",
                smtpUsername = map["smtp_username"] ?: "",
                smtpPassword = map["smtp_password"] ?: "",
                browserHome = map["browser_home"] ?: "https://www.google.com",
                browserImages = (map["browser_images"] ?: "true").toBoolean(),
                browserJs = (map["browser_js"] ?: "true").toBoolean(),
                browserCookiesEnabled = (map["browser_cookies"] ?: "true").toBoolean(),
                browserLowRamMode = (map["browser_low_ram"] ?: "true").toBoolean(),
                browserZoomPercent = (map["browser_zoom"]?.toIntOrNull() ?: 100).coerceIn(70, 200),
                browserTextScalePercent = (map["browser_text_scale"]?.toIntOrNull() ?: 100).coerceIn(75, 160),
                browserSearchEngine = map["browser_search_engine"] ?: "Google",
                browserFontSize = map["browser_font_size"] ?: "Small",
                operatorName = map["operator_name"] ?: model.defaultOperator,
                signalBars = map["signal_bars"]?.toIntOrNull() ?: 4,
                batteryBars = map["battery_bars"]?.toIntOrNull() ?: 4,
                packetDataKb = map["packet_data_kb"]?.toIntOrNull() ?: 0,
                lastCallDurationSec = map["last_call_sec"]?.toIntOrNull() ?: 0,
                totalDialledSec = map["total_dialled_sec"]?.toIntOrNull() ?: 0,
                totalReceivedSec = map["total_received_sec"]?.toIntOrNull() ?: 0,
                predictiveText = (map["predictive_text"] ?: "true").toBoolean(),
                a11yHighContrastFocus = (map["a11y_high_contrast_focus"] ?: "false").toBoolean(),
                a11ySelectionHighlight = (map["a11y_selection_highlight"] ?: "false").toBoolean(),
                a11yPointerSpeed = (map["a11y_pointer_speed"]?.toFloatOrNull() ?: 1.0f).coerceIn(0.5f, 3.0f),
                a11yLongPressMs = (map["a11y_long_press_ms"]?.toLongOrNull() ?: 420L).coerceIn(250L, 1000L),
                a11yKeyRepeatMs = (map["a11y_key_repeat_ms"]?.toLongOrNull() ?: 140L).coerceIn(60L, 300L),
                a11yAnnouncements = (map["a11y_announcements"] ?: "true").toBoolean(),
                a11yTtsEnabled = (map["a11y_tts_enabled"] ?: "false").toBoolean(),
                cameraGridEnabled = (map["camera_grid_enabled"] ?: "false").toBoolean(),
                locationEnabled = (map["location_enabled"] ?: "false").toBoolean(),
                locationMode = map["location_mode"] ?: "High accuracy",
                locationServer = map["location_server"] ?: "supl.nokia.com",
                emergencyExtremeAlerts = (map["emergency_extreme_alerts"] ?: "true").toBoolean(),
                emergencySevereAlerts = (map["emergency_severe_alerts"] ?: "true").toBoolean(),
                emergencyAmberAlerts = (map["emergency_amber_alerts"] ?: "true").toBoolean(),
                emergencyTestAlerts = (map["emergency_test_alerts"] ?: "false").toBoolean(),
                emergencyAlertSound = (map["emergency_alert_sound"] ?: "true").toBoolean(),
                emergencyAlertVibrate = (map["emergency_alert_vibrate"] ?: "true").toBoolean()
            )
        }
    }
}
