package dev.escudo.core

/**
 * Plataformas donde cualquiera publica una página gratis y sin verificación. Un enlace ahí no dice nada sobre
 * quién lo hizo: puede ser un proyecto legítimo o una trampa, y las listas de amenazas no pueden bloquear
 * la plataforma entera. Solo se avisa; no se bloquea.
 */
object FreeHosting {
    private val platforms = setOf(
        "github.io", "gitlab.io", "pages.dev", "workers.dev", "netlify.app", "vercel.app", "web.app",
        "firebaseapp.com", "herokuapp.com", "glitch.me", "replit.app", "repl.co", "onrender.com", "surge.sh",
        "wixsite.com", "weebly.com", "blogspot.com", "wordpress.com", "000webhostapp.com", "infinityfreeapp.com",
        "ngrok-free.app", "ngrok.io", "trycloudflare.com", "webflow.io", "carrd.co", "notion.site",
        "framer.website", "sites.google.com",
    )

    /** @return la plataforma de alojamiento gratuito a la que pertenece [host], o null. */
    fun platform(host: String): String? {
        val h = host.lowercase().trimEnd('.')
        return platforms.firstOrNull { h == it || h.endsWith(".$it") }
    }
}
