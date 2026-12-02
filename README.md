# SaveOs (proyecto-seguridad)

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
docker compose run --rm shell gradle :app:testDebugUnitTest --no-daemon   # tests de :app
docker compose run --rm build     # APK -> app/build/outputs/apk/debug/app-debug.apk
docker compose run --rm shell     # terminal dentro del entorno
```

Copia el APK al teléfono e instálalo (permite "instalar apps desconocidas").
El keystore de debug vive en un volumen de Docker, así que las versiones nuevas se instalan encima de las anteriores.

## Probar en el teléfono

1. Abre la app, pulsa **Activar** y acepta el permiso de VPN.
2. En el navegador, `example.org` debe cargar y `example.net` (entrada de prueba) no.
3. Opcional: en Ajustes > VPN, activa "VPN siempre activa" para SaveOs.

## Limitaciones actuales

- Las consultas permitidas se resuelven por DNS cifrado en Cloudflare (`1.1.1.1`) y, si falla, en Quad9 (`9.9.9.9`).
- "DNS privado" con proveedor fijo, o el DNS seguro propio de un navegador, evitan el filtro.
- No se atiende DNS sobre TCP ni consultas a otros servidores DNS fijados por una app.
- Al activar, la VPN espera a leer las listas guardadas (unos segundos) y arranca ya con ellas. La primera vez arranca con la lista propia y las públicas se aplican al terminar de descargarse.

## Listas

Se combinan `app/src/main/assets/blocklist.txt` (base propia) y dos listas públicas que se descargan al activar,
con el botón "Actualizar listas" y una vez al día con Wi-Fi:

- Malware: datos de [URLhaus](https://urlhaus.abuse.ch/) (CC0) vía [urlhaus-filter](https://gitlab.com/malware-filter/urlhaus-filter).
- Phishing: [Phishing.Database](https://github.com/Phishing-Database/Phishing.Database) (MIT).

## Bloqueos y excepciones

Al bloquear se muestra una notificación con "Permitir 10 min" y "Permitir siempre". La app guarda en el teléfono
los bloqueos recientes y las excepciones; ambos se pueden borrar. Tras permitir, el navegador puede tardar
aproximadamente un minuto en volver a intentar el dominio.

## Caché de respuestas

Las respuestas DNS permitidas se guardan en memoria hasta 5 minutos (o menos, según su TTL) para no repetir la
consulta cifrada. No se escribe en disco y se descarta al apagar la protección. Las decisiones de bloqueo no usan
la caché: cada consulta pasa por las listas y las excepciones, así que una lista nueva vale al instante.

## Alias (CNAME)

Si un dominio limpio resuelve mediante un alias que está en las listas, la consulta se bloquea y el aviso lo indica.
No se aplica a dominios oficiales ni a los que permitiste tú.

## Imitaciones de entidades de Bolivia y de servicios globales

Los dominios oficiales protegidos están en `core/src/main/kotlin/dev/escudo/core/Brands.kt`: bancos y servicios de
Bolivia, más Google, Facebook, Instagram, WhatsApp, Microsoft, Apple, PayPal, Amazon, Netflix, Mercado Libre, DHL,
FedEx y UPS. Las plataformas que alojan contenido de usuarios (`amazonaws.com`, `googleapis.com`) no se marcan como
oficiales, para que las listas de amenazas sigan bloqueando sus subdominios.

- Un dominio oficial usado como señuelo (`bcp.com.bo.verificar.xyz`) se bloquea.
- Un nombre imitado (`asfi-renta.com`, `banc0sol.com`) genera el aviso "Sitio sospechoso", sin cortar.
- Los dominios oficiales y sus subdominios nunca se marcan.

## Revisar un QR o un enlace

Desde la galería, WhatsApp u otra app: **Compartir > Revisar con SaveOs** (una imagen o un enlace). También desde el
botón de la pantalla principal. No abre nada por sí sola, no guarda el contenido y no sigue redirecciones.

- Enlaces: muestra el destino real y lo compara con las listas y las reglas de imitación. Avisa de `@`, IP, acortadores,
  `http` sin cifrar y de direcciones que llevan otra dirección dentro (redirecciones).
- QR de pago EMVCo: muestra beneficiario, ciudad y monto. No puede saber si la cuenta es la correcta. Busca enlaces
  escondidos en cualquier campo (incluidas las plantillas anidadas): un QR de pago normal casi nunca los lleva.
- QR de pago con formato propio y opaco (la forma `base64|base64` de los QR de Yape): lo reconoce, pero no puede leer
  a quién paga. Si los datos fueran texto legible, no se toma por opaco.
- Acciones que no son una web: avisa de `intent:`, `javascript:`, `data:`, códigos USSD (`tel:*...#`), llamadas y SMS
  (los números cortos pueden cobrar), redes Wi-Fi (sin mostrar la clave), contactos, criptomonedas y enlaces a otras apps.
  No ejecuta nada.
- Enlaces escondidos en base64 dentro de un QR o en un texto con espacios: se encuentran y se revisan.
- Otros formatos (posiblemente cifrados): avisa que no se pueden verificar.

Lectura de QR con [ZXing](https://github.com/zxing/zxing) (Apache 2.0).

## QR de demostración

En [docs/demo-qr](docs/demo-qr/README.md) hay 10 QR inofensivos que "dicen" una cosa y hacen otra (enlace con `@`,
pago con enlace escondido, Wi-Fi abierta, comercio cambiado...), con lo que SaveOs debe mostrar en cada caso.

Una página que "hace algo por detrás" (y se muestra a sí misma lo que recopiló) está en [demo-web](demo-web/README.md).

## Sitios alojados gratis

Si un enlace (o uno escondido en un QR) apunta a una plataforma donde cualquiera publica gratis (`github.io`,
`pages.dev`, `netlify.app`, `vercel.app`, `blogspot.com`...), SaveOs avisa. Solo avisa: no se puede bloquear la
plataforma entera, y un enlace ahí puede ser legítimo.

## QR de pago confiables (huella)

En la pantalla de un QR de pago, **Guardar este QR como confiable** le pone un nombre y guarda su **huella** (un hash
SHA-256). La próxima vez que lo escanees, la app te dice si es el mismo.

- QR opaco (Yape): la huella es de todo el contenido. Si el emisor renueva el QR, hay que guardarlo de nuevo.
- QR EMVCo: la huella es de los datos de la cuenta, no del monto. Si el comercio cobra otro monto sigue siendo el mismo.
  Si aparece el **mismo nombre de comercio con otra cuenta**, avisa "No pagues": es la señal de un QR pegado encima.
- No sirve para QR dinámicos (cuya cuenta cambia en cada cobro): guarda solo QR fijos, como el de una tienda.
- Solo se guarda la huella, el nombre que escribas y el nombre del comercio que declara el QR. Nada sale del teléfono
  (no hay copias de seguridad). Se puede quitar desde la misma pantalla. Máximo 50.
- Límite: la huella detecta cambios, no demuestra que el QR sea legítimo. Guarda uno solo cuando sepas que lo es.

## Interfaz y alertas

Jetpack Compose + Material 3: Inicio, Actividad y Ajustes, con modo oscuro.

- Tema claro u oscuro con el botón de la esquina en Inicio; "Probar la alerta" en Ajustes.
- Sitio bloqueado o sospechoso: pop-up si diste el permiso "Mostrar sobre otras apps" (Ajustes > Alertas en pantalla);
  si no, notificación emergente. No aparece con la pantalla bloqueada.

## Comprobar los avisos y las listas

- En **Actividad**, al tocar un aviso se ve el motivo, cuándo ocurrió y en qué listas está hoy el dominio.
- En **Ajustes > Ver fuentes y buscar un dominio**: cantidad por fuente, enlace al proyecto original, buscador y
  ejemplos escritos como `sitio[.]com` para que no se puedan abrir por accidente.

## Siguiente

Ver [PLAN.md](PLAN.md): cierre de calidad (CI, firma, icono, batería).
