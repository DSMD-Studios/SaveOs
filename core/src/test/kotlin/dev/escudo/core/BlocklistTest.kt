package dev.escudo.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BlocklistTest {

    @Test
    fun `descarta lineas que no son dominios`() {
        val parsed = Blocklist.parseLines(
            sequenceOf("com", "<html>", "http://malo.com/ruta", "0.0.0.0 Bueno-Malo.COM.", "# x")
        ).toList()
        assertEquals(listOf("bueno-malo.com"), parsed)
    }

    @Test
    fun `una lista externa no puede bloquear una plataforma entera`() {
        val list = Blocklist.build(
            Blocklist.parseExternal(sequenceOf("weebly.com", "estafa.weebly.com", "google.com"))
        )
        assertEquals(1, list.size)
        assertTrue(list.matches("estafa.weebly.com"))
        assertFalse(list.matches("otro.weebly.com"))
        assertFalse(list.matches("google.com"))
    }

    @Test
    fun `soporta muchas entradas y elimina duplicados`() {
        val domains = (1..5000).map { "sitio$it.test" }
        val list = Blocklist(domains + domains)
        assertEquals(5000, list.size)
        assertTrue(domains.all { list.matches(it) })
        assertFalse(list.matches("sitio5001.test"))
    }
}
