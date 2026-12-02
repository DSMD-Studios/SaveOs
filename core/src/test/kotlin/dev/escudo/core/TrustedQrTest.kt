package dev.escudo.core

import java.util.Base64
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertIs

class TrustedQrTest {
    private fun field(id: String, value: String) = id + value.length.toString().padStart(2, '0') + value

    private fun emv(account: String = "bo.banco.tienda", name: String = "TIENDA JUAN", amount: String? = null): String {
        val body = field("00", "01") + field("26", field("00", account)) + field("53", "068") +
            (amount?.let { field("54", it) } ?: "") + field("58", "BO") + field("59", name) + field("60", "LA PAZ") + "6304"
        return body + QrContent.crc16(body)
    }

    private fun opaque(seed: Int): String {
        val random = Random(seed)
        val b64 = Base64.getEncoder()
        return b64.encodeToString(random.nextBytes(256)) + "|" + b64.encodeToString(random.nextBytes(24))
    }

    private fun fingerprint(raw: String) = QrFingerprint.of(QrContent.parse(raw), raw)

    // --- Huella -----------------------------------------------------------------------------------

    @Test
    fun `la huella de un QR opaco es estable y cambia con cualquier cambio`() {
        val qr = opaque(1)
        assertEquals(fingerprint(qr), fingerprint("  $qr\n"))                     // espacios alrededor no cuentan
        assertEquals(64, fingerprint(qr)?.length)
        assertNotEquals(fingerprint(qr), fingerprint(opaque(2)))
        val tampered = qr.replaceRange(10, 11, if (qr[10] == 'A') "B" else "A")
        assertNotEquals(fingerprint(qr), fingerprint(tampered))
    }

    @Test
    fun `la huella de un QR EMVCo identifica la cuenta y no el monto`() {
        assertEquals(fingerprint(emv()), fingerprint(emv(amount = "25.50")))
        assertEquals(fingerprint(emv(amount = "10.00")), fingerprint(emv(amount = "99.00")))
        assertNotEquals(fingerprint(emv()), fingerprint(emv(account = "bo.banco.otra")))
    }

    @Test
    fun `no hay huella para lo que no es un pago fijable`() {
        assertNull(fingerprint("https://ejemplo.test/pago"))
        assertNull(fingerprint("tel:+59171234567"))
        assertNull(fingerprint("texto cualquiera"))
        val damaged = emv().replace("TIENDA", "TIENDX")                           // el CRC ya no cuadra
        assertNull(fingerprint(damaged))
    }

    @Test
    fun `la huella corta se puede leer`() {
        assertEquals("A1B2 C3D4", QrFingerprint.short("a1b2c3d4e5f6"))
    }

    // --- Lista de QR confiables ------------------------------------------------------------------

    @Test
    fun `reconoce un QR guardado`() {
        val fp = fingerprint(emv())!!
        val saved = assertNotNull(TrustedQrs().plus(TrustedQrs.Entry(fp, "Tienda de Juan", "TIENDA JUAN")))
        assertEquals(TrustedQrs.Match.Same("Tienda de Juan"), saved.check(fp, "TIENDA JUAN"))
    }

    @Test
    fun `avisa si el mismo comercio cobra con otra cuenta`() {
        val original = fingerprint(emv())!!
        val saved = TrustedQrs().plus(TrustedQrs.Entry(original, "Tienda de Juan", "Tienda  Juan"))!!
        val swapped = fingerprint(emv(account = "bo.banco.estafador"))!!
        assertEquals(TrustedQrs.Match.SameNameOtherAccount("Tienda de Juan"), saved.check(swapped, "TIENDA JUAN"))
        assertEquals(TrustedQrs.Match.SameNameOtherAccount("Tienda de Juan"), saved.check(swapped, "tienda juán"))
    }

    @Test
    fun `un QR desconocido o de otro comercio no genera alarma de cambio`() {
        val saved = TrustedQrs().plus(TrustedQrs.Entry(fingerprint(emv())!!, "Tienda de Juan", "TIENDA JUAN"))!!
        val other = fingerprint(emv(account = "bo.banco.otra", name = "KIOSCO ANA"))!!
        assertEquals(TrustedQrs.Match.Unknown(1), saved.check(other, "KIOSCO ANA"))
        assertEquals(TrustedQrs.Match.Unknown(1), saved.check(fingerprint(opaque(3))!!, null))   // un opaco no trae nombre
        assertEquals(TrustedQrs.Match.Unknown(0), TrustedQrs().check("x", null))
    }

    @Test
    fun `quita, reemplaza y limita lo guardado`() {
        var list = TrustedQrs()
        list = list.plus(TrustedQrs.Entry("aa", "Uno", null))!!
        list = list.plus(TrustedQrs.Entry("aa", "Uno renombrado", null))!!       // misma huella: reemplaza
        assertEquals(listOf("Uno renombrado"), list.entries.map { it.label })
        assertTrue(list.minus("aa").entries.isEmpty())

        var full = TrustedQrs()
        repeat(TrustedQrs.MAX_ENTRIES) { full = full.plus(TrustedQrs.Entry("f$it", "QR $it", null))!! }
        assertNull(full.plus(TrustedQrs.Entry("nueva", "Otro", null)))
        assertNotNull(full.plus(TrustedQrs.Entry("f0", "Cambiado", null)))
    }

    @Test
    fun `limpia el nombre y rechaza uno vacio`() {
        val list = TrustedQrs().plus(TrustedQrs.Entry("aa", "  Mi\ntienda\u001F${"x".repeat(80)}  ", null))!!
        val label = list.entries.single().label
        assertTrue(label.length <= TrustedQrs.MAX_LABEL)
        assertTrue(label.none { it.isISOControl() || it == '\u001F' })
        assertNull(TrustedQrs().plus(TrustedQrs.Entry("bb", "  \n ", null)))
    }

    @Test
    fun `se guarda y se recupera sin perder datos`() {
        val entry = TrustedQrs.Entry("aa11", "Tienda de Juan", "TIENDA JUAN")
        assertEquals(entry, TrustedQrs.Entry.decode("aa11", entry.encode()))
        val noMerchant = TrustedQrs.Entry("bb22", "Yape de Ana", null)
        assertEquals(noMerchant, TrustedQrs.Entry.decode("bb22", noMerchant.encode()))
        assertNull(TrustedQrs.Entry.decode("cc", ""))
        assertNull(TrustedQrs.Entry.decode("", "algo"))
    }

    @Test
    fun `el contenido de un QR opaco no se confunde con un pago EMVCo`() {
        assertIs<QrContent.Opaque>(QrContent.parse(opaque(5)))
        assertIs<QrContent.Payment>(QrContent.parse(emv()))
    }
}
