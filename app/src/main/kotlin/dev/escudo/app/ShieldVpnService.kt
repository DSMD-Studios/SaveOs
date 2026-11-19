package dev.escudo.app

import android.net.VpnService

/**
 * Esqueleto de la VPN local (solo DNS). Pendiente:
 *  - Builder().addAddress(..).addDnsServer(..).addRoute(<IP DNS falsa>, 32)
 *  - leer paquetes de la TUN, extraer QNAME con DnsParser, decidir con Detector
 *  - reenviar las permitidas por un socket protegido (protect()) a DNS cifrado
 *  - notificar bloqueos y guardar el registro local
 */
class ShieldVpnService : VpnService()
