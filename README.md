# Escudo (proyecto-seguridad)

App Android que filtra, en local y sin servidores, las consultas DNS del teléfono mediante una VPN local
y las compara con una base interna de dominios maliciosos. Todo se compila en Docker: no hace falta
instalar JDK, Gradle ni Android Studio.

## Estructura

```
core/   Lógica pura en JVM (parser DNS, lista de bloqueo, detector) + tests. Sin dependencias de Android.
app/    App Android: interfaz mínima y ShieldVpnService (esqueleto).
Dockerfile, docker-compose.yml   Entorno de build reproducible (también lo usa el CI).
.github/workflows/ci.yml         Tests + APK en cada push.
```

## Uso

```bash
docker compose build              # primera vez (descarga varios GB)
docker compose run --rm test      # tests de :core
docker compose run --rm build     # APK -> app/build/outputs/apk/debug/app-debug.apk
docker compose run --rm shell     # terminal dentro del entorno
```

Copia el APK al teléfono e instálalo (permite "instalar apps desconocidas").
El keystore de debug vive en un volumen de Docker, así que las versiones nuevas se instalan encima de las anteriores.

## Probar en el teléfono

1. Abre la app, pulsa **Activar** y acepta el permiso de VPN.
2. En el navegador, `example.org` debe cargar y `example.net` (entrada de prueba) no.
3. Opcional: en Ajustes > VPN, activa "VPN siempre activa" para Escudo.

## Limitaciones actuales

- Las consultas permitidas se resuelven por DNS cifrado en Cloudflare (`1.1.1.1`).
- "DNS privado" con proveedor fijo, o el DNS seguro propio de un navegador, evitan el filtro.
- No se atiende DNS sobre TCP ni consultas a otros servidores DNS fijados por una app.
- La carga de listas tarda unos segundos al activar; mientras tanto no se bloquea nada.

## Listas

Se combinan `app/src/main/assets/blocklist.txt` (base propia) y dos listas públicas que se descargan al activar,
con el botón "Actualizar listas" y una vez al día con Wi-Fi:

- Malware: datos de [URLhaus](https://urlhaus.abuse.ch/) (CC0) vía [urlhaus-filter](https://gitlab.com/malware-filter/urlhaus-filter).
- Phishing: [Phishing.Database](https://github.com/Phishing-Database/Phishing.Database) (MIT).

## Bloqueos y excepciones

Al bloquear se muestra una notificación con "Permitir 10 min" y "Permitir siempre". La app guarda en el teléfono
los bloqueos recientes y las excepciones; ambos se pueden borrar. Tras permitir, el navegador puede tardar
aproximadamente un minuto en volver a intentar el dominio.

## Imitaciones de entidades de Bolivia

Los dominios oficiales protegidos están en `core/src/main/kotlin/dev/escudo/core/Brands.kt`.

- Un dominio oficial usado como señuelo (`bcp.com.bo.verificar.xyz`) se bloquea.
- Un nombre imitado (`asfi-renta.com`, `banc0sol.com`) genera el aviso "Sitio sospechoso", sin cortar.
- Los dominios oficiales y sus subdominios nunca se marcan.

## Siguiente

Ver [PLAN.md](PLAN.md): cierre de calidad (CI, firma, icono, batería).
