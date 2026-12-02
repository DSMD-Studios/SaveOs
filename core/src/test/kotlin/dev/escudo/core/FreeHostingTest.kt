package dev.escudo.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FreeHostingTest {

    @Test
    fun `reconoce plataformas de alojamiento gratuito y sus subdominios`() {
        assertEquals("github.io", FreeHosting.platform("usuario.github.io"))
        assertEquals("netlify.app", FreeHosting.platform("mi-sitio.NETLIFY.app."))
        assertEquals("pages.dev", FreeHosting.platform("pages.dev"))
        assertEquals("sites.google.com", FreeHosting.platform("sites.google.com"))
    }

    @Test
    fun `no confunde dominios que solo terminan parecido`() {
        for (host in listOf("github.com", "evilgithub.io", "github.io.evil.test", "ejemplo.test", "vercel.com", "web.app.evil.test")) {
            assertNull(FreeHosting.platform(host), host)
        }
    }

    @Test
    fun `un enlace a un sitio alojado gratis avisa y uno normal no`() {
        val free = assertIs<QrContent.Link>(QrContent.parse("https://usuario.github.io/demo"))
        assertTrue(free.warnings.any { "alojado gratis" in it && "github.io" in it })
        assertTrue(assertIs<QrContent.Link>(QrContent.parse("https://ejemplo.test/demo")).warnings.isEmpty())
        assertTrue(assertIs<QrContent.Link>(QrContent.parse("https://github.com/usuario")).warnings.isEmpty())
    }

    @Test
    fun `un enlace escondido en un QR de otro tipo tambien avisa`() {
        val other = assertIs<QrContent.Other>(QrContent.parse("Mira el programa: https://usuario.pages.dev/inicio"))
        assertTrue(other.links.single().warnings.any { "alojado gratis" in it })
    }
}
