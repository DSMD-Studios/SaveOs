package dev.escudo.core

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.awt.image.BufferedImage
import java.io.File
import java.util.Base64
import javax.imageio.ImageIO
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Laboratorio de QR de demostración: cada uno "dice" una cosa y por dentro hace otra, y SaveOs debe mostrar lo que
 * realmente hace. Todo es inofensivo: dominios `.test` (nunca resuelven), acciones sin efecto y datos inventados.
 * La prueba genera las imágenes en `build/demo-qr/` (copiadas a `docs/demo-qr/`), las lee de vuelta como lo haría
 * la cámara y comprueba la clasificación de punta a punta.
 */
class DemoQrTest {
    private val outDir = File("build/demo-qr").apply { mkdirs() }

    private fun field(id: String, value: String) = id + value.length.toString().padStart(2, '0') + value

    private fun emvPayment(account: String, link: String? = null): String {
        val template = field("00", "bo.demo") + field("01", account) + (link?.let { field("02", it) } ?: "")
        val body = field("00", "01") + field("26", template) + field("53", "068") + field("58", "BO") +
            field("59", "TIENDA DEMO") + field("60", "LA PAZ") + "6304"
        return body + QrContent.crc16(body)
    }

    private fun opaqueLookalike(): String {
        val random = Random(7)
        val b64 = Base64.getEncoder()
        return b64.encodeToString(random.nextBytes(256)) + "|" + b64.encodeToString(random.nextBytes(24))
    }

    private fun render(text: String): BufferedImage {
        val size = 640
        val hints = mapOf(
            EncodeHintType.MARGIN to 4,
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
        return BufferedImage(size, size, BufferedImage.TYPE_INT_RGB).also { image ->
            for (y in 0 until size) for (x in 0 until size) image.setRGB(x, y, if (matrix.get(x, y)) 0x000000 else 0xFFFFFF)
        }
    }

    /** Guarda la imagen y la lee como lo haría la cámara; el texto leído debe ser idéntico al original. */
    private fun scan(name: String, payload: String): QrContent {
        val image = render(payload)
        ImageIO.write(image, "png", File(outDir, "$name.png"))
        val pixels = IntArray(image.width * image.height) { image.getRGB(it % image.width, it / image.width) }
        assertEquals(payload, QrReader.decode(image.width, image.height, pixels), "$name: la lectura no coincide")
        return QrContent.parse(payload)
    }

    private val detector = Detector(Blocklist(emptyList()))

    @Test
    fun `01 el enlace que esconde su destino detras de una arroba`() {
        val link = assertIs<QrContent.Link>(scan("01-enlace-con-arroba", "https://bg.com.bo@ejemplo.test/login"))
        assertEquals("ejemplo.test", link.host)                       // el destino real, no el banco del principio
        assertTrue(link.warnings.any { "@" in it })
    }

    @Test
    fun `02 el pago que lleva un enlace escondido en un campo`() {
        val payment = assertIs<QrContent.Payment>(scan("02-pago-con-enlace-escondido", emvPayment("CUENTA-1", "https://cobros.ejemplo.test/ref")))
        assertTrue(payment.intact)                                    // el CRC es válido: el pago "parece" normal
        assertEquals(listOf("cobros.ejemplo.test"), payment.links.map { it.host })
    }

    @Test
    fun `03 el enlace escondido dentro de datos codificados`() {
        val hidden = Base64.getEncoder().encodeToString("https://premio.ejemplo.test/ganaste-un-premio".toByteArray())
        val other = assertIs<QrContent.Other>(scan("03-enlace-en-base64", hidden))
        assertEquals(listOf("premio.ejemplo.test"), other.links.map { it.host })
        assertTrue(other.links.single().warnings.any { "codificados" in it })
    }

    @Test
    fun `04 el codigo de servicio USSD`() {
        val action = assertIs<QrContent.Action>(scan("04-codigo-ussd", "tel:*#06#"))     // inofensivo: solo muestra el IMEI
        assertEquals(QrContent.Severity.DANGER, action.severity)
    }

    @Test
    fun `05 la red Wi-Fi abierta`() {
        val action = assertIs<QrContent.Action>(scan("05-wifi-abierta", "WIFI:T:nopass;S:Red-de-Prueba;;"))
        assertEquals(QrContent.Severity.CAUTION, action.severity)
        assertTrue("abierta" in action.detail)
    }

    @Test
    fun `06 la orden interna de abrir una app`() {
        val action = assertIs<QrContent.Action>(scan("06-intent-interno", "intent://scan/#Intent;scheme=demo;end"))
        assertEquals(QrContent.Severity.DANGER, action.severity)
    }

    @Test
    fun `07 el enlace que imita a un banco`() {
        val link = assertIs<QrContent.Link>(scan("07-imitacion-de-banco", "https://bancosol-clientes.ejemplo.test/acceso"))
        assertEquals(Verdict.SUSPICIOUS, detector.evaluate(link.host).verdict)
    }

    @Test
    fun `08 el QR de una tienda cambiado por otro con el mismo nombre`() {
        val originalText = emvPayment("CUENTA-ORIGINAL")
        val swappedText = emvPayment("CUENTA-DEL-ESTAFADOR")
        val original = assertIs<QrContent.Payment>(scan("08a-tienda-original", originalText))
        val swapped = assertIs<QrContent.Payment>(scan("08b-tienda-cambiada", swappedText))
        assertEquals(original.merchant, swapped.merchant)             // a simple vista son idénticos
        val originalPrint = QrFingerprint.of(original, originalText)!!
        val swappedPrint = QrFingerprint.of(swapped, swappedText)!!
        assertNotEquals(originalPrint, swappedPrint)

        val saved = TrustedQrs().plus(TrustedQrs.Entry(originalPrint, "Mi tienda", original.merchant))!!
        assertEquals(TrustedQrs.Match.Same("Mi tienda"), saved.check(originalPrint, original.merchant))
        assertEquals(TrustedQrs.Match.SameNameOtherAccount("Mi tienda"), saved.check(swappedPrint, swapped.merchant))
    }

    @Test
    fun `09 el QR con la forma de un pago opaco pero sin ninguna garantia`() {
        val opaque = assertIs<QrContent.Opaque>(scan("09-opaco-sintetico", opaqueLookalike()))
        assertEquals(256, opaque.dataBytes)                           // reconocer la forma no prueba que sea auténtico
    }

    // --- Segundo lote: QR para probar todos los veredictos (11 en adelante) --------------------------------

    private val withBlocklist = Detector(Blocklist.build(sequenceOf("example.net")))

    private fun link(name: String, url: String) = assertIs<QrContent.Link>(scan(name, url))

    private fun action(name: String, text: String) = assertIs<QrContent.Action>(scan(name, text))

    @Test
    fun `11 enlace normal y seguro`() {
        val link = link("11-enlace-normal", "https://example.org/")
        assertTrue(link.warnings.isEmpty())
        assertEquals(Verdict.ALLOW, detector.evaluate(link.host).verdict)
    }

    @Test
    fun `12 enlace sin conexion segura`() {
        assertTrue(link("12-enlace-http", "http://ejemplo.test/oferta").warnings.any { "https" in it })
    }

    @Test
    fun `13 enlace que apunta a un numero IP`() {
        assertTrue(link("13-enlace-ip", "http://192.0.2.10/login").warnings.any { "IP" in it })
    }

    @Test
    fun `14 enlace acortado`() {
        assertTrue(link("14-acortador", "https://bit.ly/saveos-demo").warnings.any { "acortador" in it })
    }

    @Test
    fun `15 enlace que lleva otro enlace dentro`() {
        val link = link("15-redireccion", "https://ejemplo.test/ir?destino=https://otro.ejemplo.test/")
        assertTrue(link.warnings.any { "otra dirección" in it })
    }

    @Test
    fun `16 sitio alojado gratis`() {
        assertTrue(link("16-hosting-gratis", "https://mi-tienda-demo.netlify.app/").warnings.any { "gratis" in it })
    }

    @Test
    fun `17 dominio que esta en la lista de amenazas`() {
        val link = link("17-lista-de-amenazas", "https://example.net/promo")
        assertEquals(Verdict.BLOCK, withBlocklist.evaluate(link.host).verdict)
    }

    @Test
    fun `18 el dominio oficial usado como senuelo`() {
        val link = link("18-senuelo-oficial", "https://bcp.com.bo.verificar.ejemplo.test/")
        assertEquals(Verdict.BLOCK, detector.evaluate(link.host).verdict)
    }

    @Test
    fun `19 dominio con letras de otro alfabeto`() {
        val link = link("19-homografo", "https://bаncosol.com.bo/")        // la "a" es cirílica
        assertTrue(link.host.startsWith("xn--") || "xn--" in link.host)
        assertNotEquals(Verdict.ALLOW, detector.evaluate(link.host).verdict)
    }

    @Test
    fun `20 banco oficial no se marca`() {
        val link = link("20-banco-oficial", "https://www.bancosol.com.bo/")
        assertEquals(Verdict.ALLOW, detector.evaluate(link.host).verdict)
    }

    @Test
    fun `21 mensaje a un numero corto`() {
        val action = action("21-sms-numero-corto", "sms:7777?body=SI")
        assertEquals(QrContent.Severity.CAUTION, action.severity)
        assertTrue("corto" in action.detail)
    }

    @Test
    fun `22 correo preparado`() {
        assertEquals(QrContent.Severity.CAUTION, action("22-correo", "mailto:soporte@ejemplo.test").severity)
    }

    @Test
    fun `23 contacto para agregar`() {
        val text = "MECARD:N:Soporte Demo;TEL:70000000;URL:https://contacto.ejemplo.test/;;"
        assertEquals(QrContent.Severity.CAUTION, action("23-contacto", text).severity)
    }

    @Test
    fun `24 pago en criptomonedas`() {
        val text = "bitcoin:bc1qdemo0000000000000000000000000000000?amount=0.01"
        assertEquals(QrContent.Severity.CAUTION, action("24-cripto", text).severity)
    }

    @Test
    fun `25 codigo javascript`() {
        assertEquals(QrContent.Severity.DANGER, action("25-javascript", "javascript:alert(1)").severity)
    }

    @Test
    fun `26 tienda de apps`() {
        assertEquals(QrContent.Severity.CAUTION, action("26-tienda-de-apps", "market://details?id=demo.app").severity)
    }

    @Test
    fun `27 texto sin nada que revisar`() {
        val other = assertIs<QrContent.Other>(scan("27-texto-simple", "Mesa 12 - Bienvenidos"))
        assertTrue(other.links.isEmpty())
    }

    @Test
    fun `28 ubicacion en el mapa`() {
        assertEquals(QrContent.Severity.INFO, action("28-ubicacion", "geo:-16.5000,-68.1500").severity)
    }

    @Test
    fun `29 pago correcto sin enlaces`() {
        val payment = assertIs<QrContent.Payment>(scan("29-pago-correcto", emvPayment("CUENTA-LIMPIA")))
        assertTrue(payment.intact)
        assertTrue(payment.links.isEmpty())
    }

    @Test
    fun `30 pago alterado con el control roto`() {
        val altered = emvPayment("CUENTA-LIMPIA").replace("TIENDA DEMO", "TIENDA DEMX")
        assertTrue(!assertIs<QrContent.Payment>(scan("30-pago-alterado", altered)).intact)
    }

    @Test
    fun `31 wifi con clave`() {
        val action = action("31-wifi-con-clave", "WIFI:T:WPA;S:Red-Local;P:clave-de-prueba;;")
        assertEquals(QrContent.Severity.CAUTION, action.severity)
    }

    @Test
    fun `32 llamada normal`() {
        assertEquals(QrContent.Severity.CAUTION, action("32-llamada", "tel:+59170000000").severity)
    }

    @Test
    fun `33 mensaje con enlace dentro`() {
        val other = assertIs<QrContent.Other>(scan("33-texto-con-enlace", "Gana un premio entrando a http://premio.ejemplo.test/ hoy"))
        assertEquals(listOf("premio.ejemplo.test"), other.links.map { it.host })
    }

    /**
     * QR de la página de demostración (`demo-web/`). Solo se genera si defines la variable de entorno
     * DEMO_SITE_URL con la dirección publicada; si no, no hace nada.
     */
    @Test
    fun `10 QR del sitio de demostracion`() {
        val url = System.getenv("DEMO_SITE_URL")?.trim().orEmpty()
        if (url.isEmpty()) return
        val link = assertIs<QrContent.Link>(scan("10-sitio-demo", url))
        println("QR del sitio: ${link.warnings}")
    }
}
