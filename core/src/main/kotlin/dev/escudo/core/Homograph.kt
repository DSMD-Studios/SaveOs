package dev.escudo.core

import java.net.IDN
import java.text.Normalizer

/**
 * Análisis de dominios internacionales (xn--). Un dominio con ñ o tilde es normal en español;
 * lo sospechoso es que mezcle alfabetos o que escriba una palabra latina con letras de otro alfabeto.
 */
object Homograph {

    /** Cirílicas y griegas que en pantalla son indistinguibles de una letra latina. */
    private const val LOOKALIKES = "асеорхуіјѕԁԛѡӏοανρτιυκ"

    /**
     * Letras del host ya decodificado, o null si algún `xn--` no se puede decodificar.
     * `IDN.toUnicode` no lanza error con una etiqueta inválida: la devuelve igual, y así se detecta.
     */
    fun decode(host: String): String? {
        val labels = host.split('.').map { label ->
            if (!label.startsWith("xn--")) return@map label
            val decoded = try {
                IDN.toUnicode(label)
            } catch (e: IllegalArgumentException) {
                return null
            }
            if (decoded.startsWith("xn--")) return null
            decoded
        }
        return labels.joinToString(".")
    }

    /** Motivo de la sospecha, o null si el dominio internacional parece normal. */
    fun suspicion(unicodeHost: String): String? {
        for (label in unicodeHost.split('.')) {
            val letters = label.filter { it.isLetter() }
            if (letters.isEmpty()) continue
            val scripts = letters.map { scriptGroup(it) }.toSet()
            if (scripts.size > 1) return "Mezcla alfabetos distintos en una misma palabra"
            if (scripts.single() != Character.UnicodeScript.LATIN && letters.all { it in LOOKALIKES }) {
                return "Usa letras de otro alfabeto que parecen latinas"
            }
        }
        return null
    }

    /** Han, hiragana y katakana se escriben juntos en japonés: cuentan como un solo alfabeto. */
    private fun scriptGroup(c: Char): Character.UnicodeScript = when (val script = Character.UnicodeScript.of(c.code)) {
        Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA -> Character.UnicodeScript.HAN
        else -> script
    }

    /** El host sin tildes ni diacríticos ("bancosól.com" -> "bancosol.com"), para compararlo con las marcas. */
    fun fold(unicodeHost: String): String =
        Normalizer.normalize(unicodeHost, Normalizer.Form.NFD).filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
}
