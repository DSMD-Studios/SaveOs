# SaveOs: guía técnica para exponer

Documento de estudio. Cada sección tiene: **qué es**, **cómo lo hace SaveOs** y **qué decir en una frase**. Los nombres entre `código` son clases reales del proyecto, por si piden verlas.

> Los diagramas UML están en [arquitectura.md](arquitectura.md). Los QR de prueba, en [demo-qr/README.md](demo-qr/README.md).

---

## 0. Resumen en 30 segundos

SaveOs es una app Android que hace dos cosas, **todo en el teléfono y sin servidor propio**:

1. **Filtra los sitios a los que se conecta el teléfono.** Se pone en medio de las consultas DNS con una VPN local y las compara contra listas de amenazas.
2. **Revisa códigos QR** antes de que el usuario confíe en ellos: detecta enlaces disfrazados, pagos alterados y acciones peligrosas.

**Frase clave:** «No inspeccionamos el contenido de las páginas ni mandamos datos a un servidor nuestro. Decidimos con el nombre del dominio, con listas guardadas en el teléfono».

---

## 1. Stack tecnológico

| Capa | Tecnología | Versión | Para qué |
|---|---|---|---|
| Lenguaje | Kotlin | 2.0.21 | Todo el proyecto |
| Plataforma | Android | minSdk 26, compileSdk/targetSdk 35 | Android 8.0 en adelante |
| Interfaz | Jetpack Compose + Material 3 | BOM 2024.12.01 | Pantallas declarativas |
| Cámara | CameraX | 1.4.1 | Vista previa y análisis de fotogramas |
| Lectura de QR | ZXing (`com.google.zxing:core`) | 3.5.3 | Decodificar QR en local |
| DNS cifrado | DoH (RFC 8484) con `HttpsURLConnection` | — | Resolver los dominios permitidos |
| Almacenamiento | SQLite, SharedPreferences, archivos | — | Historial, excepciones, listas |
| Build | Gradle 8.10.2 + Android Gradle Plugin 8.7.3, JDK 17 | — | Compilar |
| Entorno | Docker (Temurin 17 + SDK Android 35) | — | Build reproducible, sin instalar nada |
| CI | GitHub Actions | — | Tests, lint y APK en cada push |
| Pruebas | JUnit 4 y `kotlin.test` | — | Lógica pura y laboratorio de QR |

**Dos módulos:**
- `:core`: Kotlin puro (JVM), **sin Android**. Contiene toda la lógica: parser DNS, detector, QR. Se prueba en segundos sin emulador.
- `:app`: lo que depende de Android (interfaz, VPN, notificaciones, almacenamiento).

**Por qué importa:** separar la lógica del framework permite probarla rápido y razonarla sin el teléfono. Es una respuesta típica de arquitectura limpia.

---

## 2. Servicios externos que se usan

| Servicio | Para qué | Dirección | ¿Qué le llega? |
|---|---|---|---|
| **Cloudflare DNS** (1.1.1.1) | Resolver dominios permitidos (principal) | `https://1.1.1.1/dns-query` | El nombre de cada dominio **permitido** |
| **Quad9 DNS** (9.9.9.9) | Respaldo si Cloudflare falla | `https://9.9.9.9/dns-query` | Igual |
| **URLhaus** (abuse.ch), vía *malware-filter* en GitLab | Lista de malware | `malware-filter.gitlab.io/.../urlhaus-filter-hosts.txt` | Nada (solo se descarga) |
| **Phishing.Database** en GitHub | Lista de phishing | `raw.githubusercontent.com/.../phishing-domains-ACTIVE.txt` | Nada (solo se descarga) |
| **GitHub Actions** | CI | — | El código |
| **GitHub Pages** | Aloja la página de demostración | `dsmd-studios.github.io/pry-segu/` | — |
| **GoatCounter** | Contador de visitas de la demo (sin cookies) | `denshel.goatcounter.com` | Datos del navegador del visitante |

**No existe un backend de SaveOs.** No hay cuentas, ni telemetría, ni servidor propio.

---

## 3. La VPN local

### Qué es y qué no es

Android permite a una app crear una **VPN** con la clase `VpnService`. Normalmente una VPN manda el tráfico a un servidor remoto. **La de SaveOs no manda nada afuera**: usa la VPN solo como «enchufe» para recibir las consultas DNS del teléfono.

### Cómo se configura (`ShieldVpnService`)

```kotlin
Builder()
  .addAddress("10.111.0.1", 32)      // IP virtual del teléfono en la VPN
  .addDnsServer("10.111.0.2")        // el DNS "falso" al que preguntará todo el teléfono
  .addRoute("10.111.0.2", 32)        // SOLO esta IP pasa por la VPN
  .allowFamily(AF_INET6)             // para que Android no corte IPv6
  .setBlocking(true)
  .addDisallowedApplication(packageName)   // la propia app queda fuera
```

- **`addRoute(.../32)`** es la clave: solo el tráfico hacia esa única IP entra a la VPN. El navegador, el video, etc. **no pasan por SaveOs**. Esto lo hace liviano y evita ver contenido.
- **`addDisallowedApplication`**: la app se excluye a sí misma para que sus consultas DoH no vuelvan a entrar al filtro (sería un bucle).
- **Interfaz TUN**: Android entrega los paquetes IP «en crudo» por un descriptor de archivo. La app lo lee con `FileInputStream` y responde con `FileOutputStream`.

### Ciclo de vida

- Es un **Foreground Service** (tipo `systemExempted`, válido para VPN) con una notificación fija «SaveOs activo». Sin eso Android lo mataría en segundo plano.
- `onRevoke()`: si el usuario activa otra VPN o quita el permiso, la app se apaga limpiamente.
- **Arranque seguro:** las listas se leen **antes** de abrir la VPN (en un hilo aparte), para que la protección nazca completa y no haya un periodo en que todo se permita. Esa espera es la que cubre el indicador «Activando…».
- **Contador `attempt`:** si el usuario cancela mientras se cargan las listas, el arranque pendiente se invalida y no resucita la VPN. Es una protección contra condiciones de carrera.

**Frase:** «Usamos la VPN de Android como un punto de captura local, enrutando una sola IP. No hay túnel a ningún servidor».

---

## 4. El DNS, paso a paso

### Qué es DNS (en simple)

Antes de abrir `example.net`, el teléfono pregunta «¿cuál es la IP de example.net?». Esa pregunta (por defecto sin cifrar, por UDP puerto 53) es el punto donde SaveOs decide.

### El camino de una consulta

```
Navegador → TUN → TunSession → DnsFilter → Detector ──(BLOCK)──► respuesta "no existe"
                                    │
                                    └─(ALLOW/SUSPICIOUS)→ caché → DoH (Cloudflare/Quad9) → respuesta
                                                                              │
                                                    revisar alias (CNAME) ◄───┘
```

1. **`TunSession`** lee un paquete con `Os.poll` (espera máx. 500 ms, para poder detenerse limpio) y lo reparte a un pool de **16 hilos** con cola de 128. Si se llena, descarta el más viejo (`DiscardOldestPolicy`): el cliente DNS reintenta solo. Así un proveedor lento no congela todo.
2. **`UdpPacket.parse`** interpreta la cabecera **IPv4 + UDP** a mano: versión, longitud, fragmentos (se descartan), protocolo 17, puertos. Solo pasa lo que va al **puerto 53**.
3. **`DnsParser.parseQueryName`** extrae el dominio (QNAME) de la pregunta. Valida: no es una respuesta, hay ≥1 pregunta, etiquetas ≤ 253 caracteres, sin punteros de compresión en la pregunta.
4. **`DnsFilter.handle`** decide qué hacer (ver abajo).
5. **`UdpPacket.buildReply`** arma el paquete de respuesta invirtiendo direcciones y puertos, y **recalcula los checksums** (IP y UDP, algoritmo de complemento a uno, RFC 1071). Se escribe de vuelta en la TUN.

### Qué responde SaveOs

| Caso | Respuesta |
|---|---|
| Dominio en lista / imitación clara | **NXDOMAIN** (código 3, «ese dominio no existe»). La consulta **no sale** del teléfono |
| Dominio permitido | La respuesta real de Cloudflare/Quad9 |
| Dominio sospechoso | Se **resuelve normal** y se avisa al usuario (no se bloquea) |
| Falla el DNS cifrado | **SERVFAIL** (código 2) y un log |
| Paquete inválido | Se ignora sin responder |

### CNAME: el truco de los alias

Un dominio limpio puede ser un **alias (CNAME)** de uno malicioso. `DnsParser.parseCnames` recorre los registros de la respuesta, **sigue los punteros de compresión DNS** (con tope de 16 saltos contra bucles) y `Detector.evaluateAliases` compara cada alias con la lista. Si coincide: NXDOMAIN, aunque el dominio original estuviera limpio.

### Caché (`DnsCache`)

- **LRU** de 512 entradas con `LinkedHashMap` en modo de acceso.
- **TTL** de la propia respuesta, con tope de **5 minutos**. Al servir una respuesta guardada, **descuenta el tiempo transcurrido** de cada TTL.
- **Solo cachea** respuestas completas, sin error y con ≥1 registro (no NXDOMAIN, no truncadas).
- La clave incluye nombre, tipo, clase y el **bit DO de DNSSEC**, para no mezclar respuestas con y sin firmas.
- Reescribe el **ID de transacción** de la consulta en la respuesta guardada y devuelve la pregunta tal cual llegó (algunos clientes alternan mayúsculas, la técnica «0x20», y verifican el eco).
- **Vive solo en memoria** y se descarta al apagar la protección.

**Decisión de diseño clave:** *el detector va ANTES de la caché*. Así una lista nueva o una excepción del usuario valen al instante, sin vaciar la caché.

### DNS cifrado: DoH (`DohClient`)

- **DoH = DNS sobre HTTPS (RFC 8484).** La pregunta DNS binaria se manda en el cuerpo de un `POST` a `/dns-query` con `Content-Type: application/dns-message`.
- **Esto es el cifrado:** es **TLS** (el mismo de cualquier HTTPS). Lo hace `HttpsURLConnection` con el almacén de certificados de Android. **SaveOs no implementa criptografía propia**, y es una decisión correcta: no se inventa cripto.
- Las URL usan la **IP** (`1.1.1.1`) para no depender de otro DNS para encontrar al DNS (sería un círculo).
- Timeouts de 2,5 s. Si el principal falla, prueba el respaldo, y **recuerda cuál funcionó** para no esperar el timeout del caído en cada consulta.
- Se reutiliza la conexión TLS (keep-alive) cerrando el *stream* sin `disconnect()`.

**Frase:** «El cifrado del DNS es TLS estándar vía DoH. Nosotros no escribimos criptografía: usamos la del sistema».

### Qué es y qué no es privado

- **Local (no sale):** listas, decisiones, historial, excepciones, QR guardados. Los dominios bloqueados nunca salen.
- **Sale cifrado:** el nombre de los dominios **permitidos** va a Cloudflare/Quad9. Un tercero en la red no lo ve en claro, pero el proveedor DoH sí sabe qué dominios se consultan. Es el mismo compromiso de cualquier DNS cifrado.

---

## 5. El detector: cómo se compara

`Detector.evaluate(host)` aplica **en este orden** (el primero que decide, gana):

| # | Regla | Resultado | Clase |
|---|---|---|---|
| 1 | El usuario lo permitió | ALLOW | `AllowList` |
| 2 | Es un dominio oficial de una entidad conocida | ALLOW | `Impersonation.isOfficial` |
| 3 | Está en una lista de amenazas | **BLOCK** | `Blocklist` |
| 4 | Imita a una entidad | BLOCK o SUSPICIOUS | `Impersonation.check` |
| 5 | Dominio internacional (`xn--`) raro | SUSPICIOUS | `Homograph` |
| 6 | Nada de lo anterior | ALLOW | — |

**Por qué ese orden:** primero lo que el usuario decidió y lo oficial (evita falsos positivos), después lo conocido como malo, y al final las heurísticas.

### 5.1 La lista de bloqueo (`Blocklist`): hashing + búsqueda binaria

**Problema:** las listas públicas tienen cientos de miles de dominios. Guardarlos como texto gasta memoria y es lento.

**Solución:**
1. Cada dominio se normaliza (minúsculas, sin punto final) y se calcula su **SHA-256**.
2. Se **trunca a los primeros 8 bytes** → un `Long` de 64 bits.
3. Todos los `Long` van en un `LongArray` **ordenado y sin duplicados**.
4. Para consultar: **búsqueda binaria** (O(log n)).

**Coincidencia de subdominios:** si `malo.com` está en la lista, `pago.malo.com` también se bloquea. Para eso `matches` consulta el dominio y **va quitando etiquetas por la izquierda** (`pago.malo.com` → `malo.com` → `com`).

**Números para citar:**
- 8 bytes por dominio. Con 500 000 dominios son ~4 MB.
- Probabilidad de falso positivo por colisión: del orden de `N / 2^64`, con N = 500 000 es ≈ 3×10⁻¹⁴ por consulta. Despreciable.
- Es hash para **compactar y buscar rápido**, no para seguridad criptográfica. SHA-256 se usa porque ya está en la JDK y distribuye bien los bits.

**Protección contra falsos positivos catastróficos:** al cargar listas **de terceros**, `parseExternal` **ignora entradas exactas de plataformas compartidas** (`google.com`, `github.io`, `netlify.app`, `amazonaws.com`, etc.), porque bloquearlas rompería millones de sitios legítimos. Sus **subdominios** sí se bloquean (`malo.netlify.app`).

**Validación al leer:** un dominio por línea o formato *hosts* (`0.0.0.0 dominio`), `#` comenta, largo ≤ 253 y una expresión regular de dominio válido.

### 5.2 Excepciones del usuario (`AllowList`)

`ConcurrentHashMap` de dominio → instante de caducidad. «Permitir 10 min» usa `ahora + 10 min`; «Siempre» usa `Long.MAX_VALUE`. Permitir `a.com` permite también sus subdominios, **no** su dominio padre. Se guarda en `SharedPreferences`.

### 5.3 Suplantación de marcas (`Impersonation` y `Brands`)

Hay una lista de entidades (bancos bolivianos, billeteras, tiendas, redes sociales) con sus **dominios oficiales** y sus **nombres**. Un nombre es *distintivo* (`bancosol`) o *ambiguo* (`bnb`, `bisa`, `bcp`, que podrían ser cualquier cosa). Hay tres detecciones:

| Técnica | Ejemplo | Veredicto |
|---|---|---|
| **Señuelo**: el dominio oficial incrustado dentro de otro | `bcp.com.bo.verificar.xyz`, `bcp-com-bo.xyz` | **BLOCK** |
| **Parecido**: el nombre de marca dentro de una etiqueta, o con cifras por letras (`banc0sol`), o a 1 letra de distancia (solo nombres de ≥ 8 letras) | `bancosol-clientes.xyz` | SUSPICIOUS |
| **Ambigua + palabra de riesgo**: `bcp` junto a `login`, `verificar`, `pago`, `premio`… | `bcp-login.xyz` | SUSPICIOUS |

Detalles que muestran cuidado:
- `algo.bisa.com.br` **no** se marca (es el dominio de otro país, normal).
- Los nombres ambiguos solos no disparan alarma (evita marcar `bisa` en cualquier sitio).
- **Desofuscación:** `0→o`, `1→l`, `3→e`, `5→s`.
- **Distancia de edición ≤ 1** (una inserción, borrado o cambio), implementada con prefijo/sufijo común, en O(n), sin matriz.

### 5.4 Homógrafos y dominios internacionales (`Homograph`)

**El ataque:** escribir `bаncosol.com` con una «а» **cirílica** que se ve igual que la latina. Los dominios con caracteres no ASCII viajan como **Punycode** (`xn--...`, RFC 3492).

**Cómo se detecta:**
1. `IDN.toUnicode` decodifica la etiqueta `xn--`.
2. Para cada etiqueta se obtiene el **alfabeto (Unicode script)** de cada letra. Si **mezcla alfabetos** → SUSPICIOUS. (Hiragana, katakana y kanji cuentan como uno, porque el japonés los mezcla de forma legítima.)
3. Si es de un solo alfabeto no latino pero **todas las letras están en una lista de parecidas a las latinas** (cirílicas/griegas como `асеорху`) → SUSPICIOUS.
4. **`fold`:** se pasa a **NFD** (descomposición Unicode) y se quitan las marcas diacríticas: `bancosól.com` → `bancosol.com`, y se compara con las marcas. Así se detecta quien imita al banco **con tildes**.

Un dominio con `ñ` o tilde **no** es sospechoso por sí solo: es normal en español.

---

## 6. Actualización de las listas (`ListRepository`, `ListUpdateJob`)

- **Fuentes:** base propia (`assets/blocklist.txt`) + URLhaus + Phishing.Database.
- **Cuándo:** al activar por primera vez, con el botón «Actualizar listas» y **una vez al día** vía `JobScheduler` con `NETWORK_TYPE_UNMETERED` (solo Wi-Fi/sin límite de datos).
- **HTTP condicional:** manda `If-None-Match` con el **ETag** guardado. Si el servidor responde **304**, no se descarga nada.
- **Descarga segura:**
  - Escribe en un archivo `.tmp`.
  - Tope de **40 MB** (corta si lo supera).
  - **Valida el contenido**: mínimo de entradas (100 para URLhaus, 10 000 para phishing). Si una fuente devuelve basura o vacío, **no reemplaza** la lista buena.
  - **Renombra** el temporal al final: el reemplazo es atómico y nunca queda una lista a medias.
- **Recarga en caliente:** `reloadLists()` construye un `Detector` nuevo y lo asigna a un campo `@Volatile` de la sesión. Es un **intercambio sin bloqueo**: la siguiente consulta usa la lista nueva. Cada consulta usa **el mismo `Detector` de principio a fin** (toma una referencia al inicio).

---

## 7. Avisos y almacenamiento local

| Dato | Dónde | Notas |
|---|---|---|
| Historial de bloqueos | **SQLite** (`historial.db`, versión 3) | Máx. 1000 filas (se recorta al insertar); una fila por evento y consulta agrupada por dominio con `GROUP BY` |
| Excepciones | `SharedPreferences` | Dominio → caducidad |
| QR confiables | `SharedPreferences` | Solo la huella, no el QR |
| Listas descargadas | Archivos en el almacenamiento privado de la app | — |
| Preferencias de interfaz | `SharedPreferences` | Tema, bienvenida |

- **Migraciones SQLite:** `onUpgrade` con `ALTER TABLE` para las versiones 2 (bloqueado vs. sospechoso) y 3 (motivo).
- Todo está en el **sandbox privado de la app** (`MODE_PRIVATE`), y `allowBackup="false"` evita que se copie a respaldos. **La app no cifra esos datos por su cuenta**; confía en el aislamiento de Android y en el cifrado del dispositivo.

**Avisos (`BlockNotifier`)**
- **`Throttle`**: ventana deslizante por dominio. Historial: 1 por minuto por dominio. Aviso al usuario: 1 cada 10 minutos por dominio. **Por qué:** un solo acceso a un sitio genera varias consultas (A, AAAA, HTTPS, reintentos) y no deben producir varios avisos.
- **Dos canales:** emergente y silencioso.
- **Ventana superpuesta (`OverlayAlert`)**: con el permiso `SYSTEM_ALERT_WINDOW`, un *pop-up* sobre cualquier app. Sin permiso, cae a la notificación.
- Botones «Permitir 10 min» / «Permitir siempre» → `BroadcastReceiver` (`AllowReceiver`) → `Exceptions`.
- El aviso se dispara **después de responder** a la consulta, para no retrasarla.

---

## 8. Revisión de QR

### 8.1 Entradas

1. **Cámara en vivo (`ScanActivity`)**: CameraX con `Preview` + `ImageAnalysis`.
2. **Galería**: `GetContent`.
3. **Compartir con… SaveOs** (`ACTION_SEND` de imagen o texto).

En los tres casos el resultado pasa por `CheckActivity`, que **nunca abre nada por sí sola**.

### 8.2 Lectura del QR con la cámara

- `ImageAnalysis` con `STRATEGY_KEEP_ONLY_LATEST`: si el análisis tarda, **descarta fotogramas viejos** en vez de acumularlos.
- Resolución objetivo **1280×720** (un QR denso necesita más que los 640×480 por defecto).
- Se toma solo el **plano Y** (luminancia, blanco y negro): para leer un QR no hace falta el color. Se respeta el **`rowStride`** (las filas pueden tener relleno al final) y se completa si la última fila viene corta.
- Se pasa a ZXing con `PlanarYUVLuminanceSource`.
- **Linterna** (`enableTorch`) y **enfoque al tocar** (`FocusMeteringAction` con AF + AE, y `meteringPointFactory` que traduce el toque a coordenadas del sensor).
- Se lee en un hilo aparte; el primer resultado cancela el resto (`AtomicBoolean`).

### 8.3 Cómo ZXing decodifica (para poder explicarlo)

1. **Binarización (`HybridBinarizer`):** convierte el gris en blanco/negro con **umbral local por bloques**, no global. Aguanta sombras y poca luz.
2. **Detección de patrones de posición:** los 3 cuadrados grandes de las esquinas del QR (relación 1:1:3:1:1).
3. **Muestreo** de la cuadrícula de módulos.
4. **Corrección de errores Reed-Solomon:** el QR lleva redundancia (niveles L/M/Q/H) y puede leerse aunque esté parcialmente dañado o tapado.
5. Opciones usadas: `TRY_HARDER`, solo formato `QR_CODE`, UTF-8. Si falla, **reintenta con la imagen invertida** (QR claro sobre fondo oscuro).

### 8.4 Clasificación (`QrContent`)

`QrContent.parse` prueba en este orden y devuelve el **primer tipo que encaje** (tipo sellado de 5 casos):

| Orden | Tipo | Cómo se reconoce |
|---|---|---|
| 1 | **Pago EMVCo** | Empieza con `000201` y es una secuencia TLV válida |
| 2 | **Pago opaco** (tipo Yape) | `base64 \| base64`, datos de apariencia aleatoria |
| 3 | **Enlace** | `http(s)://` o `www.`, sin espacios |
| 4 | **Acción** | Esquemas `tel:`, `sms:`, `wifi:`, `intent:`, `javascript:`, etc. |
| 5 | **Otro** | Texto; se buscan enlaces dentro (incluso en base64) |

#### Pago EMVCo (el estándar de QR de pago)

- Formato **TLV**: cada campo es `ID(2 dígitos) + Longitud(2 dígitos) + Valor`. Ejemplo: `5911TIENDA DEMO` = campo 59 (nombre del comercio), 11 caracteres.
- **CRC-16/CCITT-FALSE** (polinomio `0x1021`, valor inicial `0xFFFF`) en el campo 63: sirve para saber si el QR está **intacto**. **Ojo: detecta corrupción, no autenticidad.** Un QR falso bien armado también tiene CRC correcto.
- Se extraen comercio, ciudad, país, moneda (`068` = BOB, `840` = USD) y monto.
- Se **recorren los campos anidados** (plantillas 26–51, 62) buscando **enlaces escondidos**. Un QR de pago normal casi nunca lleva un enlace.

#### Pago opaco (Yape y similares)

No sigue EMVCo. Es `datos|token` en base64. SaveOs lo reconoce por **forma estadística**: los datos decodificados parecen **aleatorios** (menos del 70 % de bytes imprimibles) y tienen ≥ 60 bytes, con un token de 6 a 128 bytes. Eso sugiere datos firmados o cifrados.

**Qué decir con honestidad:** «Reconocemos la forma, no podemos leer a quién se paga ni verificar autenticidad. Es una inferencia por estadística, no confirmada». No se afirma lo que no se sabe.

#### Enlaces: qué se revisa en la dirección

| Señal | Aviso |
|---|---|
| `@` en la autoridad (`https://banco.com@malo.test`) | Esconde el destino real |
| Host numérico o hexadecimal (`http://192.0.2.10`) | Apunta a una IP |
| Acortador (`bit.ly`, `t.co`…) | No se ve el destino |
| `http://` | Sin conexión segura |
| Plataforma de hosting gratis (`FreeHosting`) | Cualquiera puede publicar ahí |
| `http` dentro del resto de la URL | Posible redirección |
| Enlace dentro de **base64** | Escondido en datos codificados |

Detalles técnicos: el host se obtiene cortando en `/ ? # \` (**los navegadores tratan `\` como `/`**) y tomando lo posterior al último `@`. Se normaliza a ASCII con `IDN.toASCII`. Luego el host pasa por el mismo `Detector` que el DNS: **una sola lógica de decisión para las dos funciones**.

#### Acciones peligrosas

Clasificadas por severidad:
- **DANGER:** `javascript:`, `data:`, `file:`, `intent:`, `android-app:`, códigos USSD (`tel:*#...`, que pueden transferir saldo o cambiar ajustes).
- **CAUTION:** `tel:`, `sms:` (avisa si es un **número corto**, que suele cobrar), `mailto:`, Wi-Fi (avisa si es **abierta**), contacto, `market:`, criptomonedas (irreversibles).
- **INFO:** `geo:`.

### 8.5 La huella del QR de pago (`QrFingerprint` y `TrustedQrs`)

**El ataque:** alguien pega **su propio QR encima** del de una tienda. A simple vista son iguales.

**La defensa:**
1. El usuario guarda el QR como confiable.
2. SaveOs guarda solo un **SHA-256** (no el QR):
   - EMVCo: hash de `"emv|" + datos de la cuenta` (campos 02–51, **sin el monto**, para que un mismo comercio con otro monto siga siendo el mismo).
   - Opaco: hash de `"opaco|" + contenido completo`.
3. Al escanear otro QR del mismo comercio:
   - **Misma huella** → «es el QR que guardaste».
   - **Mismo nombre, otra huella** → **«No pagues: mismo nombre, otra cuenta»**.
   - Ninguna coincidencia → se ofrece guardar.

El nombre se compara **normalizado** (sin mayúsculas, tildes ni espacios repetidos).

**Límite honesto:** un QR *dinámico* (la cuenta lleva una referencia distinta en cada cobro) **no sirve** para esto. Si el emisor renueva un QR opaco, la huella cambia.

---

## 9. Algoritmos y técnicas (tabla de repaso)

| Técnica | Dónde | Para qué |
|---|---|---|
| **SHA-256 truncado a 64 bits** | `Blocklist` | Compactar millones de dominios |
| **Búsqueda binaria** O(log n) | `Blocklist` | Consulta rápida |
| **Recorrido de sufijos de dominio** | `Blocklist`, `AllowList` | Coincidir subdominios |
| **Caché LRU** (`LinkedHashMap` con orden de acceso) | `DnsCache`, `Throttle` | Acotar memoria |
| **TTL con descuento** | `DnsCache` | Respuestas guardadas coherentes |
| **Compresión de nombres DNS** (punteros) con límite de saltos | `DnsParser` | Leer CNAME sin caer en bucles |
| **Checksum de Internet** (RFC 1071) | `UdpPacket` | Armar paquetes IPv4/UDP válidos |
| **DoH / TLS** | `DohClient` | Cifrar el DNS |
| **HTTP condicional** (ETag / 304) | `ListRepository` | No descargar de más |
| **Escritura atómica** (temp + rename) | `ListRepository` | No dejar archivos a medias |
| **Ventana de tiempo por clave** | `Throttle` | Evitar avisos repetidos |
| **Pool de hilos con cola acotada** | `TunSession` | Aguantar proveedores lentos |
| **Referencia `@Volatile` intercambiable** | `TunSession.detector` | Recargar listas sin bloquear |
| **Punycode e IDN** | `Homograph` | Dominios internacionales |
| **Detección de mezcla de alfabetos** (Unicode scripts) | `Homograph` | Homógrafos |
| **Normalización Unicode NFD** | `Homograph.fold` | Imitación con tildes |
| **Distancia de edición ≤ 1** | `Impersonation` | Errores de tipeo intencionales |
| **Desofuscación de cifras** (`0→o`) | `Impersonation` | `banc0sol` |
| **TLV** (EMVCo) | `QrContent` | Parsear pagos |
| **CRC-16/CCITT-FALSE** | `QrContent` | Integridad del QR de pago |
| **Entropía aproximada** (proporción de bytes imprimibles) | `QrContent` | Reconocer datos cifrados |
| **Base64** | `QrContent` | Enlaces escondidos y QR opacos |
| **Binarización híbrida + Reed-Solomon** | ZXing | Leer QR dañados o con poca luz |
| **Hash como huella** | `QrFingerprint` | Detectar QR cambiados |
| **Expresiones regulares** | Varios | Validar dominios y URLs |

---

## 10. Pruebas y calidad

- **`:core` se prueba en JVM puro** (JUnit Platform + `kotlin.test`): detector, lista, caché, parser DNS, paquetes, homógrafos, suplantación, hosting gratis, QR, huellas, lectura de fotogramas de cámara.
- **Laboratorio de QR (`DemoQrTest`)**: genera 33 imágenes, las **vuelve a leer como lo haría la cámara** y comprueba la clasificación. Es una prueba de punta a punta del flujo QR sin teléfono.
- **Pruebas de la app** con `unitTests.isReturnDefaultValues` para que `Log` no falle en JVM.
- **CI (GitHub Actions)** en cada push: `:core:test`, `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, y publica el APK como artefacto. Un push nuevo cancela la ejecución anterior de la misma rama.
- **Build en Docker**: el mismo entorno en tu máquina y en CI. Sin instalar JDK, Gradle ni Android Studio.

---

## 11. Seguridad y privacidad: el modelo de amenazas

**Qué protege:**
- Phishing y malware conocidos (por dominio).
- Imitación de bancos y marcas.
- QR engañosos: enlaces disfrazados, acciones peligrosas, pagos alterados o con enlaces escondidos.

**Decisiones de privacidad:**
- Sin servidor propio, sin cuentas, sin telemetría.
- Las imágenes del QR **no se guardan ni se envían**.
- Los QR guardados son **solo una huella**, no el contenido.
- `android:allowBackup="false"`.
- Los componentes internos tienen `exported="false"`; solo la pantalla principal y `CheckActivity` (para recibir «Compartir») están expuestas.
- **Solo se aceptan imágenes `content://`** al revisar, porque una ruta de archivo podría apuntar a datos privados de la propia app.
- El contenido que llega de otra app se trata como **no confiable**: cualquier fallo se muestra como «no se pudo analizar», nunca cierra la app.
- Permisos mínimos: Internet, VPN, notificaciones, cámara (solo al escanear; **no obligatoria**), y la ventana superpuesta es **opcional**.

---

## 12. Límites (di esto antes de que lo pregunten)

1. **DNS privado fijo** (Ajustes) o el **DNS seguro propio de un navegador** esquivan el filtro. La app detecta el primer caso (`privateDnsServerName != null`) y muestra «No estás protegido».
2. **No atiende DNS sobre TCP**, ni consultas a servidores DNS que una app fije por su cuenta.
3. **Solo ve nombres de dominio**, no URLs completas ni el contenido. Con HTTPS no hay forma de ver la ruta sin romper el cifrado (y no se debe).
4. **Las listas públicas no lo cubren todo**: un sitio recién creado puede no estar todavía. Por eso existen las heurísticas, pero no son perfectas.
5. **No puede probar que un QR de pago sea legítimo.** Un QR falso bien hecho es indistinguible por contenido. La huella solo detecta que **cambió respecto a uno conocido**.
6. **Las consultas permitidas salen cifradas a Cloudflare/Quad9.**
7. **Solo IPv4 en la captura.** La VPN enruta una dirección IPv4; el tráfico IPv6 no se descompone.
8. **Los datos locales no se cifran con una clave propia**; dependen del aislamiento de Android.
9. **Linterna y cámara se probaron en un solo teléfono.**

---

## 13. Preguntas que pueden hacerte (y cómo responder)

**¿Por qué una VPN y no un DNS privado de Android (Private DNS)?**
El DNS privado de Android (DoT) solo deja elegir **un proveedor por nombre**; no permite interceptar ni decidir por dominio en el teléfono. La VPN local nos da cada consulta para aplicar nuestra lógica, con listas propias y avisos.

**¿Por qué DoH y no DoT?**
DoH usa HTTPS normal (puerto 443), pasa por casi cualquier red y `HttpsURLConnection` ya trae todo. DoT (puerto 853) a menudo está bloqueado. Para este proyecto, DoH era lo más simple y robusto.

**¿Estás inspeccionando mi tráfico?**
No. La VPN solo enruta **una IP** (la del DNS falso). El resto del tráfico no pasa por la app. Solo vemos nombres de dominio.

**¿Cómo cifras los datos?**
No hay criptografía propia. Para el DNS y las descargas usamos **TLS (HTTPS)**. Los hashes (SHA-256) se usan para **comparar y compactar**, no para ocultar información.

**¿Cuántos falsos positivos hay?**
Para la lista: la colisión de hash es del orden de 10⁻¹⁴ por consulta. Para las listas de terceros se ignoran las plataformas compartidas. Para las heurísticas, los sospechosos **no se bloquean**: se avisa y se deja decidir.

**¿Por qué no bloquear los sospechosos?**
Las heurísticas pueden equivocarse. Bloquear dañaría al usuario; avisar lo informa. Solo se bloquea lo que está en listas o es una imitación clara.

**¿Qué pasa si el DNS cifrado se cae?**
Se prueba el respaldo (Quad9). Si ambos fallan, se responde SERVFAIL: es un fallo visible, no un «todo permitido» silencioso.

**¿Por qué una caché si ya hay DoH?**
Ahorra latencia, batería y datos. Es segura porque el detector corre **antes** de consultar la caché.

**¿Cómo evitas que la lista se corrompa si falla la descarga?**
Descarga a un temporal, valida el número mínimo de entradas y el tamaño, y renombra al final. Si algo falla, queda la lista anterior.

**¿Cómo sabes que un QR de pago es falso?**
No lo sabemos, y no lo afirmamos. Lo que sí detectamos: que esté **alterado** (CRC), que lleve **enlaces escondidos**, o que **cambió** respecto a uno que el usuario guardó.

**¿El CRC del QR de pago prueba que es auténtico?**
No. Solo detecta corrupción accidental. Cualquiera puede generar un QR con CRC válido.

**¿Qué pasa con IPv6?**
La VPN enruta solo el DNS IPv4 falso; las consultas del teléfono llegan por ahí. Se permite la familia IPv6 en el `Builder` para que Android no corte esa conectividad.

**¿Cómo evitas que la app se bloquee con un paquete mal formado?**
Todo el parseo valida longitudes y tiene topes (largo de nombre, saltos de compresión, tamaño de respuesta). Un paquete inválido se ignora sin responder.

**¿Por qué Kotlin puro en `:core`?**
Para probar la lógica sin emulador y poder razonarla sin el framework. Es la parte con más riesgo y más valor.

---

## 14. Guion de demostración sugerido (3 minutos)

1. **Activar** la protección → se ve el indicador «Activando…» mientras se leen las listas.
2. Navegador: `example.org` carga; `example.net` se bloquea y llega el aviso.
3. **Escanear en vivo** `01-enlace-con-arroba` (destino disfrazado).
4. `25-javascript` y `04-codigo-ussd` → **No lo uses**.
5. `08a` y `08b`: guardar el original y mostrar cómo SaveOs detecta el QR cambiado.
6. `10-sitio-demo` → «sitio alojado gratis»; abrir la página en otro teléfono y mostrar el contador de GoatCounter.

QR y direcciones de prueba, con el resultado esperado de cada uno, en [demo-qr/README.md](demo-qr/README.md).
