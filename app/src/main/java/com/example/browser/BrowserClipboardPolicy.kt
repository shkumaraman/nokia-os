package com.example.browser

import android.net.Uri
import com.example.platform.ClipboardResult
import com.example.platform.ClipboardStatus
import com.example.platform.NokiaClipboard
import com.example.platform.NokiaShare
import com.example.platform.ShareResult
import com.example.platform.ShareStatus
import java.util.Locale

/**
 * Security policy enforcing browser clipboard & Web Share rules:
 * - Secure context required (`https://`, `http://localhost`, `http://127.0.0.1`, `http://[::1]`).
 * - User activation required for both clipboard reads/writes and share actions.
 * - Origin read permission is tracked explicitly; native clipboard contents are never
 *   exposed to arbitrary websites without user permission.
 * - Never injects unrestricted @JavascriptInterface bridges.
 */
object BrowserClipboardPolicy {
    private val readGrantedOrigins = mutableSetOf<String>()

    fun extractOrigin(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return ""
        return runCatching {
            val uri = Uri.parse(trimmed)
            val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
            val host = uri.host?.lowercase(Locale.US).orEmpty()
            val port = uri.port
            if (scheme.isEmpty() || host.isEmpty()) return@runCatching ""
            val defaultPort = (scheme == "https" && port == 443) || (scheme == "http" && port == 80)
            if (port > 0 && !defaultPort) "$scheme://$host:$port" else "$scheme://$host"
        }.getOrDefault("")
    }

    fun isSecureContext(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false
        val lower = trimmed.lowercase(Locale.US)
        if (lower.startsWith("https://")) return true
        if (lower.startsWith("http://localhost") ||
            lower.startsWith("http://127.0.0.1") ||
            lower.startsWith("http://[::1]")
        ) {
            return true
        }
        return false
    }

    fun grantReadPermission(pageUrl: String) {
        val origin = extractOrigin(pageUrl)
        if (origin.isNotEmpty()) {
            synchronized(readGrantedOrigins) { readGrantedOrigins.add(origin) }
        }
    }

    fun revokeReadPermission(pageUrl: String) {
        val origin = extractOrigin(pageUrl)
        if (origin.isNotEmpty()) {
            synchronized(readGrantedOrigins) { readGrantedOrigins.remove(origin) }
        }
    }

    fun clearAllPermissions() {
        synchronized(readGrantedOrigins) { readGrantedOrigins.clear() }
    }

    fun hasReadPermission(pageUrl: String): Boolean {
        val origin = extractOrigin(pageUrl)
        return origin.isNotEmpty() && synchronized(readGrantedOrigins) { origin in readGrantedOrigins }
    }

    /**
     * Policy-checked clipboard write for web content (navigator.clipboard.writeText equivalent).
     */
    fun writeTextFromPage(
        pageUrl: String,
        text: String,
        hasUserActivation: Boolean,
        clipboard: NokiaClipboard = NokiaClipboard
    ): ClipboardResult {
        if (!hasUserActivation) {
            return ClipboardResult(ClipboardStatus.DENIED, message = "User interaction required to copy")
        }
        if (!isSecureContext(pageUrl)) {
            return ClipboardResult(ClipboardStatus.DENIED, message = "Clipboard requires HTTPS")
        }
        return clipboard.copyText(text, label = "Browser")
    }

    /**
     * Policy-checked clipboard read for web content (navigator.clipboard.readText equivalent).
     */
    fun readTextForPage(
        pageUrl: String,
        hasUserActivation: Boolean,
        clipboard: NokiaClipboard = NokiaClipboard
    ): ClipboardResult {
        if (!hasUserActivation) {
            return ClipboardResult(ClipboardStatus.DENIED, message = "User interaction required to paste")
        }
        if (!isSecureContext(pageUrl)) {
            return ClipboardResult(ClipboardStatus.DENIED, message = "Clipboard read requires HTTPS")
        }
        if (!hasReadPermission(pageUrl)) {
            return ClipboardResult(ClipboardStatus.DENIED, message = "Clipboard permission not granted")
        }
        return clipboard.readText()
    }

    /**
     * Policy-checked Web Share API action (navigator.share equivalent).
     */
    fun shareFromPage(
        pageUrl: String,
        title: String,
        text: String,
        url: String,
        hasUserActivation: Boolean
    ): ShareResult {
        if (!hasUserActivation) {
            return ShareResult(ShareStatus.ERROR, "User interaction required to share")
        }
        if (!isSecureContext(pageUrl)) {
            return ShareResult(ShareStatus.ERROR, "Sharing requires HTTPS")
        }
        if (url.isNotBlank() && !NokiaClipboard.isSafeUrl(url)) {
            return ShareResult(ShareStatus.INVALID_URL, "Unsupported URL scheme")
        }
        return if (url.isNotBlank()) {
            NokiaShare.shareUrl(url, title = title)
        } else {
            NokiaShare.shareText(text, title = title)
        }
    }

    /**
     * Escapes a Kotlin string safely as a JSON string literal for evaluateJavascript.
     */
    fun jsStringLiteral(raw: String): String {
        val sb = StringBuilder(raw.length + 2)
        sb.append('"')
        for (ch in raw) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\u2028' -> sb.append("\\u2028")
                '\u2029' -> sb.append("\\u2029")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append(String.format(Locale.US, "\\u%04x", ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    /**
     * Safe JS snippet to read the active DOM selection text without leaking page secrets.
     */
    const val JS_READ_SELECTION: String =
        "(function(){try{var s=window.getSelection();return s?String(s.toString()||''):'';}catch(e){return '';}})();"

    /**
     * Safe JS snippet to inspect the element under normalized viewport coordinates (x, y).
     */
    fun jsInspectAtNormalized(normX: Float, normY: Float): String {
        val x = normX.coerceIn(0f, 1f)
        val y = normY.coerceIn(0f, 1f)
        return "(function(){try{" +
            "var vw=window.innerWidth||1,vh=window.innerHeight||1;" +
            "var el=document.elementFromPoint(vw*$x,vh*$y);" +
            "if(!el)return JSON.stringify({tag:'',label:'',href:'',editable:false,selection:''});" +
            "var link=el.closest?el.closest('a[href]'):null;" +
            "var target=link||el;" +
            "var tag=(target.tagName||'').toUpperCase();" +
            "var href=link?(link.href||''):'';" +
            "var editable=(tag==='INPUT'||tag==='TEXTAREA'||target.isContentEditable===true);" +
            "var label=(target.innerText||target.value||target.getAttribute('aria-label')||target.title||'').trim().slice(0,80);" +
            "var sel=(window.getSelection&&String(window.getSelection().toString()||''))||'';" +
            "return JSON.stringify({tag:tag,label:label,href:href,editable:editable,selection:sel.slice(0,4000)});" +
            "}catch(e){return '';}})();"
    }

    /**
     * Controlled activation preferring explicit nodeId / href / activeElement before
     * falling back to coordinate hit-testing.
     */
    fun jsActivateNodeFirst(nodeId: Int, href: String, fallbackNormX: Float, fallbackNormY: Float): String {
        val safeHref = jsStringLiteral(href)
        val fx = fallbackNormX.coerceIn(0f, 1f)
        val fy = fallbackNormY.coerceIn(0f, 1f)
        return "(function(){try{" +
            "var target=null;" +
            "if($nodeId>=0){target=document.querySelector('[data-nokia-node-id=\"$nodeId\"]');}" +
            "if(!target&&$safeHref.length>0){" +
            "var links=document.querySelectorAll('a[href]');" +
            "for(var i=0;i<links.length;i++){if(links[i].href===$safeHref){target=links[i];break;}}" +
            "}" +
            "if(!target&&document.activeElement&&document.activeElement!==document.body){target=document.activeElement;}" +
            "if(!target){target=document.elementFromPoint((window.innerWidth||1)*$fx,(window.innerHeight||1)*$fy);}" +
            "if(!target)return 'NONE';" +
            "var tag=(target.tagName||'').toUpperCase();" +
            "if(tag==='INPUT'||tag==='TEXTAREA'||target.isContentEditable===true){" +
            "if(target.scrollIntoView)target.scrollIntoView({block:'center',inline:'nearest'});" +
            "if(target.focus)target.focus();" +
            "if(target.click)target.click();" +
            "return 'EDITABLE';}" +
            "if(target.focus)target.focus();" +
            "if(target.click)target.click();" +
            "return 'CLICKED';" +
            "}catch(e){return 'ERROR';}})();"
    }

    /**
     * Directly focuses and clicks the targeted editable DOM element so the system soft keyboard
     * opens natively into the webpage input (no custom popup dialog).
     */
    fun jsFocusEditableDirect(nodeId: Int, fallbackNormX: Float, fallbackNormY: Float): String {
        val fx = fallbackNormX.coerceIn(0f, 1f)
        val fy = fallbackNormY.coerceIn(0f, 1f)
        return "(function(){try{" +
            "var target=null;" +
            "if($nodeId>=0){target=document.querySelector('[data-nokia-node-id=\"$nodeId\"]');}" +
            "if(!target){target=document.elementFromPoint((window.innerWidth||1)*$fx,(window.innerHeight||1)*$fy);}" +
            "if(!target&&document.activeElement&&document.activeElement!==document.body){target=document.activeElement;}" +
            "if(!target)return 'NONE';" +
            "if(target.scrollIntoView)target.scrollIntoView({block:'center',inline:'nearest'});" +
            "if(target.focus)target.focus();" +
            "if(target.click)target.click();" +
            "return 'FOCUSED';" +
            "}catch(e){return 'ERROR';}})();"
    }

    /**
     * Safe native-triggered paste into the currently focused editable DOM element.
     * Only invoked by explicit user action inside Nokia OS Options menu.
     */
    fun jsPasteIntoFocusedEditable(text: String): String {
        val escaped = jsStringLiteral(text)
        return "(function(){try{" +
            "var el=document.activeElement;" +
            "if(!el)return 'NO_FOCUS';" +
            "var tag=(el.tagName||'').toUpperCase();" +
            "if(tag==='INPUT'||tag==='TEXTAREA'){" +
            "var start=typeof el.selectionStart==='number'?el.selectionStart:el.value.length;" +
            "var end=typeof el.selectionEnd==='number'?el.selectionEnd:el.value.length;" +
            "var val=el.value||'';" +
            "el.value=val.slice(0,start)+$escaped+val.slice(end);" +
            "var caret=start+$escaped.length;" +
            "if(el.setSelectionRange)el.setSelectionRange(caret,caret);" +
            "el.dispatchEvent(new Event('input',{bubbles:true}));" +
            "el.dispatchEvent(new Event('change',{bubbles:true}));" +
            "return 'OK';" +
            "}" +
            "if(el.isContentEditable===true){" +
            "var sel=window.getSelection();" +
            "if(sel&&sel.rangeCount>0){var r=sel.getRangeAt(0);r.deleteContents();var tn=document.createTextNode($escaped);r.insertNode(tn);r.setStartAfter(tn);r.collapse(true);sel.removeAllRanges();sel.addRange(r);}" +
            "else{el.textContent=(el.textContent||'')+$escaped;}" +
            "el.dispatchEvent(new Event('input',{bubbles:true}));" +
            "return 'OK';" +
            "}" +
            "return 'NOT_EDITABLE';" +
            "}catch(e){return 'ERROR';}})();"
    }

    /**
     * Detects active DOM selection and whether the focused element is editable.
     */
    const val JS_QUERY_INTERACTION_STATE: String =
        "(function(){try{" +
            "var sel=window.getSelection?String(window.getSelection().toString()||''):'';" +
            "var el=document.activeElement;" +
            "var tag=el?(el.tagName||'').toUpperCase():'';" +
            "var editable=!!el&&(tag==='INPUT'||tag==='TEXTAREA'||el.isContentEditable===true);" +
            "var link=el&&el.closest?el.closest('a[href]'):null;" +
            "return JSON.stringify({hasSelection:sel.length>0,selection:sel.slice(0,4000),editable:editable,href:link?(link.href||''):''});" +
            "}catch(e){return '';}})();"
}
