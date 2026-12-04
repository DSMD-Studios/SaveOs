# Arquitectura de SaveOs (UML)

Los diagramas están en Mermaid: GitHub y VS Code (con la extensión de Mermaid) los dibujan directamente.

| # | Diagrama | UML | Qué muestra |
|---|----------|-----|-------------|
| 1 | Componentes y módulos | Componentes | Módulos `core` y `app`, almacenes y servicios externos |
| 2 | Clases de `core` | Clases | Lógica pura (DNS, detector, QR) sin Android |
| 3 | Clases de `app` | Clases | Actividades, servicio VPN, almacenamiento y avisos |
| 4 | Consulta DNS | Secuencia | Camino de una consulta desde el navegador hasta la respuesta |
| 5 | Revisión de un QR | Secuencia | «Compartir con… SaveOs» |
| 6 | Actualización de listas | Secuencia | Descarga y recarga en caliente |
| 7 | Estados de la protección | Estados | Ciclo de vida del servicio VPN |
| 8 | Despliegue | Despliegue | Build, CI, teléfono y sitio de demostración |

---

## 1. Componentes y módulos

```mermaid
flowchart LR
    subgraph OS["Sistema Android"]
        direction TB
        BROWSER["Navegador y apps"]
        SHARE["Menu Compartir"]
        NOTIF["Notificaciones<br/>y ventana superpuesta"]
        SCHED["JobScheduler"]
    end

    subgraph APP[":app (Android)"]
        direction TB
        UI["Interfaz<br/>MainActivity · CheckActivity<br/>ui/* Compose"]
        VPN["Proteccion DNS<br/>ShieldVpnService · TunSession<br/>DohClient"]
        ALERTS["Avisos<br/>BlockNotifier · OverlayAlert<br/>AllowReceiver"]
        DATA["Datos locales<br/>ListRepository · ListUpdateJob<br/>Exceptions · BlockHistory<br/>TrustedQrStore"]
    end

    subgraph CORE[":core (Kotlin puro, sin Android)"]
        direction TB
        DNS["DNS<br/>DnsFilter · DnsParser · DnsResponse<br/>DnsCache · UdpPacket"]
        DET["Deteccion<br/>Detector · Blocklist · AllowList<br/>Impersonation · Brands · Homograph"]
        QR["QR<br/>QrContent · QrReader · QrFingerprint<br/>TrustedQrs · FreeHosting"]
    end

    subgraph STORE["Almacenamiento del telefono"]
        direction TB
        FILES[("Listas descargadas<br/>y preferencias")]
        ASSET[("assets/blocklist.txt")]
    end

    subgraph EXT["Servicios externos"]
        direction TB
        CF["Cloudflare 1.1.1.1<br/>Quad9 9.9.9.9"]
        LISTS["URLhaus y<br/>Phishing.Database"]
    end

    BROWSER -- "DNS UDP 53 via TUN" --> VPN
    SHARE -- "ACTION_SEND" --> UI
    SCHED --> DATA
    ALERTS --> NOTIF

    UI --> VPN
    UI --> DATA
    UI --> QR
    UI --> DET
    VPN --> DNS
    VPN -- "onFlagged" --> ALERTS
    VPN --> DATA
    DNS --> DET
    ALERTS --> DATA
    DATA -- "reloadLists" --> VPN

    DATA --> FILES
    DATA --> ASSET
    DATA -- "HTTPS" --> LISTS
    VPN -- "DoH" --> CF

    classDef core fill:#e3f2fd,stroke:#1565c0
    classDef app fill:#e8f5e9,stroke:#2e7d32
    classDef ext fill:#fff3e0,stroke:#ef6c00
    class DNS,DET,QR core
    class UI,VPN,ALERTS,DATA app
    class CF,LISTS ext
```

**Regla de dependencia:** `:app` depende de `:core`; `:core` no conoce Android ni la red. Por eso toda la lógica de decisión se prueba en JVM puro dentro de Docker.

---

## 2. Diagrama de clases: `:core`

```mermaid
classDiagram
    direction LR

    class Verdict {
        <<enumeration>>
        ALLOW
        SUSPICIOUS
        BLOCK
    }
    class Decision {
        <<data>>
        +host: String
        +verdict: Verdict
        +reason: String
    }
    class Detector {
        -blocklist: Blocklist
        -allowList: AllowList
        -impersonation: Impersonation
        +evaluate(host) Decision
        +evaluateAliases(host, aliases) Decision?
        -evaluateInternational(h) Decision
    }
    class Blocklist {
        -hashes: LongArray
        +size: Int
        +matches(host) Boolean
        +build(domains)$ Blocklist
        +fromLines(lines)$ Blocklist
        +parseExternal(lines)$ Sequence
    }
    class AllowList {
        +isAllowed(host, now) Boolean
        +active(now) Map
    }
    class Impersonation {
        +isOfficial(host) Boolean
        +check(host) Decision?
    }
    class Brand {
        <<data>>
    }
    class Brands {
        <<object>>
        +all: List~Brand~
    }
    class Homograph {
        <<object>>
        +decode(h) String?
        +suspicion(unicode) String?
        +fold(unicode) String
    }

    class DnsFilter {
        -cache: DnsCache
        -resolve: ByteArray → ByteArray
        +handle(query, detector) Outcome
    }
    class Outcome {
        +answer: ByteArray?
        +flagged: Decision?
    }
    class DnsCache {
        +get(query) ByteArray?
        +put(query, response)
    }
    class DnsParser {
        <<object>>
        +parseQueryName(query) String?
        +parseCnames(response) List
    }
    class DnsResponse {
        <<object>>
        +error(query, code) ByteArray
    }
    class UdpPacket {
        +destinationPort: Int
        +payload: ByteArray
        +parse(buf, len)$ UdpPacket?
        +buildReply(answer) ByteArray
    }

    class QrContent {
        <<sealed interface>>
        +parse(raw)$ QrContent
        +findLink(text)$ Link?
        +allLinks(text)$ List~Link~
    }
    class Link {
        <<data>>
        +url: String
        +host: String
        +warnings: List
    }
    class Payment {
        <<data EMVCo>>
        +merchant, city, currency, amount
        +intact: Boolean
        +account: String?
    }
    class Opaque {
        <<data Yape>>
        +dataBytes: Int
        +tokenBytes: Int
    }
    class Action {
        <<data>>
        +title, detail
        +severity: Severity
    }
    class Other {
        <<data>>
        +text: String
    }
    class QrReader {
        <<object>>
        +decode(w, h, pixels) String?
    }
    class QrFingerprint {
        <<object>>
        +of(content, raw) String?
        +short(fp) String
    }
    class TrustedQrs {
        +match(content, raw) Match
        +add(entry) / remove(fp)
    }
    class FreeHosting {
        <<object>>
        +platform(host) String?
    }
    class Throttle {
        +tryAcquire(key, now) Boolean
        +forget(key)
    }
    class ListSearch {
        <<object>>
        +hostFrom(input) String?
        +findEntry(host, entries) String?
    }

    Detector --> Decision : produce
    Decision --> Verdict
    Detector o-- Blocklist
    Detector o-- AllowList
    Detector o-- Impersonation
    Detector ..> Homograph : usa
    Impersonation o-- Brands
    Brands *-- Brand

    DnsFilter o-- DnsCache
    DnsFilter ..> Detector : consulta
    DnsFilter ..> DnsParser
    DnsFilter ..> DnsResponse
    DnsFilter *-- Outcome
    Outcome --> Decision

    QrContent <|.. Link
    QrContent <|.. Payment
    QrContent <|.. Opaque
    QrContent <|.. Action
    QrContent <|.. Other
    Payment o-- Link
    Action o-- Link
    Other o-- Link
    QrContent ..> FreeHosting : avisos de Link
    QrFingerprint ..> QrContent
    TrustedQrs ..> QrFingerprint
```

---

## 3. Diagrama de clases: `:app`

```mermaid
classDiagram
    direction TB

    class MainActivity {
        <<Activity>>
        -refresh()
        -allow(host, until)
        -search(input)
    }
    class CheckActivity {
        <<Activity · ACTION_SEND>>
        -analyze(text, image) CheckResult
        -decode(uri) String?
        -render(qr, raw) CheckResult
        -withTrust(base, qr, raw)
    }
    class ShieldVpnService {
        <<VpnService>>
        -session: TunSession?
        +isRunning: Boolean$
        +loadedEntries: Int$
        +reloadLists(ctx)$
        -connect()
        -establish(blocklist)
        -shutdown()
    }
    class TunSession {
        +detector: Detector
        -filter: DnsFilter
        -workers: ThreadPoolExecutor
        +start()
        +stop()
        -readLoop()
        -handle(packet)
        -reply(packet, answer)
    }
    class DohClient {
        -endpoints: List~URL~
        +resolve(query) ByteArray
    }
    class ListRepository {
        <<object>>
        +load(ctx) Blocklist
        +update(ctx) Boolean
        +summaries(ctx) List~ListSummary~
        +listsContaining(ctx, host)
        +updatedAt(ctx) Long
    }
    class ListSource {
        <<data>>
    }
    class ListUpdateJob {
        <<JobService · diario, Wi-Fi>>
        +schedule(ctx)$
    }
    class Exceptions {
        <<object>>
        +get(ctx) AllowList
        +allow(ctx, host, until)
        +remove(ctx, host)
    }
    class BlockNotifier {
        <<object>>
        +report(ctx, decision)
        +dismiss(ctx, host)
    }
    class OverlayAlert {
        <<object>>
        +canShow(ctx) Boolean
        +show(ctx, decision, onAllow, onFailure)
    }
    class AllowReceiver {
        <<BroadcastReceiver>>
    }
    class BlockHistory {
        <<singleton SQLite>>
        +add(host, time, blocked, reason)
        +recent(n) List~BlockedEntry~
        +blockedSince(t) Int
        +clear()
    }
    class TrustedQrStore {
        <<object>>
        +get(ctx) TrustedQrs
        +add(ctx, entry) Boolean
        +remove(ctx, fp)
    }
    class ThemeSetting {
        <<object>>
    }
    class UiScreens {
        <<package ui>>
        HomeScreens
        ListsScreen
        CheckScreen
        DetailDialog
        Theme
    }

    class Detector { <<core>> }
    class DnsFilter { <<core>> }
    class Throttle { <<core>> }
    class TrustedQrs { <<core>> }
    class Blocklist { <<core>> }

    MainActivity --> UiScreens
    MainActivity ..> ShieldVpnService : inicia / detiene
    MainActivity ..> ListRepository
    MainActivity ..> Exceptions
    MainActivity ..> BlockHistory
    MainActivity ..> ThemeSetting

    CheckActivity --> UiScreens
    CheckActivity ..> Detector
    CheckActivity ..> TrustedQrStore
    CheckActivity ..> ListRepository
    CheckActivity ..> Exceptions

    ShieldVpnService *-- TunSession
    ShieldVpnService ..> ListRepository : load()
    ShieldVpnService ..> ListUpdateJob : schedule()
    ShieldVpnService ..> BlockNotifier : onFlagged
    TunSession *-- DnsFilter
    TunSession o-- Detector
    TunSession o-- DohClient

    ListRepository *-- ListSource
    ListRepository ..> Blocklist : construye
    ListUpdateJob ..> ListRepository : update()
    ListUpdateJob ..> ShieldVpnService : reloadLists()

    BlockNotifier o-- Throttle
    BlockNotifier ..> BlockHistory
    BlockNotifier ..> OverlayAlert
    BlockNotifier ..> AllowReceiver : PendingIntent
    BlockNotifier ..> Exceptions
    AllowReceiver ..> Exceptions
    TrustedQrStore ..> TrustedQrs
```

---

## 4. Secuencia: una consulta DNS

```mermaid
sequenceDiagram
    autonumber
    actor U as Usuario
    participant B as Navegador
    participant T as TUN (10.111.0.2)
    participant S as TunSession
    participant F as DnsFilter
    participant D as Detector
    participant C as DnsCache
    participant H as DohClient
    participant R as Cloudflare / Quad9
    participant N as BlockNotifier

    U->>B: abre example.net
    B->>T: consulta UDP al puerto 53
    T->>S: paquete (readLoop, poll 500 ms)
    S->>S: UdpPacket.parse() · solo puerto 53
    S->>F: handle(payload, detector) en un hilo del pool

    F->>D: evaluate(host)
    Note over D: 1 excepciones del usuario<br/>2 dominios oficiales<br/>3 lista de bloqueo<br/>4 imitación de marcas<br/>5 punycode / homógrafos

    alt Verdict = BLOCK
        F-->>S: Outcome(NXDOMAIN, decision)
    else ALLOW o SUSPICIOUS
        F->>C: get(query)
        alt acierto de caché
            C-->>F: respuesta guardada
        else fallo de caché
            F->>H: resolve(query)
            H->>R: POST /dns-query (DoH)
            alt responde
                R-->>H: respuesta DNS
                H-->>F: bytes
                F->>C: put(query, respuesta)
            else error de red
                H--xF: IOException
                F-->>S: Outcome(SERVFAIL, null)
            end
        end
        F->>D: evaluateAliases(host, CNAMEs)
        opt algún alias está en la lista
            F-->>S: Outcome(NXDOMAIN, BLOCK por alias)
        end
        F-->>S: Outcome(respuesta, decisión si es SUSPICIOUS)
    end

    S->>T: buildReply() y escribe en la TUN
    T-->>B: respuesta DNS
    opt flagged != null
        S->>N: onFlagged(decision) · después de responder
        N->>N: Throttle · BlockHistory.add()
        N-->>U: pop-up o notificación «Permitir 10 min / siempre»
    end
```

---

## 5. Secuencia: revisar un QR o un enlace

```mermaid
sequenceDiagram
    autonumber
    actor U as Usuario
    participant A as Otra app / Galería
    participant K as CheckActivity
    participant Q as QrReader
    participant P as QrContent
    participant D as Detector
    participant L as ListRepository
    participant T as TrustedQrs
    participant V as CheckResultScreen

    U->>A: Compartir con… SaveOs
    A->>K: ACTION_SEND (imagen content:// o texto)
    K->>V: Analyzing()
    par hilo «escudo-revision»
        alt imagen
            K->>K: decode(uri): solo content://, reduce tamaño
            K->>Q: decode(w, h, pixels)
            Q-->>K: texto del QR o null
        else texto
            K->>P: findLink(texto) o parse(texto)
        end
        K->>P: parse(raw)
        P-->>K: Link, Payment, Opaque, Action u Other
        opt hay enlaces
            K->>L: load() (lazy, una sola vez)
            L-->>K: Blocklist
            K->>D: evaluate(host) por cada enlace
            D-->>K: Decision
        end
        opt Payment u Opaque
            K->>T: match(fingerprint)
            T-->>K: Same / SameNameOtherAccount / Unknown
        end
        K->>K: render() → CheckResult (DANGER, CAUTION, PAYMENT, UNKNOWN, NEUTRAL)
    end
    K->>V: CheckResultScreen(resultado)
    V-->>U: veredicto con motivos
    opt guardar como confiable
        U->>K: onSave
        K->>T: add(entry) vía TrustedQrStore
    end
    opt abrir el enlace
        U->>K: onOpen (acción explícita, nunca automática)
    end
```

---

## 6. Secuencia: actualización de listas

```mermaid
sequenceDiagram
    autonumber
    participant J as JobScheduler
    participant UJ as ListUpdateJob
    participant LR as ListRepository
    participant UH as URLhaus
    participant PD as Phishing.Database
    participant FS as Archivos locales
    participant VS as ShieldVpnService
    participant TS as TunSession

    Note over VS,UJ: ShieldVpnService.establish() programa el job diario
    J->>UJ: onStartJob (Wi-Fi, cada 24 h)
    UJ->>LR: update(ctx)
    par fuentes en paralelo
        LR->>UH: GET urlhaus-filter-hosts.txt
        UH-->>LR: hosts (máx. 40 MB)
    and
        LR->>PD: GET phishing-domains-ACTIVE.txt
        PD-->>LR: dominios (máx. 40 MB)
    end
    LR->>FS: guarda cada lista y updatedAt
    UJ->>VS: reloadLists(ctx)
    VS->>LR: load(ctx)
    LR-->>VS: Blocklist (hashes de 64 bits)
    VS->>TS: detector = Detector(nueva lista, excepciones)
    Note over TS: @Volatile: la siguiente consulta ya usa la lista nueva.<br/>La caché DNS no se invalida porque se consulta DESPUÉS del detector.
```

---

## 7. Máquina de estados del servicio VPN

```mermaid
stateDiagram-v2
    [*] --> Apagado

    Apagado --> Conectando : onStartCommand(start)\nshowForeground()
    Conectando --> Activo : listas leídas → establish()\nTunSession.start()
    Conectando --> Apagado : fallo al abrir la VPN\nshutdown()
    Conectando --> Apagado : ACTION_STOP\n(attempt++ invalida el arranque)

    state Activo {
        [*] --> Escuchando
        Escuchando --> Escuchando : consulta DNS\n(hilo del pool)
        Escuchando --> Escuchando : reloadLists()\ncambia el Detector
    }

    Activo --> Apagado : ACTION_STOP
    Activo --> Apagado : onRevoke()\n(otra VPN o permiso retirado)
    Activo --> Apagado : fallo en la TUN\nonFailure → shutdown()

    Apagado --> [*]
```

La interfaz lee `ShieldVpnService.isRunning` (estado de Compose) y deriva `Protection { ON, OFF, BROKEN }`.

---

## 8. Despliegue

```mermaid
flowchart LR
    subgraph DEV["«node» PC de desarrollo"]
        SRC["Código fuente\n:core + :app"]
        DOCK["Docker\nJDK + Gradle + Android SDK"]
        SRC --> DOCK
    end

    subgraph GH["«node» GitHub"]
        REPO[("Repositorio")]
        CI["GitHub Actions\ngradle :core:test\n:app:testDebugUnitTest\n:app:lintDebug\n:app:assembleDebug"]
        PAGES["GitHub Pages\ndemo-web/"]
        REPO --> CI
        REPO --> PAGES
    end

    subgraph PH["«node» Teléfono Android"]
        APK["app-debug.apk\nSaveOs"]
    end

    subgraph VIS["«node» Teléfono de la víctima de la demo"]
        BR["Navegador"]
    end

    GC["GoatCounter\ncontador público"]
    QRIMG["QR de demostración\ndocs/demo-qr/*.png"]

    DOCK -- "APK debug" --> APK
    DEV -- "git push" --> REPO
    CI -- "artefacto app-debug" --> APK
    DOCK -- "DemoQrTest genera" --> QRIMG
    QRIMG -- "se escanea" --> BR
    BR -- "HTTPS" --> PAGES
    PAGES -. "datos del navegador" .-> GC
    APK -. "Revisar: avisa «sitio gratis»" .-> QRIMG
```

---

## Decisiones de diseño que se ven en los diagramas

- **Núcleo puro y probable:** `:core` no importa Android. `DnsFilter` recibe la función de resolución por parámetro, así que se prueba sin red.
- **Decidir antes de la caché:** una lista nueva o una excepción valen al instante, aunque haya respuestas guardadas.
- **Protección sin hueco:** `ShieldVpnService` lee las listas antes de abrir la VPN; la primera descarga se aplica después con `reloadLists()`.
- **Solo DNS:** la ruta de la VPN es únicamente `10.111.0.2/32`; el resto del tráfico no pasa por la app, y la propia app queda excluida para que el DoH no vuelva a entrar.
- **Aviso después de responder:** `onFlagged` se invoca tras escribir la respuesta, para no retrasar la consulta.
- **Revisión de QR sin efectos:** `CheckActivity` nunca abre nada sola y solo acepta imágenes `content://`.
