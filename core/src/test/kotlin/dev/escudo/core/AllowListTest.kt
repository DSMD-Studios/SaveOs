package dev.escudo.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AllowListTest {

    @Test
    fun `una excepcion temporal caduca`() {
        var now = 1000L
        val allow = AllowList()
        val detector = Detector(Blocklist(listOf("malo.com")), allow, clock = { now })
        allow.allow("malo.com", until = 2000)
        assertEquals(Verdict.ALLOW, detector.evaluate("www.malo.com").verdict)
        now = 2000
        assertEquals(Verdict.BLOCK, detector.evaluate("www.malo.com").verdict)
        assertTrue(allow.active(now).isEmpty())
    }

    @Test
    fun `permitir un subdominio no permite el dominio padre`() {
        val allow = AllowList()
        allow.allow("Pago.Malo.com.", AllowList.FOREVER)
        assertTrue(allow.isAllowed("pago.malo.com", 0))
        assertTrue(allow.isAllowed("x.pago.malo.com", 0))
        assertFalse(allow.isAllowed("malo.com", 0))
        allow.remove("pago.malo.com")
        assertFalse(allow.isAllowed("pago.malo.com", 0))
    }

    @Test
    fun `no repite avisos dentro de la ventana`() {
        val throttle = Throttle(windowMs = 100)
        assertTrue(throttle.tryAcquire("a", 0))
        assertFalse(throttle.tryAcquire("a", 99))
        assertTrue(throttle.tryAcquire("b", 99))
        assertTrue(throttle.tryAcquire("a", 100))
        throttle.forget("a")
        assertTrue(throttle.tryAcquire("a", 101))
    }
}
