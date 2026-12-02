package dev.escudo.core

import java.security.MessageDigest

/**
 * Huella de un QR de pago: un hash que identifica el QR (o la cuenta que cobra) sin guardar su contenido.
 * Sirve para saber si el QR que escaneas hoy es el mismo que guardaste: si alguien pega el suyo encima,
 * la huella cambia aunque el QR parezca igual.
 */
object QrFingerprint {

    /**
     * @return el SHA-256 en hexadecimal, o null si no es un pago que se pueda fijar.
     * - Opaco (Yape): todo el contenido. Si el emisor renueva el QR, la huella cambia.
     * - EMVCo: solo los datos de la cuenta (no el monto), así un mismo comercio con otro monto sigue siendo el mismo.
     *   Un QR dinámico, cuya cuenta incluye una referencia distinta en cada cobro, no sirve para guardarse.
     */
    fun of(content: QrContent, raw: String): String? = when (content) {
        is QrContent.Opaque -> sha256("opaco|" + raw.trim())
        is QrContent.Payment -> content.account?.takeIf { content.intact }?.let { sha256("emv|$it") }
        else -> null
    }

    /** Los primeros 8 caracteres en dos grupos ("A1B2 C3D4"), para que el usuario los compare a simple vista. */
    fun short(fingerprint: String): String = fingerprint.take(8).uppercase().chunked(4).joinToString(" ")

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}
