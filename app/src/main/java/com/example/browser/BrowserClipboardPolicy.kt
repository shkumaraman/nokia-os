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
            "var vw=Math.max(1,window.innerWidth||1),vh=Math.max(1,window.innerHeight||1);" +
            "var px=vw*$x,py=vh*$y;" +
            "var stack=(document.elementsFromPoint?document.elementsFromPoint(px,py):null)||[];" +
            "var el=stack[0]||document.elementFromPoint(px,py);" +
            "if(!el)return JSON.stringify({tag:'',label:'',href:'',editable:false,interactive:false,value:'',selection:'',x:0,y:0,w:0,h:0});" +
            "var edSel='input:not([disabled]):not([readonly]):not([type=\"hidden\"]):not([type=\"button\"]):not([type=\"submit\"]):not([type=\"reset\"]):not([type=\"checkbox\"]):not([type=\"radio\"]):not([type=\"file\"]):not([type=\"image\"]),textarea:not([disabled]):not([readonly]),[contenteditable=\"true\"],[contenteditable=\"\"],[contenteditable=\"plaintext-only\"],[role=\"textbox\"],[role=\"searchbox\"],[role=\"combobox\"]';" +
            "var actionSel='a[href],button,[role=\"button\"],[role=\"link\"],[role=\"menuitem\"],[role=\"tab\"],input[type=\"button\"],input[type=\"submit\"],input[type=\"reset\"],input[type=\"checkbox\"],input[type=\"radio\"]';" +
            "var intSel=actionSel+',input,textarea,select,label,[role=\"switch\"],[role=\"textbox\"],[role=\"searchbox\"],[role=\"combobox\"],[role=\"option\"],[role=\"row\"],[role=\"listbox\"] li,[contenteditable=\"true\"],[contenteditable=\"\"],[contenteditable=\"plaintext-only\"],[data-thread-id],[onclick],[tabindex]:not([tabindex=\"-1\"]),li[data-ved],.sbct';" +
            "var topAction=(el.closest?el.closest(actionSel):null);" +
            "var topEditable=(el.closest?el.closest(edSel):null);" +
            "var editableNode=null,interactive=null,rawCssCursor='';" +
            "if(topAction&&(!topEditable||topEditable.contains(topAction))&&topAction!==topEditable){" +
            "interactive=topAction;" +
            "}else{" +
            "for(var i=0;i<(stack.length||1);i++){" +
            "var probe=stack[i]||el;" +
            "if(!editableNode&&probe.closest){editableNode=probe.closest(edSel);}" +
            "if(!editableNode&&probe.tagName==='LABEL'&&probe.control){editableNode=probe.control;}" +
            "if(!interactive&&probe.closest){interactive=probe.closest(intSel);}" +
            "if(!rawCssCursor&&window.getComputedStyle){var cs=window.getComputedStyle(probe);if(cs&&cs.cursor&&cs.cursor!=='auto'&&cs.cursor!=='default'){rawCssCursor=cs.cursor;}}" +
            "if(editableNode)break;" +
            "}" +
            "}" +
            "var target=editableNode||interactive||el;" +
            "var link=target.tagName==='A'?target:(target.closest?target.closest('a[href]'):null);" +
            "var tag=(target.tagName||'').toUpperCase();" +
            "var href=link?(link.href||''):'';" +
            "var role=(target.getAttribute?((target.getAttribute('role')||'').toLowerCase()):'');" +
            "var inputType=(tag==='INPUT'?(target.type||'text').toLowerCase():'');" +
            "var nonTextInput=(tag==='INPUT'&&(inputType==='button'||inputType==='submit'||inputType==='reset'||inputType==='checkbox'||inputType==='radio'||inputType==='file'||inputType==='image'||inputType==='range'||inputType==='color'||inputType==='hidden'));" +
            "var ceAttr=target.getAttribute?target.getAttribute('contenteditable'):null;" +
            "var isCe=(target.isContentEditable===true||ceAttr===''||ceAttr==='true'||ceAttr==='plaintext-only');" +
            "var editable=!!editableNode||((tag==='INPUT'&&!nonTextInput&&!target.disabled&&!target.readOnly)||tag==='TEXTAREA'||isCe||role==='textbox'||role==='searchbox'||role==='combobox');" +
            "var cssPointer=(rawCssCursor==='pointer');" +
            "var isInteractive=editable||!!interactive||cssPointer||tag==='BUTTON'||tag==='SELECT'||!!link;" +
            "var rawLbl=(target.innerText||target.value||target.getAttribute('aria-label')||target.getAttribute('placeholder')||target.title||'').replace(/\\s+/g,' ').trim();" +
            "var isPwd=(tag==='INPUT'&&inputType==='password');" +
            "var label=isInteractive?((isPwd&&!/pass/i.test(rawLbl)?('Password '+rawLbl):rawLbl).trim().slice(0,80)):'';" +
            "var curVal=(editable&&!isPwd)?String((tag==='INPUT'||tag==='TEXTAREA')?(target.value||''):(target.innerText||'')).slice(0,500):'';" +
            "if(editable){window.__nokiaLastEditable=target;}" +
            "var r=isInteractive&&target.getBoundingClientRect?target.getBoundingClientRect():null;" +
            "var cl=r?Math.max(0,r.left):0,ct=r?Math.max(0,r.top):0,cr=r?Math.min(vw,r.right):0,cb=r?Math.min(vh,r.bottom):0;" +
            "var sel=(window.getSelection&&String(window.getSelection().toString()||''))||'';" +
            "return JSON.stringify({tag:isInteractive?tag:'',label:label,href:href,editable:editable,interactive:isInteractive,inputType:inputType,value:curVal,selection:sel.slice(0,4000)," +
            "x:r?(cl/vw):0,y:r?(ct/vh):0,w:r?(Math.max(0,cr-cl)/vw):0,h:r?(Math.max(0,cb-ct)/vh):0});" +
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
     * Resolves and focuses the targeted editable DOM element reliably (looking through placeholders/labels)
     * and returns JSON with status + label + existing value so Nokia's keypad input dialog can edit it.
     */
    fun jsFocusEditableDirect(nodeId: Int, fallbackNormX: Float, fallbackNormY: Float): String {
        val fx = fallbackNormX.coerceIn(0f, 1f)
        val fy = fallbackNormY.coerceIn(0f, 1f)
        return "(function(){try{" +
            "var vw=Math.max(1,window.innerWidth||1),vh=Math.max(1,window.innerHeight||1);" +
            "var edSel='input:not([disabled]):not([readonly]):not([type=\"hidden\"]):not([type=\"button\"]):not([type=\"submit\"]):not([type=\"reset\"]):not([type=\"checkbox\"]):not([type=\"radio\"]):not([type=\"file\"]):not([type=\"image\"]),textarea:not([disabled]):not([readonly]),[contenteditable=\"true\"],[contenteditable=\"\"],[contenteditable=\"plaintext-only\"],[role=\"textbox\"],[role=\"searchbox\"],[role=\"combobox\"]';" +
            "var target=null;" +
            "if($nodeId>=0){target=document.querySelector('[data-nokia-node-id=\"$nodeId\"]');if(target&&target.matches&&!target.matches(edSel)){target=target.querySelector(edSel)||target;}}" +
            "if(!target){" +
            "var px=vw*$fx,py=vh*$fy;" +
            "var stack=(document.elementsFromPoint?document.elementsFromPoint(px,py):null)||[];" +
            "for(var i=0;i<(stack.length||1);i++){" +
            "var probe=stack[i]||document.elementFromPoint(px,py);" +
            "if(!probe)continue;" +
            "if(probe.closest){var ed=probe.closest(edSel);if(ed){target=ed;break;}}" +
            "if(probe.tagName==='LABEL'&&probe.control){target=probe.control;break;}" +
            "}" +
            "if(!target)target=stack[0]||document.elementFromPoint(px,py);" +
            "}" +
            "if(!target&&window.__nokiaLastEditable){target=window.__nokiaLastEditable;}" +
            "if(!target&&document.activeElement&&document.activeElement!==document.body){target=document.activeElement;}" +
            "if(!target)return JSON.stringify({status:'NONE',label:'',value:''});" +
            "if(target.tagName==='LABEL'&&target.control){target=target.control;}" +
            "window.__nokiaLastEditable=target;" +
            "if(target.scrollIntoView)target.scrollIntoView({block:'center',inline:'nearest'});" +
            "if(target.focus)target.focus();" +
            "if(target.click)target.click();" +
            "var tag=(target.tagName||'').toUpperCase();" +
            "var inputType=(tag==='INPUT'?(target.type||'text').toLowerCase():'');" +
            "var isPwd=(inputType==='password');" +
            "var lbl=(target.getAttribute('aria-label')||target.getAttribute('placeholder')||target.title||'').replace(/\\s+/g,' ').trim();" +
            "if(isPwd&&!/pass/i.test(lbl)){lbl=('Password '+lbl).trim();}" +
            "var curVal=isPwd?'':String((tag==='INPUT'||tag==='TEXTAREA')?(target.value||''):(target.innerText||'')).slice(0,500);" +
            "return JSON.stringify({status:'FOCUSED',label:lbl.slice(0,80),value:curVal,inputType:inputType});" +
            "}catch(e){return JSON.stringify({status:'ERROR',label:'',value:'',inputType:''});}})();"
    }

    /**
     * Replaces or inserts text into the focused (or last-targeted) editable DOM element,
     * firing native property setters and input/change/keyup events so modern web apps register edits.
     */
    private fun jsWriteToEditable(text: String, replaceAll: Boolean): String {
        val escaped = jsStringLiteral(text)
        val replaceFlag = if (replaceAll) "true" else "false"
        return "(function(){try{" +
            "var el=(document.activeElement&&document.activeElement!==document.body)?document.activeElement:window.__nokiaLastEditable;" +
            "if(!el)return 'NO_FOCUS';" +
            "if(el.tagName==='LABEL'&&el.control){el=el.control;}" +
            "if(el.focus)el.focus();" +
            "window.__nokiaLastEditable=el;" +
            "var tag=(el.tagName||'').toUpperCase();" +
            "if(tag==='INPUT'||tag==='TEXTAREA'){" +
            "var val=el.value||'';" +
            "var next;" +
            "var caret;" +
            "if($replaceFlag){next=$escaped;caret=next.length;}" +
            "else{var start=typeof el.selectionStart==='number'?el.selectionStart:val.length;var end=typeof el.selectionEnd==='number'?el.selectionEnd:val.length;next=val.slice(0,start)+$escaped+val.slice(end);caret=start+$escaped.length;}" +
            "var proto=tag==='TEXTAREA'?window.HTMLTextAreaElement.prototype:window.HTMLInputElement.prototype;" +
            "var desc=proto?Object.getOwnPropertyDescriptor(proto,'value'):null;" +
            "if(desc&&desc.set){desc.set.call(el,next);}else{el.value=next;}" +
            "if(el.setSelectionRange){try{el.setSelectionRange(caret,caret);}catch(_e){}}" +
            "el.dispatchEvent(new Event('input',{bubbles:true}));" +
            "el.dispatchEvent(new Event('change',{bubbles:true}));" +
            "el.dispatchEvent(new KeyboardEvent('keyup',{bubbles:true,key:'Unidentified'}));" +
            "return 'OK';" +
            "}" +
            "var ceAttr=el.getAttribute?el.getAttribute('contenteditable'):null;" +
            "var role=(el.getAttribute?((el.getAttribute('role')||'').toLowerCase()):'');" +
            "if(el.isContentEditable===true||ceAttr===''||ceAttr==='true'||ceAttr==='plaintext-only'||role==='textbox'||role==='searchbox'||role==='combobox'){" +
            "if($replaceFlag){el.textContent=$escaped;}" +
            "else{var sel=window.getSelection();if(sel&&sel.rangeCount>0){var r=sel.getRangeAt(0);r.deleteContents();var tn=document.createTextNode($escaped);r.insertNode(tn);r.setStartAfter(tn);r.collapse(true);sel.removeAllRanges();sel.addRange(r);}else{el.textContent=(el.textContent||'')+$escaped;}}" +
            "el.dispatchEvent(new Event('input',{bubbles:true}));" +
            "el.dispatchEvent(new Event('change',{bubbles:true}));" +
            "return 'OK';" +
            "}" +
            "return 'NOT_EDITABLE';" +
            "}catch(e){return 'ERROR';}})();"
    }

    fun jsPasteIntoFocusedEditable(text: String): String = jsWriteToEditable(text, replaceAll = false)

    fun jsSetFocusedEditableValue(text: String): String = jsWriteToEditable(text, replaceAll = true)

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
