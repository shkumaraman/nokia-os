package com.example.engine

import android.util.Base64
import com.example.nativeos.NokiaNativeBridge
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class SmtpConfig(
    val senderEmail: String = "",
    val senderName: String = "",
    val host: String = "",
    val port: Int = 587,
    val security: String = "STARTTLS", // STARTTLS, SSL/TLS, None
    val username: String = "",
    val password: String = ""
) {
    val securityMode: Int get() = NokiaNativeBridge.smtpSecurityMode(security)

    fun isValid(): Boolean = NokiaNativeBridge.mailIsValidSmtpConfig(
        senderEmail = senderEmail.trim(),
        senderName = senderName.trim(),
        smtpHost = host.trim(),
        smtpPort = port,
        securityMode = securityMode,
        username = username.trim()
    )

    companion object {
        fun fromSettings(st: S40Settings): SmtpConfig = SmtpConfig(
            senderEmail = st.smtpSenderEmail.trim(),
            senderName = st.smtpSenderName.trim(),
            host = st.smtpHost.trim(),
            port = st.smtpPort.takeIf { it in 1..65535 }
                ?: NokiaNativeBridge.mailDefaultPort(NokiaNativeBridge.smtpSecurityMode(st.smtpSecurity)),
            security = st.smtpSecurity.ifBlank { "STARTTLS" },
            username = st.smtpUsername.trim(),
            password = st.smtpPassword
        )
    }
}

sealed interface SmtpResult {
    data class Success(val serverResponse: String = "OK") : SmtpResult
    data class Error(val message: String) : SmtpResult
}

object SmtpEmailClient {
    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val MAX_ATTACHMENT_BYTES = 10 * 1024 * 1024 // 10 MB safety limit

    fun send(
        config: SmtpConfig,
        toEmail: String,
        subject: String,
        body: String,
        attachmentFile: File? = null,
        attachmentName: String = "",
        attachmentMime: String = "application/octet-stream"
    ): SmtpResult {
        val cleanFrom = config.senderEmail.trim()
        val cleanTo = toEmail.trim()
        val cleanHost = config.host.trim()
        if (!config.isValid()) {
            return SmtpResult.Error("Invalid SMTP settings")
        }
        if (!NokiaNativeBridge.mailIsValidEmail(cleanTo)) {
            return SmtpResult.Error("Invalid recipient email")
        }
        val authUser = config.username.trim().ifBlank { cleanFrom }
        if (attachmentFile != null && attachmentFile.exists() && attachmentFile.length() > MAX_ATTACHMENT_BYTES) {
            return SmtpResult.Error("Attachment exceeds 10 MB")
        }

        return runCatching {
            openSession(config, cleanHost).use { session ->
                var ehlo = session.command("EHLO nokia.local", expectedPrefix = 2)
                if (config.securityMode == NokiaNativeBridge.SMTP_SEC_STARTTLS) {
                    session.command("STARTTLS", expectedPrefix = 2)
                    session.upgradeToTls(cleanHost, config.port)
                    ehlo = session.command("EHLO nokia.local", expectedPrefix = 2)
                }

                if (config.password.isNotEmpty()) {
                    authenticate(session, ehlo.fullText, authUser, config.password)
                }

                session.command("MAIL FROM:<$cleanFrom>", expectedPrefix = 2)
                session.command("RCPT TO:<$cleanTo>", expectedPrefix = 2)
                session.command("DATA", expectedCodes = setOf(354))

                val dateHdr = formatRfc2822Date()
                val rawMessage = if (attachmentFile != null && attachmentFile.exists() && attachmentFile.isFile) {
                    buildMimeWithAttachment(
                        fromEmail = cleanFrom,
                        fromName = config.senderName,
                        toEmail = cleanTo,
                        subject = subject,
                        body = body,
                        dateRfc2822 = dateHdr,
                        file = attachmentFile,
                        fileName = attachmentName.ifBlank { attachmentFile.name },
                        mimeType = attachmentMime.ifBlank { "application/octet-stream" }
                    )
                } else {
                    NokiaNativeBridge.mailBuildRfc5322(
                        fromEmail = cleanFrom,
                        fromName = config.senderName,
                        toEmail = cleanTo,
                        subject = subject,
                        body = body,
                        dateRfc2822 = dateHdr
                    )
                }

                session.writeRaw(rawMessage)
                if (!rawMessage.endsWith("\r\n")) {
                    session.writeRaw("\r\n")
                }
                val dataResp = session.command(".", expectedPrefix = 2)
                runCatching { session.command("QUIT", expectedPrefix = 2) }
                SmtpResult.Success(dataResp.lastLine.ifBlank { "Sent" })
            }
        }.getOrElse { err ->
            SmtpResult.Error(friendlyError(err))
        }
    }

    fun testConnection(config: SmtpConfig): SmtpResult {
        val cleanHost = config.host.trim()
        if (!config.isValid()) {
            return SmtpResult.Error("Check sender, server, and port")
        }
        val authUser = config.username.trim().ifBlank { config.senderEmail.trim() }
        return runCatching {
            openSession(config, cleanHost).use { session ->
                var ehlo = session.command("EHLO nokia.local", expectedPrefix = 2)
                if (config.securityMode == NokiaNativeBridge.SMTP_SEC_STARTTLS) {
                    session.command("STARTTLS", expectedPrefix = 2)
                    session.upgradeToTls(cleanHost, config.port)
                    ehlo = session.command("EHLO nokia.local", expectedPrefix = 2)
                }
                if (config.password.isNotEmpty()) {
                    authenticate(session, ehlo.fullText, authUser, config.password)
                }
                runCatching { session.command("QUIT", expectedPrefix = 2) }
                SmtpResult.Success("SMTP connected (${config.security})")
            }
        }.getOrElse { err ->
            SmtpResult.Error(friendlyError(err))
        }
    }

    private fun openSession(config: SmtpConfig, host: String): SmtpSession {
        val socket: Socket = if (config.securityMode == NokiaNativeBridge.SMTP_SEC_SSL_TLS) {
            val base = Socket()
            try {
                base.connect(InetSocketAddress(host, config.port), CONNECT_TIMEOUT_MS)
                base.soTimeout = READ_TIMEOUT_MS
                val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                val ssl = factory.createSocket(base, host, config.port, true) as SSLSocket
                ssl.soTimeout = READ_TIMEOUT_MS
                enableHostnameVerification(ssl)
                ssl.startHandshake()
                ssl
            } catch (t: Throwable) {
                runCatching { base.close() }
                throw t
            }
        } else {
            val plain = Socket()
            try {
                plain.connect(InetSocketAddress(host, config.port), CONNECT_TIMEOUT_MS)
                plain.soTimeout = READ_TIMEOUT_MS
                plain
            } catch (t: Throwable) {
                runCatching { plain.close() }
                throw t
            }
        }
        val session = SmtpSession(socket)
        try {
            val greeting = session.readReply()
            if (greeting.code !in 200..299) {
                throw SmtpProtocolException("Server rejected connection (${greeting.code})")
            }
            return session
        } catch (t: Throwable) {
            session.close()
            throw t
        }
    }

    private fun authenticate(
        session: SmtpSession,
        ehloCaps: String,
        username: String,
        password: String
    ) {
        val authTokens = ehloCaps.lineSequence()
            .map { line ->
                val body = if (line.length > 4 && line[0].isDigit() && line[1].isDigit() && line[2].isDigit()) {
                    line.substring(4)
                } else {
                    line
                }
                body.trim().uppercase(Locale.US)
            }
            .filter { it.startsWith("AUTH ") || it.startsWith("AUTH=") }
            .flatMap { line ->
                line.substring(4).trimStart('=', ' ').split(Regex("\\s+")).asSequence()
            }
            .filter { it.isNotEmpty() }
            .toSet()

        when {
            "PLAIN" in authTokens -> {
                val payload = "\u0000$username\u0000$password".toByteArray(StandardCharsets.UTF_8)
                val b64 = Base64.encodeToString(payload, Base64.NO_WRAP)
                session.command("AUTH PLAIN $b64", expectedPrefix = 2)
            }
            "LOGIN" in authTokens || authTokens.isEmpty() -> {
                session.command("AUTH LOGIN", expectedCodes = setOf(334))
                session.command(
                    Base64.encodeToString(username.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP),
                    expectedCodes = setOf(334)
                )
                session.command(
                    Base64.encodeToString(password.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP),
                    expectedPrefix = 2
                )
            }
            else -> throw SmtpProtocolException("Unsupported SMTP auth method")
        }
    }

    private fun enableHostnameVerification(sslSocket: SSLSocket) {
        val params = sslSocket.sslParameters
        params.endpointIdentificationAlgorithm = "HTTPS"
        sslSocket.sslParameters = params
    }

    private fun buildMimeWithAttachment(
        fromEmail: String,
        fromName: String,
        toEmail: String,
        subject: String,
        body: String,
        dateRfc2822: String,
        file: File,
        fileName: String,
        mimeType: String
    ): String {
        val boundary = "nokia-${UUID.randomUUID().toString().replace("-", "")}"
        val safeFrom = NokiaNativeBridge.mailSanitizeHeader(fromEmail.trim())
        val rawName = NokiaNativeBridge.mailSanitizeHeader(fromName.trim())
        val encodedName = encodeRfc2047IfNeeded(rawName)
        val safeName = if (encodedName.startsWith("=?")) {
            encodedName
        } else {
            "\"${encodedName.replace("\\", "\\\\").replace("\"", "\\\"")}\""
        }
        val safeTo = NokiaNativeBridge.mailSanitizeHeader(toEmail.trim())
        val safeSubj = encodeRfc2047IfNeeded(NokiaNativeBridge.mailSanitizeHeader(subject.trim()))
        val safeDate = NokiaNativeBridge.mailSanitizeHeader(dateRfc2822.trim())
        val safeFileName = NokiaNativeBridge.mailSanitizeHeader(fileName).replace("\"", "")
        val safeMime = NokiaNativeBridge.mailSanitizeHeader(mimeType).ifBlank { "application/octet-stream" }
        val encoded = Base64.encodeToString(file.readBytes(), Base64.CRLF).trimEnd('\r', '\n')

        return buildString {
            if (rawName.isNotEmpty()) {
                append("From: ").append(safeName).append(" <").append(safeFrom).append(">\r\n")
            } else {
                append("From: <").append(safeFrom).append(">\r\n")
            }
            append("To: <").append(safeTo).append(">\r\n")
            append("Subject: ").append(safeSubj).append("\r\n")
            append("Date: ").append(safeDate).append("\r\n")
            append("MIME-Version: 1.0\r\n")
            append("Content-Type: multipart/mixed; boundary=\"").append(boundary).append("\"\r\n")
            append("\r\n")
            append("--").append(boundary).append("\r\n")
            append("Content-Type: text/plain; charset=UTF-8\r\n")
            append("Content-Transfer-Encoding: 8bit\r\n\r\n")
            append(NokiaNativeBridge.mailDotStuffBody(body)).append("\r\n\r\n")
            append("--").append(boundary).append("\r\n")
            append("Content-Type: ").append(safeMime).append("; name=\"").append(safeFileName).append("\"\r\n")
            append("Content-Transfer-Encoding: base64\r\n")
            append("Content-Disposition: attachment; filename=\"").append(safeFileName).append("\"\r\n\r\n")
            append(encoded).append("\r\n\r\n")
            append("--").append(boundary).append("--\r\n")
        }
    }

    private fun encodeRfc2047IfNeeded(value: String): String {
        if (value.isEmpty() || value.all { it.code in 0x20..0x7E }) return value
        val b64 = Base64.encodeToString(value.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
        return "=?UTF-8?B?$b64?="
    }

    private fun formatRfc2822Date(): String {
        val sdf = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }

    private fun friendlyError(err: Throwable): String {
        val msg = err.message.orEmpty()
        return when {
            err is SmtpProtocolException -> msg.take(64)
            err is javax.net.ssl.SSLException -> "TLS/SSL error"
            err is java.net.UnknownHostException -> "Host not found"
            err is java.net.SocketTimeoutException -> "Connection timed out"
            err is java.net.ConnectException -> "Cannot connect to SMTP"
            msg.isNotBlank() -> msg.take(64)
            else -> "SMTP send failed"
        }
    }

    private data class SmtpReply(val code: Int, val fullText: String, val lastLine: String)
    private class SmtpProtocolException(message: String) : Exception(message)

    private class SmtpSession(private var socket: Socket) : AutoCloseable {
        private var reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
        private var writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))

        fun upgradeToTls(host: String, port: Int) {
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val ssl = factory.createSocket(socket, host, port, true) as SSLSocket
            ssl.soTimeout = READ_TIMEOUT_MS
            enableHostnameVerification(ssl)
            ssl.startHandshake()
            socket = ssl
            reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
            writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))
        }

        fun command(
            line: String,
            expectedPrefix: Int? = null,
            expectedCodes: Set<Int>? = null
        ): SmtpReply {
            writer.write(line)
            writer.write("\r\n")
            writer.flush()
            val reply = readReply()
            val ok = when {
                expectedCodes != null -> reply.code in expectedCodes
                expectedPrefix != null -> reply.code / 100 == expectedPrefix
                else -> true
            }
            if (!ok) {
                val safeDetail = when (reply.code) {
                    535, 534, 530 -> "Auth failed (${reply.code})"
                    550, 551, 553 -> "Recipient rejected (${reply.code})"
                    else -> "SMTP error ${reply.code}"
                }
                throw SmtpProtocolException(safeDetail)
            }
            return reply
        }

        fun writeRaw(text: String) {
            writer.write(text)
            writer.flush()
        }

        fun readReply(): SmtpReply {
            val all = StringBuilder()
            var lastCode = -1
            var lastLine = ""
            while (true) {
                val line = reader.readLine()
                    ?: throw SmtpProtocolException("Server closed connection")
                all.append(line).append('\n')
                lastLine = line
                val code = NokiaNativeBridge.mailParseReplyCode(line)
                if (code >= 0) {
                    lastCode = code
                    if (line.length < 4 || line[3] == ' ') break
                } else if (lastCode < 0) {
                    throw SmtpProtocolException("Malformed SMTP response")
                }
            }
            return SmtpReply(lastCode, all.toString(), lastLine)
        }

        override fun close() {
            runCatching { socket.close() }
        }
    }
}
