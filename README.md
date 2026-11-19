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

## Siguiente

1. Implementar el bucle de la VPN en `ShieldVpnService` (captura solo DNS).
2. Persistencia local (Room) y notificaciones de bloqueo.
3. Carga de listas de bloqueo públicas.
