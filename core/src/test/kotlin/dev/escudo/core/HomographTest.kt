package dev.escudo.core

import java.net.IDN
import kotlin.test.Test
import kotlin.test.assertEquals

class HomographTest {
    private val detector = Detector(Blocklist(emptyList()))

    private fun verdict(unicodeHost: String) = detector.evaluate(IDN.toASCII(unicodeHost)).verdict

    @Test
    fun `los dominios con tildes y enie son normales`() {
        for (host in listOf("pequeño.com", "canción.bo", "mañana.net", "ñandú.org", "café-lápiz.com.bo")) {
            assertEquals(Verdict.ALLOW, verdict(host), host)
        }
    }

    @Test
    fun `un dominio en un solo alfabeto no latino es normal`() {
        for (host in listOf("пример.рф", "москва.ru", "δοκιμή.gr", "例え.jp")) {
            assertEquals(Verdict.ALLOW, verdict(host), host)
        }
    }

    @Test
    fun `avisa cuando se mezclan alfabetos`() {
        // La "а" es cirílica, el resto latino.
        for (host in listOf("pаypal.com", "gоogle.com", "gοogle.com")) {
            assertEquals(Verdict.SUSPICIOUS, verdict(host), host)
        }
    }

    @Test
    fun `avisa cuando una palabra latina se escribe solo con letras cirilicas parecidas`() {
        // "арре" cirílico, "соре" cirílico: se ven como palabras latinas.
        for (host in listOf("арре.com", "соре.net")) {
            assertEquals(Verdict.SUSPICIOUS, verdict(host), host)
        }
    }

    @Test
    fun `avisa si quitar las tildes revela una entidad protegida`() {
        for (host in listOf("bancosól.com", "asfi-rentá.com", "bancofortaleza-clientes.com".replace("a-", "á-"))) {
            assertEquals(Verdict.SUSPICIOUS, verdict(host), host)
        }
    }

    @Test
    fun `un punycode que no se puede decodificar es sospechoso`() {
        assertEquals(Verdict.SUSPICIOUS, detector.evaluate("xn--.com").verdict)
        assertEquals(Verdict.SUSPICIOUS, detector.evaluate("xn--a-.com").verdict)
    }
}
