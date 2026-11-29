package dev.escudo.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ListSearchTest {

    @Test
    fun `entiende dominios, enlaces y dominios desactivados`() {
        assertEquals("malo.com", ListSearch.hostFrom("  https://Malo.com/ruta?a=1 "))
        assertEquals("pago.malo.com", ListSearch.hostFrom("pago.malo[.]com"))
        assertNull(ListSearch.hostFrom("hola"))
        assertNull(ListSearch.hostFrom("dos palabras.com"))
    }

    @Test
    fun `encuentra la entrada que cubre al dominio`() {
        val entries = sequenceOf("otro.net", "malo.com")
        assertEquals("malo.com", ListSearch.findEntry("a.b.malo.com", entries))
        assertNull(ListSearch.findEntry("nomalo.com", entries))
    }

    @Test
    fun `toma muestras repartidas`() {
        val entries = (0 until 100).map { "d$it.test" }.asSequence()
        assertEquals(listOf("d12.test", "d37.test", "d62.test", "d87.test"), ListSearch.sample(entries, 100, 4))
        assertEquals(listOf("a.test"), ListSearch.sample(sequenceOf("a.test"), 1, 5))
    }

    @Test
    fun `desactiva el dominio para mostrarlo`() {
        assertEquals("pago.malo[.]com", ListSearch.defang("pago.malo.com"))
    }
}
