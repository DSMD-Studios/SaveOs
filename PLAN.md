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
- **Alias (CNAME)**: se revisan en la respuesta y se bloquea si apuntan a un dominio de las listas.
- **UI Compose**: estado, historial, validar enlace a mano, listas, revisión de QR y detalle de avisos.
- **CI**: tests de `:core`, lint y APK debug, con caché de Gradle.

## Pendiente — fiabilidad de la VPN

1. **DNS sobre TCP**: hoy se descarta (solo UDP/53). Implica reconstruir TCP sobre la TUN, o forzar respuestas
   truncadas (TC) para que el cliente pase a UDP con EDNS más pequeño. Evaluar cuál.
2. **Caché de respuestas** con TTL, para ahorrar batería y latencia.
3. **Bypass conocido** (documentado en el README): DNS privado de Android y apps con DoH/DoT propio.

## Pendiente — detección

4. Más listas públicas. OpenPhish (feed comunitario) y PhishTank (CC BY-SA, clave opcional) no se añadieron:
   su licencia de uso no está clara para una app distribuida; hay que leer sus términos oficiales primero.
   Además publican URLs completas, no dominios, y habría que extraer el host.
5. Edad del dominio (RDAP): decisión abierta, implica una consulta externa.
6. Más marcas: ampliar `Brands.global` según lo que se vea en el uso real (TikTok, bancos de otros países...).

## Pendiente — calidad y distribución

7. Tests de `:app` (`TunSession`, `ListRepository`); hoy solo se prueba `:core`.
8. **Firma release** con keystore como secreto del repo.
9. **Privacidad**: política documentada (el registro nunca sale del teléfono).
10. **Pruebas en teléfono real**: batería, conflictos con otra VPN, falsos positivos, tiempo de arranque.
11. Revisar el tipo de servicio en primer plano (`SYSTEM_EXEMPTED`) si se publica en Google Play.

## Opcional / más adelante

- Validación de beneficiario en QR de pago.
- Aviso al conectarse a Wi-Fi dudosa o DNS secuestrado.

## Decisiones abiertas

- Proveedor DoH por defecto: hoy Cloudflare y, si falla, Quad9. ¿Mantener o elegir otro?
- ¿Consultar la edad del dominio (RDAP) aunque implique una consulta externa?
