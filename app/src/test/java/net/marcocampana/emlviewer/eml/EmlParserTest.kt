package net.marcocampana.emlviewer.eml

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class EmlParserTest {

    @Test
    fun parsesMultipartWithCidAttachmentAndNestedEml() {
        val eml = (
            "From: \"Amministrazione\" <amm@esempio.it>\r\n" +
            "To: Marco <marco@esempio.it>\r\n" +
            "Subject: =?UTF-8?B?UHJhdGljYSBkaSBwcm92YSDDqA==?=\r\n" +
            "Date: Sat, 12 Dec 2026 11:30:00 +0100\r\n" +
            "MIME-Version: 1.0\r\n" +
            "Content-Type: multipart/mixed; boundary=\"MIX\"\r\n\r\n" +
            "--MIX\r\n" +
            "Content-Type: multipart/related; boundary=\"REL\"\r\n\r\n" +
            "--REL\r\n" +
            "Content-Type: multipart/alternative; boundary=\"ALT\"\r\n\r\n" +
            "--ALT\r\n" +
            "Content-Type: text/plain; charset=\"utf-8\"\r\n" +
            "Content-Transfer-Encoding: quoted-printable\r\n\r\n" +
            "Ciao Marco, questa =C3=A8 una prova.\r\n" +
            "--ALT\r\n" +
            "Content-Type: text/html; charset=\"utf-8\"\r\n\r\n" +
            "<html><body><p>Ciao <b>Marco</b></p><img src=\"cid:logo@esempio.it\"/><script>alert(1)</script></body></html>\r\n" +
            "--ALT--\r\n" +
            "--REL\r\n" +
            "Content-Type: image/png; name=\"logo.png\"\r\n" +
            "Content-ID: <logo@esempio.it>\r\n" +
            "Content-Disposition: inline; filename=\"logo.png\"\r\n" +
            "Content-Transfer-Encoding: base64\r\n\r\n" +
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==\r\n" +
            "--REL--\r\n" +
            "--MIX\r\n" +
            "Content-Type: text/plain; name=\"note.txt\"\r\n" +
            "Content-Disposition: attachment; filename=\"note.txt\"\r\n" +
            "Content-Transfer-Encoding: base64\r\n\r\n" +
            "Q29udGVudXRvIGFsbGVnYXRv\r\n" +
            "--MIX\r\n" +
            "Content-Type: message/rfc822; name=\"postacert.eml\"\r\n" +
            "Content-Disposition: attachment; filename=\"postacert.eml\"\r\n\r\n" +
            "From: pec@esempio.it\r\n" +
            "Subject: Messaggio PEC annidato\r\n" +
            "Content-Type: text/plain; charset=utf-8\r\n\r\n" +
            "Testo interno PEC.\r\n" +
            "--MIX--\r\n"
        ).toByteArray(StandardCharsets.UTF_8)

        val parsed = EmlParser.parse(eml, "test.eml")

        assertEquals("Pratica di prova è", parsed.subject)
        assertEquals(1, parsed.from.size)
        assertEquals("amm@esempio.it", parsed.from[0].address)
        assertEquals("Ciao Marco, questa è una prova.", parsed.textBody?.trim())

        val html = parsed.htmlBody
        assertNotNull(html)
        assertTrue(html!!.contains("data:image/png;base64,"))
        assertFalse(html.contains("<script>"))

        assertEquals(2, parsed.regularAttachments.size)
        assertEquals(1, parsed.inlineAttachments.size)
        assertEquals("note.txt", parsed.regularAttachments[0].filename)
        assertEquals("Contenuto allegato", String(parsed.regularAttachments[0].bytes, StandardCharsets.UTF_8))

        val nestedAtt = parsed.regularAttachments[1]
        assertTrue(nestedAtt.isEml)
        val nested = EmlParser.parse(nestedAtt.bytes, nestedAtt.filename)
        assertEquals("Messaggio PEC annidato", nested.subject)
        assertEquals("Testo interno PEC.", nested.textBody?.trim())
    }

    @Test
    fun sanitizesUnsafeFilenames() {
        assertEquals("doc_1_.pdf", EmlParser.sanitizeFilename("../dir/doc:1?.pdf", 1, "application/pdf"))
        assertEquals("allegato_2.pdf", EmlParser.sanitizeFilename("   ", 2, "application/pdf"))
    }

    @Test
    fun parsesRealSampleEmlResource() {
        val bytes = javaClass.classLoader!!.getResourceAsStream("esempio.eml")!!.use { it.readBytes() }
        val parsed = EmlParser.parse(bytes, "esempio.eml")
        assertTrue(parsed.htmlBody != null)
        assertTrue(parsed.textBody != null)
        assertEquals(3, parsed.regularAttachments.size)
        val nested = parsed.regularAttachments.first { it.isEml }
        assertEquals("messaggio_originale.eml", nested.filename)
        val inner = EmlParser.parse(nested.bytes, nested.filename)
        assertEquals("Conferma ricezione pratica #2026-42", inner.subject)
    }
}
