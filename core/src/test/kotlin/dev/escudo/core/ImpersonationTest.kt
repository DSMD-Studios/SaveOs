package dev.escudo.core

import kotlin.test.Test
import kotlin.test.assertEquals

class ImpersonationTest {
    private val detector = Detector(Blocklist(emptyList()))

    private fun assertVerdict(expected: Verdict, vararg hosts: String) {
        for (host in hosts) assertEquals(expected, detector.evaluate(host).verdict, host)
    }

    @Test
    fun `los dominios oficiales y sus subdominios se permiten`() {
        assertVerdict(Verdict.ALLOW, *Brands.bolivia.flatMap { it.domains }.toTypedArray())
        assertVerdict(Verdict.ALLOW, "www.bmsc.com.bo", "app.baneco.com.bo", "pagos.libelula.bo")
    }

    @Test
    fun `un dominio oficial gana a un falso positivo de la lista`() {
        val strict = Detector(Blocklist(listOf("bnb.com.bo")))
        assertEquals(Verdict.ALLOW, strict.evaluate("www.bnb.com.bo").verdict)
    }

    @Test
    fun `bloquea el dominio oficial usado como senuelo`() {
        assertVerdict(
            Verdict.BLOCK,
            "bcp.com.bo.verificar.xyz", "www.bnb.com.bo.seguro-login.com",
            "bancounion-com-bo.top", "bisa.com.cliente.net",
        )
    }

    @Test
    fun `avisa de nombres imitados`() {
        assertVerdict(
            Verdict.SUSPICIOUS,
            "asfi-renta.com", "asfirenta.com", "bancosol-clientes.com", "banc0sol.com", "bancofortalesa.com",
            "login-bnb.net", "banco-union.info", "tigomoney-premios.xyz", "yape.verificar-cuenta.site",
        )
    }

    @Test
    fun `no marca sitios populares`() {
        assertVerdict(
            Verdict.ALLOW,
            "www.google.com", "youtube.com", "wikipedia.org", "amazon.com", "netflix.com", "tiktok.com",
            "web.whatsapp.com", "open.spotify.com", "mercadolibre.com.bo", "github.com", "reddit.com",
            "boliviaentrega.com", "radiobolivia.bo", "store.app.google", "qr-code-generator.com",
            "myapp.io", "app.slack.com", "pagos.ejemplo.com", "ayuda.spotify.com", "cuenta.microsoft.com",
            "bolivia.com", "movil.claro.com.bo", "cdn.jsdelivr.net", "fonts.gstatic.com",
        )
    }

    @Test
    fun `no marca dominios legitimos parecidos`() {
        assertVerdict(
            Verdict.ALLOW,
            "airbnb.com", "www.airbnb.com.bo", "bnbchain.org", "urbanecology.org", "ibisa.com",
            "tienda.bisa.com.br", "viabcp.com", "libelulas.es", "mi.tigo.com.co", "yape.com.pe",
            "google.com", "facebook.com", "bancosantander.es",
        )
    }
}
