package com.example.engine

import android.content.Context
import android.telephony.TelephonyManager
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Authentic Android-style Access Point Name (APN) profile containing the standard
 * carrier fields used in Android Settings -> Mobile network -> Access Point Names.
 */
data class ApnProfile(
    val id: String = "apn_${UUID.randomUUID().toString().take(8)}",
    val name: String = "",
    val apn: String = "",
    val proxy: String = "",
    val port: String = "",
    val username: String = "",
    val password: String = "",
    val server: String = "",
    val mmsc: String = "",
    val mmsProxy: String = "",
    val mmsPort: String = "",
    val mcc: String = "",
    val mnc: String = "",
    val authType: String = "Not set",
    val apnType: String = "default,supl",
    val apnProtocol: String = "IPv4/IPv6",
    val apnRoamingProtocol: String = "IPv4/IPv6",
    val bearer: String = "Unspecified",
    val mvnoType: String = "None",
    val mvnoValue: String = "",
    val isDefault: Boolean = false
)

object ApnManager {
    val AUTH_TYPES = listOf("Not set", "None", "PAP", "CHAP", "PAP or CHAP")
    val PROTOCOLS = listOf("IPv4", "IPv6", "IPv4/IPv6")
    val BEARERS = listOf(
        "Unspecified", "LTE", "NR", "HSPAP", "HSDPA", "HSUPA", "UMTS", "EDGE", "GPRS"
    )
    val MVNO_TYPES = listOf("None", "SPN", "IMSI", "GID")

    data class SimPlmn(val mcc: String, val mnc: String, val carrierName: String)

    fun readSimPlmn(context: Context): SimPlmn {
        return runCatching {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            val op = tm?.simOperator?.takeIf { it.length >= 5 }
                ?: tm?.networkOperator?.takeIf { it.length >= 5 }
                ?: ""
            val mcc = if (op.length >= 5 && op.all { it.isDigit() }) op.substring(0, 3) else ""
            val mnc = if (op.length >= 5 && op.all { it.isDigit() }) op.substring(3) else ""
            val name = tm?.simOperatorName?.takeIf { it.isNotBlank() }
                ?: tm?.networkOperatorName?.takeIf { it.isNotBlank() }
                ?: ""
            SimPlmn(mcc = mcc, mnc = mnc, carrierName = name.trim())
        }.getOrDefault(SimPlmn("", "", ""))
    }

    /**
     * Returns realistic carrier-default APNs based on the SIM/network MCC+MNC when available,
     * otherwise falls back to standard default internet APN profiles.
     */
    fun detectDefaultApns(context: Context): List<ApnProfile> {
        val plmn = readSimPlmn(context)
        val mcc = plmn.mcc
        val mnc = plmn.mnc
        val carrierLower = plmn.carrierName.lowercase()
        val combined = "$mcc$mnc"

        val primary = when {
            combined.startsWith("4058") || carrierLower.contains("jio") -> ApnProfile(
                id = "default_jio",
                name = "Jio 4G/5G",
                apn = "jionet",
                mcc = mcc.ifBlank { "405" },
                mnc = mnc.ifBlank { "854" },
                apnType = "default,supl,xcap",
                apnProtocol = "IPv4/IPv6",
                apnRoamingProtocol = "IPv4/IPv6",
                bearer = "Unspecified",
                isDefault = true
            )
            combined in setOf("40445", "40410", "40440", "40449", "40490", "40492", "40493", "40494", "40495", "40496", "40497", "40498") ||
                carrierLower.contains("airtel") -> ApnProfile(
                id = "default_airtel",
                name = "Airtel Internet",
                apn = "airtelgprs.com",
                mcc = mcc.ifBlank { "404" },
                mnc = mnc.ifBlank { "45" },
                apnType = "default,supl",
                apnProtocol = "IPv4/IPv6",
                apnRoamingProtocol = "IPv4/IPv6",
                bearer = "Unspecified",
                isDefault = true
            )
            combined in setOf("40420", "40404", "40411", "40413", "40415", "40427", "40443", "40446", "40484", "40486", "40488") ||
                carrierLower.contains("vodafone") || carrierLower.contains("idea") || carrierLower == "vi" -> ApnProfile(
                id = "default_vi",
                name = "Vi Internet",
                apn = "www",
                mcc = mcc.ifBlank { "404" },
                mnc = mnc.ifBlank { "20" },
                apnType = "default,supl",
                apnProtocol = "IPv4/IPv6",
                apnRoamingProtocol = "IPv4/IPv6",
                bearer = "Unspecified",
                isDefault = true
            )
            combined in setOf("40434", "40459", "40458", "40462", "40464", "40466", "40471", "40472", "40473", "40474", "40475", "40476", "40477", "40480", "40481") ||
                carrierLower.contains("bsnl") -> ApnProfile(
                id = "default_bsnl",
                name = "BSNL Net",
                apn = "bsnlnet",
                mcc = mcc.ifBlank { "404" },
                mnc = mnc.ifBlank { "34" },
                apnType = "default,supl",
                apnProtocol = "IPv4/IPv6",
                apnRoamingProtocol = "IPv4",
                bearer = "Unspecified",
                isDefault = true
            )
            combined.startsWith("310260") || carrierLower.contains("t-mobile") -> ApnProfile(
                id = "default_tmobile",
                name = "T-Mobile US",
                apn = "fast.t-mobile.com",
                mmsc = "http://mms.msg.eng.t-mobile.com/mms/wapenc",
                mcc = mcc.ifBlank { "310" },
                mnc = mnc.ifBlank { "260" },
                apnType = "default,supl,mms",
                apnProtocol = "IPv6",
                apnRoamingProtocol = "IPv4",
                bearer = "Unspecified",
                isDefault = true
            )
            combined.startsWith("310410") || carrierLower.contains("at&t") -> ApnProfile(
                id = "default_att",
                name = "AT&T Nextgenphone",
                apn = "nxtgenphone",
                mmsc = "http://mmsc.mobile.att.net",
                mmsProxy = "proxy.mobile.att.net",
                mmsPort = "80",
                mcc = mcc.ifBlank { "310" },
                mnc = mnc.ifBlank { "410" },
                apnType = "default,mms,supl,hipri",
                apnProtocol = "IPv4/IPv6",
                apnRoamingProtocol = "IPv4",
                bearer = "Unspecified",
                isDefault = true
            )
            combined.startsWith("311480") || carrierLower.contains("verizon") -> ApnProfile(
                id = "default_verizon",
                name = "Verizon Internet",
                apn = "vzwinternet",
                mmsc = "http://mms.vtext.com/servlets/mms",
                mcc = mcc.ifBlank { "311" },
                mnc = mnc.ifBlank { "480" },
                apnType = "default,dun,supl,mms",
                apnProtocol = "IPv4/IPv6",
                apnRoamingProtocol = "IPv4/IPv6",
                bearer = "Unspecified",
                isDefault = true
            )
            else -> ApnProfile(
                id = "default_internet",
                name = plmn.carrierName.ifBlank { "Default Internet" },
                apn = "internet",
                mcc = mcc,
                mnc = mnc,
                apnType = "default,supl",
                apnProtocol = "IPv4/IPv6",
                apnRoamingProtocol = "IPv4/IPv6",
                bearer = "Unspecified",
                isDefault = true
            )
        }
        return listOf(primary)
    }

    fun newBlankApn(context: Context): ApnProfile {
        val plmn = readSimPlmn(context)
        return ApnProfile(
            name = "",
            apn = "",
            mcc = plmn.mcc,
            mnc = plmn.mnc,
            authType = "Not set",
            apnType = "default,supl",
            apnProtocol = "IPv4/IPv6",
            apnRoamingProtocol = "IPv4/IPv6",
            bearer = "Unspecified",
            mvnoType = "None",
            isDefault = false
        )
    }

    fun isValidPort(raw: String): Boolean {
        val t = raw.trim()
        if (t.isEmpty()) return true
        val n = t.toIntOrNull() ?: return false
        return n in 1..65535
    }

    fun isValidMcc(raw: String): Boolean {
        val t = raw.trim()
        return t.isEmpty() || (t.length == 3 && t.all { it.isDigit() })
    }

    fun isValidMnc(raw: String): Boolean {
        val t = raw.trim()
        return t.isEmpty() || (t.length in 2..3 && t.all { it.isDigit() })
    }

    fun isValidApnValue(raw: String): Boolean {
        val t = raw.trim()
        if (t.isEmpty() || t.length > 100) return false
        return t.all { it.isLetterOrDigit() || it == '.' || it == '-' || it == '_' }
    }

    fun authTypeForNativeCore(authType: String): String = when (authType) {
        "PAP" -> "PAP"
        "CHAP", "PAP or CHAP" -> "CHAP"
        else -> "None"
    }

    fun editorRows(draft: ApnProfile): List<Pair<String, String>> {
        fun show(v: String): String = v.ifBlank { "Not set" }
        val maskedPass = if (draft.password.isEmpty()) "Not set" else "•".repeat(draft.password.length.coerceAtMost(8))
        return listOf(
            "Name" to show(draft.name),
            "APN" to show(draft.apn),
            "Proxy" to show(draft.proxy),
            "Port" to show(draft.port),
            "Username" to show(draft.username),
            "Password" to maskedPass,
            "Server" to show(draft.server),
            "MMSC" to show(draft.mmsc),
            "MMS proxy" to show(draft.mmsProxy),
            "MMS port" to show(draft.mmsPort),
            "MCC" to show(draft.mcc),
            "MNC" to show(draft.mnc),
            "Auth type" to draft.authType.ifBlank { "Not set" },
            "APN type" to show(draft.apnType),
            "APN protocol" to draft.apnProtocol.ifBlank { "IPv4/IPv6" },
            "Roaming proto" to draft.apnRoamingProtocol.ifBlank { "IPv4/IPv6" },
            "Bearer" to draft.bearer.ifBlank { "Unspecified" },
            "MVNO type" to draft.mvnoType.ifBlank { "None" },
            "MVNO value" to show(draft.mvnoValue)
        )
    }

    fun encodeList(list: List<ApnProfile>): String {
        val arr = JSONArray()
        for (p in list) {
            val o = JSONObject()
            o.put("id", p.id)
            o.put("name", p.name)
            o.put("apn", p.apn)
            o.put("proxy", p.proxy)
            o.put("port", p.port)
            o.put("username", p.username)
            o.put("password", p.password)
            o.put("server", p.server)
            o.put("mmsc", p.mmsc)
            o.put("mmsProxy", p.mmsProxy)
            o.put("mmsPort", p.mmsPort)
            o.put("mcc", p.mcc)
            o.put("mnc", p.mnc)
            o.put("authType", p.authType)
            o.put("apnType", p.apnType)
            o.put("apnProtocol", p.apnProtocol)
            o.put("apnRoamingProtocol", p.apnRoamingProtocol)
            o.put("bearer", p.bearer)
            o.put("mvnoType", p.mvnoType)
            o.put("mvnoValue", p.mvnoValue)
            o.put("isDefault", p.isDefault)
            arr.put(o)
        }
        return arr.toString()
    }

    fun decodeList(json: String): List<ApnProfile> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val apn = o.optString("apn", "").trim()
                    if (apn.isEmpty()) continue
                    add(
                        ApnProfile(
                            id = o.optString("id", "apn_$i").ifBlank { "apn_$i" },
                            name = o.optString("name", apn).ifBlank { apn },
                            apn = apn,
                            proxy = o.optString("proxy", ""),
                            port = o.optString("port", ""),
                            username = o.optString("username", ""),
                            password = o.optString("password", ""),
                            server = o.optString("server", ""),
                            mmsc = o.optString("mmsc", ""),
                            mmsProxy = o.optString("mmsProxy", ""),
                            mmsPort = o.optString("mmsPort", ""),
                            mcc = o.optString("mcc", ""),
                            mnc = o.optString("mnc", ""),
                            authType = o.optString("authType", "Not set").ifBlank { "Not set" },
                            apnType = o.optString("apnType", "default,supl"),
                            apnProtocol = o.optString("apnProtocol", "IPv4/IPv6").ifBlank { "IPv4/IPv6" },
                            apnRoamingProtocol = o.optString("apnRoamingProtocol", "IPv4/IPv6").ifBlank { "IPv4/IPv6" },
                            bearer = o.optString("bearer", "Unspecified").ifBlank { "Unspecified" },
                            mvnoType = o.optString("mvnoType", "None").ifBlank { "None" },
                            mvnoValue = o.optString("mvnoValue", ""),
                            isDefault = o.optBoolean("isDefault", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
