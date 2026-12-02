package dev.escudo.core

import java.util.Base64
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class QrThreatsTest {
    private val b64 = Base64.getEncoder()

    private fun field(id: String, value: String) = id + value.length.toString().padStart(2, '0') + value

    private fun payment(vararg extra: String): String {
        val body = field("00", "01") + field("53", "068") + extra.joinToString("") + field("58", "BO") +
            field("59", "TIENDA PRUEBA") + field("60", "LA PAZ") + "6304"
        return body + QrContent.crc16(body)
    }

    private fun action(text: String) = assertIs<QrContent.Action>(QrContent.parse(text))

    // --- Formato opaco (tipo Yape) --------------------------------------------------------------

    @Test
    fun `reconoce un QR de pago opaco con datos que parecen cifrados`() {
        val random = Random(42)
        val data = b64.encodeToString(random.nextBytes(256))
        val token = b64.encodeToString(random.nextBytes(24))
        val opaque = assertIs<QrContent.Opaque>(QrContent.parse("$data|$token"))
        assertEquals(256, opaque.dataBytes)
        assertEquals(24, opaque.tokenBytes)
    }

    @Test
    fun `no toma por opaco un texto codificado ni algo demasiado corto`() {
        val readable = b64.encodeToString("pague a la cuenta de este señor ".repeat(8).toByteArray())
        assertFalse(QrContent.parse("$readable|${b64.encodeToString(ByteArray(24))}") is QrContent.Opaque)
        assertFalse(QrContent.parse("AAAA|BBBB") is QrContent.Opaque)
        val random = Random(1)
        assertFalse(QrContent.parse(b64.encodeToString(random.nextBytes(256))) is QrContent.Opaque)   // sin la parte del token
    }

    // --- Enlaces escondidos ----------------------------------------------------------------------

    @Test
    fun `encuentra un enlace escondido en base64`() {
        val hidden = b64.encodeToString("https://evil.test/login?id=1".toByteArray())
        val other = assertIs<QrContent.Other>(QrContent.parse(hidden))
        assertEquals(listOf("evil.test"), other.links.map { it.host })
        assertTrue(other.links.single().warnings.any { "codificados" in it })
    }

    @Test
    fun `encuentra enlaces dentro de un texto con espacios`() {
        val other = assertIs<QrContent.Other>(QrContent.parse("Paga aquí: https://ejemplo.test/p y también www.otro.test/x"))
        assertEquals(listOf("ejemplo.test", "www.otro.test"), other.links.map { it.host })
    }

    @Test
    fun `encuentra un enlace escondido en un campo de un QR de pago`() {
        val template = field("26", field("00", "bo.test") + field("01", "https://evil.test/cobro"))
        val withLink = assertIs<QrContent.Payment>(QrContent.parse(payment(template)))
        assertTrue(withLink.intact)
        assertEquals(listOf("evil.test"), withLink.links.map { it.host })

        val inAdditional = assertIs<QrContent.Payment>(QrContent.parse(payment(field("62", field("05", "www.evil.test/ref")))))
        assertEquals(listOf("www.evil.test"), inAdditional.links.map { it.host })

        assertTrue(assertIs<QrContent.Payment>(QrContent.parse(payment(field("54", "25.50")))).links.isEmpty())
    }

    @Test
    fun `avisa de un enlace que lleva otra direccion dentro`() {
        fun warnings(url: String) = assertIs<QrContent.Link>(QrContent.parse(url)).warnings
        assertTrue(warnings("https://ok.test/salir?u=https://evil.test").any { "otra dirección" in it })
        assertTrue(warnings("https://ok.test/salir?u=https%3A%2F%2Fevil.test").any { "otra dirección" in it })
        assertTrue(warnings("https://ok.test/?x=1").isEmpty())
        assertTrue(warnings("http://0x7f000001/").any { "número IP" in it })
    }

    // --- Acciones del teléfono -------------------------------------------------------------------

    @Test
    fun `los esquemas que ejecutan o abren cosas del telefono son peligrosos`() {
        for (text in listOf("intent://pagar#Intent;scheme=x;end", "javascript:alert(1)", "data:text/html;base64,PGgxPg==", "file:///sdcard/x")) {
            assertEquals(QrContent.Severity.DANGER, action(text).severity, text)
        }
    }

    @Test
    fun `un codigo USSD es peligroso y una llamada normal solo pide cuidado`() {
        assertEquals(QrContent.Severity.DANGER, action("tel:*123*5%23").severity)
        assertEquals(QrContent.Severity.DANGER, action("tel:#06#").severity)
        val call = action("tel:+59171234567")
        assertEquals(QrContent.Severity.CAUTION, call.severity)
        assertContains(call.title, "+59171234567")
        assertContains(action("tel:3030").detail, "corto")
    }

    @Test
    fun `un SMS a un numero corto avisa de cobros`() {
        val sms = action("smsto:7799:SUSCRIBIR")
        assertContains(sms.title, "7799")
        assertContains(sms.detail, "corto")
        assertFalse("corto" in action("sms:+59171234567?body=hola").detail)
    }

    @Test
    fun `una red Wi-Fi no muestra la clave y avisa de las redes abiertas`() {
        val open = action("WIFI:T:nopass;S:Cafe Gratis;;")
        assertContains(open.title, "Cafe Gratis")
        assertContains(open.detail, "abierta")

        val secured = action("WIFI:T:WPA;S:Tienda;P:secreto123;;")
        assertContains(secured.title, "Tienda")
        assertFalse("secreto123" in secured.title + secured.detail)
        assertFalse("abierta" in secured.detail)
    }

    @Test
    fun `un contacto con enlaces los muestra y otras cosas piden cuidado o informan`() {
        val card = action("BEGIN:VCARD\nVERSION:3.0\nFN:Juan\nURL:https://evil.test/yo\nEND:VCARD")
        assertEquals(listOf("evil.test"), card.links.map { it.host })
        assertEquals(QrContent.Severity.CAUTION, action("bitcoin:bc1qxyz?amount=1").severity)
        assertEquals(QrContent.Severity.CAUTION, action("market://details?id=com.x").severity)
        assertEquals(QrContent.Severity.CAUTION, action("miapp://pagar?id=1").severity)
        assertEquals(QrContent.Severity.INFO, action("geo:-16.5,-68.15").severity)
    }

    @Test
    fun `un texto normal con dos puntos no se confunde con una accion`() {
        assertIs<QrContent.Other>(QrContent.parse("Total: 50 Bs"))
        assertIs<QrContent.Other>(QrContent.parse("Mesa 4: sin cebolla"))
    }
}
