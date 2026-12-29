package net.marcocampana.emlviewer.eml

import java.io.ByteArrayOutputStream
import java.net.URLDecoder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Locale

data class EmailAddress(
    val name: String?,
    val address: String
)

data class HeaderEntry(
    val name: String,
    val value: String
)

data class EmlAttachment(
    val index: Int,
    val filename: String,
    val mimeType: String,
    val bytes: ByteArray,
    val isInline: Boolean,
    val isEml: Boolean,
    val extension: String
) {
    val size: Int get() = bytes.size
    val sizeDisplay: String get() = formatSize(bytes.size)
}

data class ParsedEmail(
    val sourceLabel: String,
    val fileSize: Int,
    val fileSizeDisplay: String,
    val subject: String,
    val from: List<EmailAddress>,
    val to: List<EmailAddress>,
    val cc: List<EmailAddress>,
    val bcc: List<EmailAddress>,
    val replyTo: List<EmailAddress>,
    val date: String?,
    val htmlBody: String?,
    val textBody: String?,
    val hasRemoteImages: Boolean,
    val rawPreview: String,
    val rawTruncated: Boolean,
    val headers: List<HeaderEntry>,
    val attachments: List<EmlAttachment>,
    val parseTimeMs: Long
) {
    val regularAttachments: List<EmlAttachment>
        get() = attachments.filter { !it.isInline }

    val inlineAttachments: List<EmlAttachment>
        get() = attachments.filter { it.isInline }
}

private data class RawPart(
    val headers: List<HeaderEntry>,
    val bodyBytes: ByteArray
) {
    fun header(name: String): String? =
        headers.firstOrNull { it.name.equals(name, ignoreCase = true) }?.value
}

object EmlParser {
    private const val MAX_RAW_PREVIEW_BYTES = 192 * 1024

    private val ENCODED_WORD_RE = Regex("""=\?([^?]+)\?([BbQq])\?([^?]*)\?=""")
    private val ADJACENT_ENCODED_RE = Regex("""(\?=)\s+(=\?)""")
    private val CID_RE = Regex("""(?i)cid:([^"'\s)>]+)""")
    private val SCRIPT_RE = Regex("""(?is)<script\b[^>]*>.*?</script>""")
    private val META_REFRESH_RE = Regex("""(?is)<meta\b[^>]*http-equiv\s*=\s*["']?refresh["']?[^>]*>""")
    private val EVENT_HANDLER_RE = Regex("""(?i)\s+on[a-z]+\s*=\s*(?:"[^"]*"|'[^']*'|[^\s>]+)""")
    private val REMOTE_RES_RE = Regex("""(?i)(?:src|background|srcset)\s*=\s*["']?\s*https?://|url\(\s*["']?\s*https?://""")
    private val PARAM_RE = Regex("""([a-zA-Z0-9_.*-]+)\s*=\s*(?:"((?:[^"\\]|\\.)*)"|([^;\s]+))""")

    fun parse(rawBytes: ByteArray, sourceLabel: String): ParsedEmail {
        val startNanos = System.nanoTime()
        val root = splitHeadersAndBody(rawBytes)

        val subject = root.header("Subject")
            ?.let(::decodeRfc2047)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: "(Nessun oggetto)"

        val from = parseAddressList(root.header("From"))
        val to = parseAddressList(root.header("To"))
        val cc = parseAddressList(root.header("Cc"))
        val bcc = parseAddressList(root.header("Bcc"))
        val replyTo = parseAddressList(root.header("Reply-To"))
        val date = root.header("Date")?.let(::formatDateHeader)

        val htmlParts = mutableListOf<String>()
        val textParts = mutableListOf<String>()
        val cidMap = mutableMapOf<String, String>()
        val rawAttachments = mutableListOf<CollectedAttachment>()

        collectParts(root, htmlParts, textParts, cidMap, rawAttachments)

        val usedCids = mutableSetOf<String>()
        val rawHtml = htmlParts.takeIf { it.isNotEmpty() }?.joinToString("\n")
        val resolvedHtml = rawHtml?.let { html ->
            val withCids = resolveCids(html, cidMap, usedCids)
            sanitizeHtml(withCids)
        }
        val hasRemoteImages = resolvedHtml?.let { REMOTE_RES_RE.containsMatchIn(it) } ?: false
        val textBody = textParts.takeIf { it.isNotEmpty() }?.joinToString("\n\n")

        val attachments = rawAttachments.mapIndexed { idx, att ->
            val cidUsed = att.contentId != null && usedCids.contains(att.contentId)
            val isInline = cidUsed || (att.dispositionInline && att.explicitFilename == null)
            val rawName = att.explicitFilename
                ?: att.contentId?.let { cid ->
                    val ext = extensionFromMime(att.mimeType)
                    if (cid.contains('.')) cid else if (ext.isNotEmpty()) "$cid.$ext" else cid
                }
                ?: defaultFilename(idx + 1, att.mimeType)

            val safeName = sanitizeFilename(rawName, idx + 1, att.mimeType)
            val ext = safeName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val isEml = att.mimeType.equals("message/rfc822", ignoreCase = true) || ext == "eml"

            EmlAttachment(
                index = idx,
                filename = safeName,
                mimeType = att.mimeType,
                bytes = att.bytes,
                isInline = isInline,
                isEml = isEml,
                extension = ext
            )
        }

        val rawTruncated = rawBytes.size > MAX_RAW_PREVIEW_BYTES
        val previewLen = minOf(rawBytes.size, MAX_RAW_PREVIEW_BYTES)
        val rawPreview = String(rawBytes, 0, previewLen, StandardCharsets.UTF_8)

        val decodedHeaders = root.headers.map { HeaderEntry(it.name, decodeRfc2047(it.value)) }
        val elapsedMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)

        return ParsedEmail(
            sourceLabel = sourceLabel,
            fileSize = rawBytes.size,
            fileSizeDisplay = formatSize(rawBytes.size),
            subject = subject,
            from = from,
            to = to,
            cc = cc,
            bcc = bcc,
            replyTo = replyTo,
            date = date,
            htmlBody = resolvedHtml,
            textBody = textBody,
            hasRemoteImages = hasRemoteImages,
            rawPreview = rawPreview,
            rawTruncated = rawTruncated,
            headers = decodedHeaders,
            attachments = attachments,
            parseTimeMs = elapsedMs
        )
    }

    private data class CollectedAttachment(
        val explicitFilename: String?,
        val mimeType: String,
        val bytes: ByteArray,
        val dispositionInline: Boolean,
        val contentId: String?
    )

    private fun collectParts(
        part: RawPart,
        htmlParts: MutableList<String>,
        textParts: MutableList<String>,
        cidMap: MutableMap<String, String>,
        attachments: MutableList<CollectedAttachment>,
        depth: Int = 0
    ) {
        if (depth > 16) return

        val ctHeader = part.header("Content-Type") ?: "text/plain; charset=utf-8"
        val ctParsed = parseHeaderWithParams(ctHeader)
        val mimeType = ctParsed.mainValue.lowercase(Locale.ROOT).ifEmpty { "text/plain" }

        val cdHeader = part.header("Content-Disposition")
        val cdParsed = cdHeader?.let(::parseHeaderWithParams)
        val disposition = cdParsed?.mainValue?.lowercase(Locale.ROOT) ?: ""

        val encoding = part.header("Content-Transfer-Encoding")?.trim()?.lowercase(Locale.ROOT) ?: ""
        val contentId = part.header("Content-ID")?.let(::normalizeCid)?.takeIf { it.isNotEmpty() }

        if (mimeType.startsWith("multipart/")) {
            val boundary = ctParsed.params["boundary"]
            if (!boundary.isNullOrEmpty()) {
                val children = splitMultipart(part.bodyBytes, boundary)
                for (childBytes in children) {
                    val childPart = splitHeadersAndBody(childBytes)
                    collectParts(childPart, htmlParts, textParts, cidMap, attachments, depth + 1)
                }
                return
            }
        }

        val decodedBytes = decodeTransferEncoding(part.bodyBytes, encoding)

        if (contentId != null && decodedBytes.isNotEmpty()) {
            val b64 = encodeBase64(decodedBytes)
            cidMap[contentId] = "data:$mimeType;base64,$b64"
        }

        val explicitFilename = extractFilename(cdParsed, ctParsed)
        val isExplicitAttachment = disposition == "attachment" ||
            explicitFilename != null ||
            mimeType == "message/rfc822" ||
            (!mimeType.startsWith("text/") && decodedBytes.isNotEmpty())

        if (mimeType == "text/html" && disposition != "attachment" && explicitFilename == null) {
            val charset = resolveCharset(ctParsed.params["charset"])
            val html = String(decodedBytes, charset)
            if (html.isNotBlank()) htmlParts.add(html)
            return
        }

        if (mimeType == "text/plain" && disposition != "attachment" && explicitFilename == null) {
            val charset = resolveCharset(ctParsed.params["charset"])
            val txt = String(decodedBytes, charset)
            if (txt.isNotBlank()) textParts.add(txt)
            return
        }

        if (isExplicitAttachment && decodedBytes.isNotEmpty()) {
            attachments.add(
                CollectedAttachment(
                    explicitFilename = explicitFilename,
                    mimeType = mimeType,
                    bytes = decodedBytes,
                    dispositionInline = disposition == "inline" || contentId != null,
                    contentId = contentId
                )
            )
        }
    }

    private fun splitHeadersAndBody(data: ByteArray): RawPart {
        var sepIdx = -1
        var sepLen = 0
        var i = 0
        while (i < data.size) {
            if (i + 3 < data.size &&
                data[i] == '\r'.code.toByte() &&
                data[i + 1] == '\n'.code.toByte() &&
                data[i + 2] == '\r'.code.toByte() &&
                data[i + 3] == '\n'.code.toByte()
            ) {
                sepIdx = i
                sepLen = 4
                break
            }
            if (i + 1 < data.size &&
                data[i] == '\n'.code.toByte() &&
                data[i + 1] == '\n'.code.toByte()
            ) {
                sepIdx = i
                sepLen = 2
                break
            }
            i++
        }

        if (sepIdx == -1) {
            return RawPart(emptyList(), data)
        }

        val headerText = String(data, 0, sepIdx, StandardCharsets.ISO_8859_1)
        val bodyStart = sepIdx + sepLen
        val bodyBytes = data.copyOfRange(bodyStart, data.size)

        val headers = parseHeadersBlock(headerText)
        return RawPart(headers, bodyBytes)
    }

    private fun parseHeadersBlock(block: String): List<HeaderEntry> {
        val result = mutableListOf<HeaderEntry>()
        val lines = block.replace("\r\n", "\n").split('\n')

        var currentName: String? = null
        val currentVal = StringBuilder()

        fun flush() {
            val name = currentName ?: return
            result.add(HeaderEntry(name, currentVal.toString().trim()))
            currentName = null
            currentVal.clear()
        }

        for (line in lines) {
            if (line.isEmpty()) continue
            if ((line[0] == ' ' || line[0] == '\t') && currentName != null) {
                currentVal.append(' ').append(line.trim())
            } else {
                val colon = line.indexOf(':')
                if (colon > 0) {
                    flush()
                    currentName = line.substring(0, colon).trim()
                    currentVal.append(line.substring(colon + 1).trim())
                }
            }
        }
        flush()
        return result
    }

    private fun splitMultipart(body: ByteArray, boundary: String): List<ByteArray> {
        val delimiter = "--$boundary".toByteArray(StandardCharsets.ISO_8859_1)
        val positions = findAllOccurrences(body, delimiter)
        if (positions.isEmpty()) return emptyList()

        val parts = mutableListOf<ByteArray>()
        for (idx in positions.indices) {
            val markerEnd = positions[idx] + delimiter.size
            // Closing boundary "--boundary--"
            if (markerEnd + 1 < body.size &&
                body[markerEnd] == '-'.code.toByte() &&
                body[markerEnd + 1] == '-'.code.toByte()
            ) {
                break
            }

            var partStart = markerEnd
            // Skip trailing spaces/tabs and CRLF/LF on boundary line
            while (partStart < body.size && (body[partStart] == ' '.code.toByte() || body[partStart] == '\t'.code.toByte())) {
                partStart++
            }
            if (partStart < body.size && body[partStart] == '\r'.code.toByte()) partStart++
            if (partStart < body.size && body[partStart] == '\n'.code.toByte()) partStart++

            val nextPos = if (idx + 1 < positions.size) positions[idx + 1] else body.size
            var partEnd = nextPos
            if (partEnd > partStart && body[partEnd - 1] == '\n'.code.toByte()) partEnd--
            if (partEnd > partStart && body[partEnd - 1] == '\r'.code.toByte()) partEnd--

            if (partEnd > partStart) {
                parts.add(body.copyOfRange(partStart, partEnd))
            }
        }
        return parts
    }

    private fun findAllOccurrences(haystack: ByteArray, needle: ByteArray): List<Int> {
        if (needle.isEmpty() || haystack.size < needle.size) return emptyList()
        val result = mutableListOf<Int>()
        val first = needle[0]
        val max = haystack.size - needle.size
        var i = 0
        while (i <= max) {
            if (haystack[i] == first) {
                var match = true
                for (j in 1 until needle.size) {
                    if (haystack[i + j] != needle[j]) {
                        match = false
                        break
                    }
                }
                if (match) {
                    result.add(i)
                    i += needle.size
                    continue
                }
            }
            i++
        }
        return result
    }

    private data class ParsedHeader(
        val mainValue: String,
        val params: Map<String, String>
    )

    private fun parseHeaderWithParams(raw: String): ParsedHeader {
        val semi = raw.indexOf(';')
        if (semi == -1) return ParsedHeader(raw.trim(), emptyMap())

        val main = raw.substring(0, semi).trim()
        val rest = raw.substring(semi + 1)
        val params = linkedMapOf<String, String>()

        for (m in PARAM_RE.findAll(rest)) {
            val key = m.groupValues[1].lowercase(Locale.ROOT)
            val rawVal = m.groupValues[2].ifEmpty { m.groupValues[3] }
            params[key] = rawVal.replace("\\\"", "\"").replace("\\\\", "\\")
        }
        return ParsedHeader(main, params)
    }

    private fun extractFilename(cd: ParsedHeader?, ct: ParsedHeader): String? {
        val fromCd = extractParamFilename(cd?.params)
        if (!fromCd.isNullOrBlank()) return fromCd
        val fromCt = extractParamFilename(ct.params, baseKey = "name")
            ?: extractParamFilename(ct.params, baseKey = "filename")
        return fromCt?.takeIf { it.isNotBlank() }
    }

    private fun extractParamFilename(params: Map<String, String>?, baseKey: String = "filename"): String? {
        if (params.isNullOrEmpty()) return null

        // RFC 2231 extended parameter (filename*=UTF-8''...)
        params["$baseKey*"]?.let { return decodeRfc2231(it) }

        // Continuation parameters (filename*0*=..., filename*1=...)
        val continuations = params.entries
            .filter { it.key.startsWith("$baseKey*") }
            .sortedBy {
                it.key.removePrefix("$baseKey*").trimEnd('*').toIntOrNull() ?: Int.MAX_VALUE
            }
        if (continuations.isNotEmpty()) {
            val combined = continuations.joinToString("") { it.value }
            return decodeRfc2231(combined)
        }

        return params[baseKey]?.let(::decodeRfc2047)
    }

    private fun decodeRfc2231(raw: String): String {
        val parts = raw.split("'", limit = 3)
        if (parts.size == 3) {
            val charset = resolveCharset(parts[0])
            return try {
                URLDecoder.decode(parts[2].replace("+", "%2B"), charset.name())
            } catch (_: Exception) {
                parts[2]
            }
        }
        return decodeRfc2047(raw)
    }

    internal fun decodeRfc2047(input: String): String {
        val joined = ADJACENT_ENCODED_RE.replace(input, "$1$2")
        return ENCODED_WORD_RE.replace(joined) { match ->
            val charsetName = match.groupValues[1]
            val enc = match.groupValues[2].uppercase(Locale.ROOT)
            val text = match.groupValues[3]
            val charset = resolveCharset(charsetName)
            try {
                val bytes = when (enc) {
                    "B" -> decodeBase64(text.toByteArray(StandardCharsets.ISO_8859_1))
                    "Q" -> decodeQuotedPrintable(
                        text.replace('_', ' ').toByteArray(StandardCharsets.ISO_8859_1)
                    )
                    else -> text.toByteArray(charset)
                }
                String(bytes, charset)
            } catch (_: Exception) {
                match.value
            }
        }
    }

    private fun decodeTransferEncoding(bytes: ByteArray, encoding: String): ByteArray =
        when (encoding) {
            "base64" -> decodeBase64(bytes)
            "quoted-printable" -> decodeQuotedPrintable(bytes)
            else -> bytes
        }

    internal fun decodeBase64(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream((input.size * 3) / 4 + 4)
        var acc = 0
        var bits = 0
        for (b in input) {
            val c = b.toInt() and 0xFF
            val v = when {
                c in 'A'.code..'Z'.code -> c - 'A'.code
                c in 'a'.code..'z'.code -> c - 'a'.code + 26
                c in '0'.code..'9'.code -> c - '0'.code + 52
                c == '+'.code || c == '-'.code -> 62
                c == '/'.code || c == '_'.code -> 63
                c == '='.code -> break
                else -> continue
            }
            acc = (acc shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((acc shr bits) and 0xFF)
            }
        }
        return out.toByteArray()
    }

    private fun encodeBase64(input: ByteArray): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val sb = StringBuilder(((input.size + 2) / 3) * 4)
        var i = 0
        while (i < input.size) {
            val b0 = input[i].toInt() and 0xFF
            val b1 = if (i + 1 < input.size) input[i + 1].toInt() and 0xFF else 0
            val b2 = if (i + 2 < input.size) input[i + 2].toInt() and 0xFF else 0
            val triple = (b0 shl 16) or (b1 shl 8) or b2
            sb.append(alphabet[(triple shr 18) and 0x3F])
            sb.append(alphabet[(triple shr 12) and 0x3F])
            sb.append(if (i + 1 < input.size) alphabet[(triple shr 6) and 0x3F] else '=')
            sb.append(if (i + 2 < input.size) alphabet[triple and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }

    internal fun decodeQuotedPrintable(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(input.size)
        var i = 0
        while (i < input.size) {
            val b = input[i]
            if (b == '='.code.toByte()) {
                if (i + 1 < input.size && input[i + 1] == '\n'.code.toByte()) {
                    i += 2
                    continue
                }
                if (i + 2 < input.size &&
                    input[i + 1] == '\r'.code.toByte() &&
                    input[i + 2] == '\n'.code.toByte()
                ) {
                    i += 3
                    continue
                }
                if (i + 2 < input.size) {
                    val hi = hexDigit(input[i + 1].toInt())
                    val lo = hexDigit(input[i + 2].toInt())
                    if (hi >= 0 && lo >= 0) {
                        out.write((hi shl 4) or lo)
                        i += 3
                        continue
                    }
                }
            }
            out.write(b.toInt() and 0xFF)
            i++
        }
        return out.toByteArray()
    }

    private fun hexDigit(c: Int): Int = when (c) {
        in '0'.code..'9'.code -> c - '0'.code
        in 'A'.code..'F'.code -> c - 'A'.code + 10
        in 'a'.code..'f'.code -> c - 'a'.code + 10
        else -> -1
    }

    private fun resolveCharset(name: String?): Charset {
        if (name.isNullOrBlank()) return StandardCharsets.UTF_8
        val normalized = name.trim().trim('"', '\'')
        return try {
            Charset.forName(normalized)
        } catch (_: Exception) {
            StandardCharsets.UTF_8
        }
    }

    private fun parseAddressList(raw: String?): List<EmailAddress> {
        if (raw.isNullOrBlank()) return emptyList()
        val decoded = decodeRfc2047(raw)
        val tokens = splitAddresses(decoded)
        return tokens.mapNotNull { token ->
            val trimmed = token.trim()
            if (trimmed.isEmpty()) return@mapNotNull null
            val lt = trimmed.lastIndexOf('<')
            val gt = trimmed.lastIndexOf('>')
            if (lt >= 0 && gt > lt) {
                val email = trimmed.substring(lt + 1, gt).trim()
                val name = trimmed.substring(0, lt).trim().trim('"').takeIf { it.isNotEmpty() }
                if (email.isNotEmpty()) EmailAddress(name, email) else null
            } else {
                EmailAddress(null, trimmed.trim('"'))
            }
        }
    }

    private fun splitAddresses(input: String): List<String> {
        val result = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var angleDepth = 0
        for (c in input) {
            when {
                c == '"' -> {
                    inQuotes = !inQuotes
                    cur.append(c)
                }
                !inQuotes && c == '<' -> {
                    angleDepth++
                    cur.append(c)
                }
                !inQuotes && c == '>' -> {
                    if (angleDepth > 0) angleDepth--
                    cur.append(c)
                }
                !inQuotes && angleDepth == 0 && c == ',' -> {
                    result.add(cur.toString())
                    cur.clear()
                }
                else -> cur.append(c)
            }
        }
        if (cur.isNotEmpty()) result.add(cur.toString())
        return result
    }

    private fun formatDateHeader(raw: String): String {
        val cleaned = raw.trim().replace(Regex("""\s*\([^)]*\)\s*$"""), "")
        val patterns = listOf(
            "EEE, d MMM yyyy HH:mm:ss Z",
            "d MMM yyyy HH:mm:ss Z",
            "EEE, d MMM yyyy HH:mm Z",
            "EEE, d MMM yyyy HH:mm:ss z"
        )
        for (p in patterns) {
            try {
                val parser = SimpleDateFormat(p, Locale.US)
                val parsed = parser.parse(cleaned)
                if (parsed != null) {
                    return SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ITALIAN).format(parsed)
                }
            } catch (_: Exception) {
            }
        }
        return raw.trim()
    }

    private fun normalizeCid(raw: String): String =
        raw.trim().removePrefix("<").removeSuffix(">").trim().lowercase(Locale.ROOT)

    private fun resolveCids(
        html: String,
        cidMap: Map<String, String>,
        usedCids: MutableSet<String>
    ): String {
        if (cidMap.isEmpty()) return html
        return CID_RE.replace(html) { m ->
            val key = normalizeCid(m.groupValues[1])
            val dataUri = cidMap[key]
            if (dataUri != null) {
                usedCids.add(key)
                dataUri
            } else {
                m.value
            }
        }
    }

    private fun sanitizeHtml(html: String): String {
        val noScript = SCRIPT_RE.replace(html, "")
        val noMeta = META_REFRESH_RE.replace(noScript, "")
        return EVENT_HANDLER_RE.replace(noMeta, "")
    }

    fun sanitizeFilename(raw: String, fallbackIndex: Int, mimeType: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        val cleaned = buildString {
            for (c in base) {
                if (c in "<>:\"/\\|?*" || c.code < 32) append('_') else append(c)
            }
        }.trim().trimEnd('.', ' ')

        return if (cleaned.isEmpty()) defaultFilename(fallbackIndex, mimeType) else cleaned
    }

    private fun defaultFilename(index: Int, mimeType: String): String {
        val ext = extensionFromMime(mimeType)
        return if (ext.isEmpty()) "allegato_$index" else "allegato_$index.$ext"
    }

    private fun extensionFromMime(mime: String): String = when (mime.lowercase(Locale.ROOT)) {
        "application/pdf" -> "pdf"
        "image/png" -> "png"
        "image/jpeg", "image/jpg" -> "jpg"
        "image/gif" -> "gif"
        "image/webp" -> "webp"
        "text/plain" -> "txt"
        "text/html" -> "html"
        "text/csv" -> "csv"
        "text/xml", "application/xml" -> "xml"
        "application/zip", "application/x-zip-compressed" -> "zip"
        "application/msword" -> "doc"
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
        "application/vnd.ms-excel" -> "xls"
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
        "application/pkcs7-mime", "application/x-pkcs7-mime" -> "p7m"
        "application/pkcs7-signature" -> "p7s"
        "message/rfc822" -> "eml"
        else -> ""
    }
}

fun formatSize(bytes: Int): String {
    val kb = 1024.0
    val mb = kb * 1024.0
    return when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / kb)
        else -> String.format(Locale.US, "%.2f MB", bytes / mb)
    }
}
