package dev.escudo.core

/**
 * Entidad protegida.
 * @param domains dominios oficiales; ellos y sus subdominios nunca se marcan.
 * @param distinctive nombres inconfundibles: basta que aparezcan en un dominio ajeno.
 * @param ambiguous nombres cortos o comunes: solo cuentan como palabra suelta junto a un término de riesgo.
 */
data class Brand(
    val name: String,
    val domains: List<String>,
    val distinctive: List<String> = emptyList(),
    val ambiguous: List<String> = emptyList(),
)

object Brands {
    val bolivia = listOf(
        Brand("Banco Nacional de Bolivia", listOf("bnb.com.bo"), ambiguous = listOf("bnb")),
        Brand(
            "Banco Mercantil Santa Cruz", listOf("bmsc.com.bo"),
            distinctive = listOf("mercantilsantacruz", "bancomercantil"), ambiguous = listOf("bmsc"),
        ),
        Brand("Banco BISA", listOf("bisa.com"), distinctive = listOf("bancobisa"), ambiguous = listOf("bisa")),
        Brand("Banco de Crédito BCP", listOf("bcp.com.bo"), ambiguous = listOf("bcp")),
        Brand("Banco Unión", listOf("bancounion.com.bo"), distinctive = listOf("bancounion"), ambiguous = listOf("yasta")),
        Brand("Banco Económico", listOf("baneco.com.bo"), ambiguous = listOf("baneco")),
        Brand("Banco Ganadero", listOf("bg.com.bo"), distinctive = listOf("bancoganadero")),
        Brand("BancoSol", listOf("bancosol.com.bo"), distinctive = listOf("bancosol"), ambiguous = listOf("altoke")),
        Brand("Banco FIE", listOf("bancofie.com.bo"), distinctive = listOf("bancofie")),
        Brand("Banco Prodem", listOf("prodem.bo"), ambiguous = listOf("prodem")),
        Brand("Banco Fortaleza", listOf("bancofortaleza.com.bo"), distinctive = listOf("bancofortaleza")),
        Brand("BDP", listOf("bdp.com.bo"), ambiguous = listOf("bdp")),
        Brand("Banco Ecofuturo", listOf("bancoecofuturo.com.bo"), distinctive = listOf("bancoecofuturo")),
        Brand("Bancomunidad", listOf("bco.com.bo"), distinctive = listOf("bancomunidad")),
        Brand("Yape", listOf("yape.com.bo"), ambiguous = listOf("yape")),
        Brand("Tigo Money", listOf("tigo.com.bo"), distinctive = listOf("tigomoney"), ambiguous = listOf("tigo")),
        Brand("Red Enlace", listOf("redenlace.com.bo"), distinctive = listOf("redenlace")),
        Brand("Libélula", listOf("libelula.bo"), ambiguous = listOf("libelula")),
        Brand("Banco Central de Bolivia", listOf("bcb.gob.bo"), ambiguous = listOf("bcb")),
        Brand("ASFI", listOf("asfi.gob.bo"), ambiguous = listOf("asfi")),
    )

    /**
     * Servicios globales que más se suplantan. Se listan sus dominios propios conocidos para no marcarlos;
     * los nombres con muchos dominios legítimos (Google, Microsoft, Mercado Libre...) van como ambiguos,
     * así que solo avisan junto a un término de riesgo ("google-login.com").
     */
    val global = listOf(
        Brand("Google", listOf("google.com", "gmail.com", "gstatic.com", "youtube.com"), ambiguous = listOf("google", "gmail")),
        Brand("Facebook", listOf("facebook.com", "fb.com", "fbcdn.net", "facebook.net", "facebookmail.com", "messenger.com"), distinctive = listOf("facebook")),
        Brand("Instagram", listOf("instagram.com", "cdninstagram.com", "instagr.am"), distinctive = listOf("instagram")),
        Brand("WhatsApp", listOf("whatsapp.com", "whatsapp.net", "wa.me"), distinctive = listOf("whatsapp")),
        Brand("Microsoft", listOf("microsoft.com", "microsoftonline.com", "live.com", "office.com", "office365.com", "outlook.com", "windows.com", "msn.com"), ambiguous = listOf("microsoft", "outlook")),
        Brand("Apple", listOf("apple.com", "icloud.com"), ambiguous = listOf("apple", "icloud")),
        Brand("PayPal", listOf("paypal.com", "paypal.me", "paypalobjects.com", "paypal-community.com"), distinctive = listOf("paypal")),
        Brand("Amazon", listOf("amazon.com"), ambiguous = listOf("amazon")),
        Brand("Netflix", listOf("netflix.com", "nflxext.com", "nflxvideo.net"), distinctive = listOf("netflix")),
        Brand("Mercado Libre", listOf("mercadolibre.com", "mercadopago.com"), ambiguous = listOf("mercadolibre", "mercadopago")),
        Brand("DHL", listOf("dhl.com"), ambiguous = listOf("dhl")),
        Brand("FedEx", listOf("fedex.com"), distinctive = listOf("fedex")),
        Brand("UPS", listOf("ups.com"), ambiguous = listOf("ups")),
    )

    val all = bolivia + global
}
