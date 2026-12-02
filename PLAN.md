# Plan de lo faltante

Alcance: Android, todo local, sin servidores. Compilación en Docker.
Estado revisado el 2026-12-01 contra el historial de git.

## Hecho

- **VPN local de filtrado DNS** (`ShieldVpnService`, `TunSession`): paquetes IPv4/UDP, NXDOMAIN para bloqueados,
  reenvío por DNS cifrado (DoH) con respaldo, y las listas se cargan antes de abrir la VPN.
- **Listas**: base propia + URLhaus + Phishing.Database, descarga periódica (WorkManager), copia solo si la
  respuesta es válida (`minEntries`), lista compacta por hashes.
- **Excepciones y registro local**: notificación al bloquear con "Permitir 10 min / siempre", historial de
  bloqueos y excepciones guardados solo en el teléfono, con opción de borrarlos. (Se hizo con archivos y
  preferencias, no con Room.)
- **Heurísticas**: imitaciones de entidades de Bolivia y de servicios globales, dominio oficial como señuelo,
  nombres parecidos, dominios internacionales (mezcla de alfabetos, letras parecidas, tildes que ocultan una marca).
- **Caché de respuestas DNS** (`DnsCache`): solo en memoria, TTL de la respuesta con tope de 5 min, detector y
  revisión de alias aplicados antes y después de la caché.
- **Revisión de QR ampliada**: reconoce el QR opaco tipo Yape, acciones del teléfono (intent, USSD, SMS, Wi-Fi...),
  enlaces escondidos (campos de pago, base64, texto) y redirecciones dentro de un enlace.
- **QR de pago confiables**: huella SHA-256 (`QrFingerprint`, `TrustedQrs`); avisa si el mismo comercio cobra con otra
  cuenta. Guardado solo local.
- **Alias (CNAME)**: se revisan en la respuesta y se bloquea si apuntan a un dominio de las listas.
- **UI Compose**: estado, historial, validar enlace a mano, listas, revisión de QR y detalle de avisos.
- **CI**: tests de `:core` y `:app`, lint y APK debug, con caché de Gradle.

## Pendiente — fiabilidad de la VPN

1. **DNS sobre TCP**: hoy se descarta (solo UDP/53). Implica reconstruir TCP sobre la TUN, o forzar respuestas
   truncadas (TC) para que el cliente pase a UDP con EDNS más pequeño. Evaluar cuál.
2. **Bypass conocido** (documentado en el README): DNS privado de Android y apps con DoH/DoT propio.

## Pendiente — detección

3. Más listas públicas. OpenPhish (feed comunitario) y PhishTank (CC BY-SA, clave opcional) no se añadieron:
   su licencia de uso no está clara para una app distribuida; hay que leer sus términos oficiales primero.
   Además publican URLs completas, no dominios, y habría que extraer el host.
4. Edad del dominio (RDAP): decisión abierta, implica una consulta externa.
5. Más marcas: ampliar `Brands.global` según lo que se vea en el uso real (TikTok, bancos de otros países...).

## Pendiente — calidad y distribución

6. Tests que necesitan Android (`ListRepository`, el bucle de `TunSession`): requieren Robolectric o un teléfono.
   La lógica de decisión ya se prueba en `:core` (`DnsFilter`) y el respaldo DoH en `:app`.
7. **Firma release** con keystore como secreto del repo.
8. **Privacidad**: política documentada (el registro nunca sale del teléfono).
9. **Pruebas en teléfono real**: batería, conflictos con otra VPN, falsos positivos, tiempo de arranque.
10. Revisar el tipo de servicio en primer plano (`SYSTEM_EXEMPTED`) si se publica en Google Play.

## Siguiente — QR de pago

- **Comprobar si el QR de Yape cambia al renovarse**: la huella del QR opaco usa todo el contenido; si cambia, el usuario
  tiene que volver a guardarlo. Falta una segunda captura de la misma cuenta en otro momento para saberlo.
- **EMVCo estricto**: rechazar campos repetidos (hoy gana el último), datos sobrantes y comisiones añadidas.
  Falta una muestra de QR de otro banco para saber cuáles usan EMVCo.

## Opcional / más adelante
- Aviso al conectarse a Wi-Fi dudosa o DNS secuestrado.

## Decisiones abiertas

- Proveedor DoH por defecto: hoy Cloudflare y, si falla, Quad9. ¿Mantener o elegir otro?
- ¿Consultar la edad del dominio (RDAP) aunque implique una consulta externa?
