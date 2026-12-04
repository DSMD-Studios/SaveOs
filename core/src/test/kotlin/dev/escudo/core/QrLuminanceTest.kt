package dev.escudo.core

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Lectura de fotogramas de cámara (plano Y), como los entrega CameraX. */
class QrLuminanceTest {
    private val size = 400

    /** Dibuja el QR como luminancia de 8 bits; [stride] mayor que el ancho simula el relleno de la cámara. */
    private fun frame(text: String, stride: Int = size, inverted: Boolean = false): ByteArray {
        val hints = mapOf(EncodeHintType.MARGIN to 4, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M)
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
        val data = ByteArray(stride * size) { 0x7F }                    // el relleno no es parte de la imagen
        for (y in 0 until size) for (x in 0 until size) {
            val dark = matrix.get(x, y) != inverted
            data[y * stride + x] = if (dark) 0 else 0xFF.toByte()
        }
        return data
    }

    @Test
    fun `lee un fotograma sin relleno`() {
        assertEquals("https://example.org/", QrReader.decodeLuminance(frame("https://example.org/"), size, size, size))
    }

    @Test
    fun `lee un fotograma con relleno al final de cada fila`() {
        val data = frame("tel:*#06#", stride = size + 48)
        assertEquals("tel:*#06#", QrReader.decodeLuminance(data, size + 48, size, size))
    }

    @Test
    fun `acepta la ultima fila sin relleno`() {
        val stride = size + 48
        val data = frame("geo:-16.5,-68.15", stride).copyOf(stride * size - 48)
        assertEquals("geo:-16.5,-68.15", QrReader.decodeLuminance(data, stride, size, size))
    }

    @Test
    fun `lee un QR claro sobre fondo oscuro`() {
        val data = frame("https://example.org/", inverted = true)
        assertEquals("https://example.org/", QrReader.decodeLuminance(data, size, size, size))
    }

    @Test
    fun `un fotograma sin QR devuelve null`() {
        assertNull(QrReader.decodeLuminance(ByteArray(size * size) { 0x80.toByte() }, size, size, size))
    }

    @Test
    fun `medidas invalidas devuelven null`() {
        assertNull(QrReader.decodeLuminance(ByteArray(10), 5, 10, 10))
        assertNull(QrReader.decodeLuminance(ByteArray(10), 10, 0, 10))
    }
}
