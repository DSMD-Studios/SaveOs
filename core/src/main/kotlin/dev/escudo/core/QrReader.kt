package dev.escudo.core

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

/** Lee un código QR de una imagen en memoria. No usa red. */
object QrReader {
    private val hints = mapOf(
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.CHARACTER_SET to "UTF-8",
    )

    /** @param pixels ARGB por filas. @return el texto del QR, o null si no se encuentra ninguno. */
    fun decode(width: Int, height: Int, pixels: IntArray): String? {
        val source = RGBLuminanceSource(width, height, pixels)
        return read(source) ?: read(source.invert())            // QR claro sobre fondo oscuro
    }

    /**
     * Lee un fotograma de cámara: el plano de luminancia (Y) en 8 bits.
     * @param rowStride bytes por fila en [luma]; puede ser mayor que [width] por relleno.
     */
    fun decodeLuminance(luma: ByteArray, rowStride: Int, width: Int, height: Int): String? {
        if (width <= 0 || height <= 0 || rowStride < width) return null
        val needed = rowStride * height
        // Algunos teléfonos entregan la última fila sin su relleno.
        val data = if (luma.size >= needed) luma else luma.copyOf(needed)
        val source = PlanarYUVLuminanceSource(data, rowStride, height, 0, 0, width, height, false)
        return read(source) ?: read(source.invert())
    }

    private fun read(source: LuminanceSource): String? = try {
        QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), hints).text
    } catch (e: ReaderException) {
        null
    }
}
