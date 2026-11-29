package dev.escudo.core

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QrTest {

    private fun field(id: String, value: String) = id + value.length.toString().padStart(2, '0') + value

    private fun paymentText(): String {
        val body = field("00", "01") + field("53", "068") + field("54", "25.50") + field("58", "BO") +
            field("59", "TIENDA PRUEBA") + field("60", "LA PAZ") + "6304"
        return body + QrContent.crc16(body)
    }

    private fun render(text: String, inverted: Boolean = false): Triple<Int, Int, IntArray> {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 300, 300)
        val dark = if (inverted) -1 else 0xFF000000.toInt()
        val light = if (inverted) 0xFF000000.toInt() else -1
        val pixels = IntArray(300 * 300) { if (matrix.get(it % 300, it / 300)) dark else light }
        return Triple(300, 300, pixels)
    }

    @Test
    fun `lee un QR normal e invertido`() {
        for (inverted in listOf(false, true)) {
            val (width, height, pixels) = render("https://ejemplo.test/pago", inverted)
            assertEquals("https://ejemplo.test/pago", QrReader.decode(width, height, pixels))
        }
        assertNull(QrReader.decode(100, 100, IntArray(100 * 100) { -1 }))
    }

    @Test
    fun `el CRC coincide con el valor de referencia`() {
        assertEquals("29B1", QrContent.crc16("123456789"))
    }

    @Test
    fun `muestra los datos de un QR de pago EMVCo`() {
        val payment = assertIs<QrContent.Payment>(QrContent.parse(paymentText()))
        assertEquals("TIENDA PRUEBA", payment.merchant)
        assertEquals("25.50", payment.amount)
        assertEquals("BOB (bolivianos)", payment.currency)
        assertTrue(payment.intact)

        val altered = paymentText().replace("25.50", "99.50")
        assertFalse(assertIs<QrContent.Payment>(QrContent.parse(altered)).intact)
    }

    @Test
    fun `encuentra el destino real de un enlace`() {
        fun host(url: String) = assertIs<QrContent.Link>(QrContent.parse(url)).host
        assertEquals("evil.test", host("https://bcp.com.bo@evil.test/login"))
        assertEquals("evil.test", host("HTTPS://EVIL.test:8443\\@bcp.com.bo"))
        assertEquals("www.ejemplo.test", host("www.ejemplo.test/a?b=1"))
        assertTrue(host("https://bancounión.test").startsWith("xn--"))
    }

    @Test
    fun `advierte trucos visibles`() {
        val link = assertIs<QrContent.Link>(QrContent.parse("http://192.168.1.5/x"))
        assertEquals(2, link.warnings.size)
        assertEquals(1, assertIs<QrContent.Link>(QrContent.parse("https://bit.ly/abc")).warnings.size)
        assertTrue(assertIs<QrContent.Link>(QrContent.parse("https://ejemplo.test")).warnings.isEmpty())
    }

    @Test
    fun `lo demas no se puede verificar`() {
        assertIs<QrContent.Other>(QrContent.parse("a8Fk29+Qz/==|71A9"))
        assertIs<QrContent.Other>(QrContent.parse("intent://pagar#Intent;end"))
        assertIs<QrContent.Other>(QrContent.parse("000201-no-es-emv"))
        assertEquals("ejemplo.test", QrContent.findLink("Paga aquí: https://ejemplo.test/p.")?.host)
        assertNull(QrContent.findLink("sin enlaces"))
    }
}
