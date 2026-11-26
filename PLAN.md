# Plan de lo faltante

Alcance: Android, todo local, sin servidores. Compilación en Docker.

## Fase 1 — VPN local de filtrado DNS (núcleo)

1. **Bucle de la VPN en `ShieldVpnService`**
   - `Builder` con dirección y DNS virtuales; ruta solo hacia la IP del DNS falso (no se captura el resto del tráfico).
   - Leer paquetes IPv4/UDP de la TUN, extraer el payload DNS y obtener el dominio con `DnsParser`.
   - Pasar el dominio por `Detector`: BLOCK -> responder NXDOMAIN; ALLOW/SUSPICIOUS -> reenviar.
   - Reenvío por socket protegido (`protect()`) a un DNS cifrado (DoH con OkHttp, o DoT).
   - Hecho cuando: con la VPN activa, un dominio de prueba bloqueado no resuelve y uno normal sí.
2. **Pruebas en `:core`** de lo extraíble: construir respuesta NXDOMAIN, parseo IPv4/UDP, casos borde (paquetes truncados, IPv6, TCP-DNS).
3. **Arranque y permisos**: pantalla de consentimiento (`VpnService.prepare`), servicio en primer plano, notificación persistente, `Always-on VPN` documentado.

## Fase 2 — Base interna y registro local

4. **Room (SQLite)**: tablas de dominios bloqueados, excepciones del usuario y registro de decisiones.
5. **Carga de listas públicas** (URLhaus, OpenPhish, PhishTank) con descarga periódica (WorkManager) y deduplicado; la base interna propia como lista adicional.
6. **Notificación al bloquear**, con acción "permitir una vez" / "añadir excepción".

## Fase 3 — Interfaz y heurísticas

7. **UI mínima** (Compose): estado de la VPN, historial de bloqueos, validar un enlace a mano, excepciones.
8. **Heurísticas extra en `Detector`**: typosquatting contra una lista de marcas/comercios, TLDs de riesgo, subdominios sospechosamente largos. Evaluar edad del dominio solo si se puede sin enviar datos fuera (es consulta externa: decisión pendiente).

## Fase 4 — Calidad y distribución

9. **CI**: cachear Gradle, correr lint, subir APK; confirmar el workflow en GitHub.
10. **Firma release** con keystore como secreto del repo.
11. **Privacidad**: el registro nunca sale del teléfono; opción de borrarlo; política documentada.
12. **Pruebas en teléfono real** (depuración inalámbrica o instalación manual): batería, conflictos con otra VPN, falsos positivos.

## Opcional / más adelante

- Escáner de QR por "Compartir con…" con decodificación de QR de pago y validación de beneficiario.
- Aviso al conectarse a Wi-Fi dudosa o DNS secuestrado.

## Decisiones abiertas

- DoH o DoT como upstream, y qué proveedor por defecto.
- ¿Consultar la edad del dominio (WHOIS/RDAP) aunque implique una consulta externa?
- Qué listas públicas usar y su licencia.
