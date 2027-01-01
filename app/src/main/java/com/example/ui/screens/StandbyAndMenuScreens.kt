package com.example.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.model.S40Screen
import com.example.model.S40Strings

data class MainMenuItem(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val tint: Color,
    val screen: S40Screen
)

fun buildMainMenuItems(
    str: S40Strings,
    showSimServices: Boolean = false
): List<MainMenuItem> = buildList {
    add(MainMenuItem("messaging", str.messaging, Icons.Filled.Email, Color(0xFFF59E0B), S40Screen.MessagingHome))
    add(MainMenuItem("email", "Mail", Icons.Filled.AlternateEmail, Color(0xFF0284C7), S40Screen.MailHome))
    add(MainMenuItem("contacts", str.contacts, Icons.Filled.Contacts, Color(0xFF3B82F6), S40Screen.ContactsList))
    add(MainMenuItem("log", str.callRegister, Icons.Filled.Call, Color(0xFF22C55E), S40Screen.CallRegisterHome))
    add(MainMenuItem("gallery", str.gallery, Icons.Filled.PhotoLibrary, Color(0xFFEC4899), S40Screen.GalleryHome))
    add(MainMenuItem("files", str.files, Icons.Filled.Folder, Color(0xFF14B8A6), S40Screen.FileManagerHome()))
    add(MainMenuItem("media", str.media, Icons.Filled.PermMedia, Color(0xFFEF4444), S40Screen.MediaHome))
    add(MainMenuItem("organiser", str.organiser, Icons.AutoMirrored.Filled.EventNote, Color(0xFF8B5CF6), S40Screen.OrganiserHome))
    add(MainMenuItem("calendar", "Calendar", Icons.Filled.CalendarMonth, Color(0xFF0EA5E9), S40Screen.CalendarMonth))
    add(MainMenuItem("calculator", "Calculator", Icons.Filled.Calculate, Color(0xFFF97316), S40Screen.Calculator))
    add(MainMenuItem("apps", str.applications, Icons.Filled.Apps, Color(0xFF2563EB), S40Screen.ApplicationsHome))
    add(MainMenuItem("alarms", "Alarm clock", Icons.Filled.Alarm, Color(0xFF6366F1), S40Screen.AlarmClock))
    add(MainMenuItem("camera", str.camera, Icons.Filled.CameraAlt, Color(0xFF64748B), S40Screen.CameraApp))
    add(MainMenuItem("web", str.web, Icons.Filled.Language, Color(0xFF06B6D4), S40Screen.WebHome))
    add(MainMenuItem("settings", str.settings, Icons.Filled.Settings, Color(0xFF78909C), S40Screen.SettingsHome))
    add(MainMenuItem("music", "Music", Icons.Filled.MusicNote, Color(0xFF9333EA), S40Screen.MusicSongs))
    add(MainMenuItem("radio", "Radio", Icons.Filled.Radio, Color(0xFFF59E0B), S40Screen.FmRadio))
    add(MainMenuItem("recorder", "Recorder", Icons.Filled.Mic, Color(0xFFE11D48), S40Screen.VoiceRecorder))
    add(MainMenuItem("notes", "Notes", Icons.Filled.Description, Color(0xFFEAB308), S40Screen.NotesList))
    if (showSimServices) {
        add(MainMenuItem("sim_services", "SIM services", Icons.Filled.SimCard, Color(0xFF10B981), S40Screen.SimServices))
    }
}
