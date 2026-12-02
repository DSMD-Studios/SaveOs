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
    fun `servicios globales oficiales se permiten`() {
        assertVerdict(Verdict.ALLOW, *Brands.global.flatMap { it.domains }.toTypedArray())
        assertVerdict(Verdict.ALLOW, "www.paypal.com", "login.microsoftonline.com", "teams.microsoft.com", "mail.google.com")
    }

    @Test
    fun `bloquea servicios globales usados como senuelo`() {
        assertVerdict(Verdict.BLOCK, "paypal.com.verificar-cuenta.xyz", "www.microsoft.com.seguro-login.net")
    }

    @Test
    fun `avisa de imitaciones de servicios globales`() {
        assertVerdict(
            Verdict.SUSPICIOUS,
            "paypal-secure.com", "paypa1.com", "netflix-premio.xyz", "google-login.com", "facebook-soporte.net",
            "whatsapp-premio.top", "dhl-entrega.com", "fedex-seguimiento.xyz", "amazon-premio.shop",
            "microsoft-cuenta.com", "mercadolibre-premio.com.bo", "icloud-desbloqueo.net",
        )
    }

    @Test
    fun `no marca dominios legitimos de servicios globales`() {
        assertVerdict(
            Verdict.ALLOW,
            "googleapis.com", "fonts.googleapis.com", "googleusercontent.com", "mercadolibre.com.bo",
            "mercadolibre.com.ar", "amazonaws.com", "bucket.s3.amazonaws.com", "upstream.com", "cdn.cups.com",
            "dhlogistica.com", "microsoftedge.com", "appleinsider.com", "tracking.ejemplo.com",
        )
    }

    @Test
    fun `una lista de amenazas sigue bloqueando alojamiento de usuarios de plataformas grandes`() {
        val strict = Detector(Blocklist(listOf("malo.s3.amazonaws.com", "malo.googleapis.com")))
        assertEquals(Verdict.BLOCK, strict.evaluate("malo.s3.amazonaws.com").verdict)
        assertEquals(Verdict.BLOCK, strict.evaluate("malo.googleapis.com").verdict)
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
