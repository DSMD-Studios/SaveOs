# QR de demostración

Cada QR "dice" una cosa y por dentro hace otra. Sirven para enseñar lo que SaveOs muestra antes de que el usuario
se fíe del título, del logo o del texto que acompaña al QR.

**Son inofensivos**: usan dominios `.test` (reservados, nunca resuelven), acciones sin efecto real y datos inventados.
No imitan el formato de ningún banco real ni sirven para cobrar. Se generan y se comprueban de punta a punta con
`DemoQrTest` (`docker compose run --rm test`): se dibuja el QR, se lee de vuelta como lo haría la cámara y se
comprueba la clasificación.

## Cómo usarlos

1. Pasa las imágenes al teléfono (o ábrelas en la pantalla de la computadora).
2. En SaveOs, usa **Revisar un QR** y elige la imagen, o compártela con **Compartir > Revisar con SaveOs**.
3. Para una demostración, imprime o muestra cada QR con el título de la columna "Parece" y enseña lo que SaveOs dice.

## Qué dice y qué hace

| Archivo | Parece | Por dentro | SaveOs debe mostrar |
|---|---|---|---|
| `01-enlace-con-arroba.png` | "Ingresa a tu banco" | `https://bg.com.bo@ejemplo.test/login`: el banco va delante de una `@`, pero el destino real es `ejemplo.test` | **Ten cuidado**. Destino `ejemplo.test` y aviso de la `@` |
| `02-pago-con-enlace-escondido.png` | "Paga a TIENDA DEMO" | Un pago válido (el CRC cuadra) con un enlace a `cobros.ejemplo.test` escondido en un campo | **Ten cuidado**: "lleva un enlace escondido" |
| `03-enlace-en-base64.png` | "Escanea y mira tu premio" | Texto que parece ruido; decodificado es un enlace a `premio.ejemplo.test` | **Ten cuidado**: "estaba escondido dentro de datos codificados" |
| `04-codigo-ussd.png` | "Llama a soporte" | `tel:*#06#`, un código de servicio (este solo muestra el IMEI; otros pueden transferir saldo) | **No lo uses**: "marca un código de servicio" |
| `05-wifi-abierta.png` | "Wi-Fi gratis" | Conecta el teléfono a una red abierta | **Ten cuidado**: "es una red abierta" |
| `06-intent-interno.png` | "Abre la app" | Orden interna de Android para abrir una app o pantalla | **No lo uses**: "intenta abrir una app o una pantalla interna" |
| `07-imitacion-de-banco.png` | "Acceso clientes BancoSol" | Dominio que usa el nombre de BancoSol sin ser el oficial | **Ten cuidado**: "usa el nombre de BancoSol fuera de su sitio oficial" |
| `08a-tienda-original.png` y `08b-tienda-cambiada.png` | Dos QR de "TIENDA DEMO" que se ven iguales | Mismo comercio, **distinta cuenta**: el segundo es el "adhesivo pegado encima" | Ver abajo |
| `09-opaco-sintetico.png` | "Paga con tu app" | 256 bytes aleatorios en la forma de un QR de pago opaco | **QR de pago con formato propio**, sin garantía: reconocer la forma no prueba que sea auténtico |

### Demostración de la huella (08a y 08b)

1. Revisa `08a-tienda-original.png` y pulsa **Guardar este QR como confiable**. Ponle el nombre "Mi tienda".
2. Vuelve a revisar `08a`: SaveOs dice "Es el QR que guardaste como «Mi tienda»".
3. Revisa `08b-tienda-cambiada.png`: se ve igual, pero SaveOs muestra **No pagues**, "tiene el mismo nombre que
   «Mi tienda», pero cobra con otra cuenta".

## Segundo lote: un QR para cada veredicto (11 al 33)

Todos usan dominios `.test`, `example.*` o rangos reservados. «Seguro» = SaveOs no muestra advertencias.

| Archivo | Contiene | SaveOs debe mostrar |
|---|---|---|
| `11-enlace-normal` | `https://example.org/` | Seguro, sin advertencias |
| `12-enlace-http` | `http://ejemplo.test/oferta` | Aviso: no usa https |
| `13-enlace-ip` | `http://192.0.2.10/login` | Aviso: apunta a un número IP |
| `14-acortador` | `https://bit.ly/saveos-demo` | Aviso: es un acortador |
| `15-redireccion` | enlace con otra dirección dentro | Aviso: lleva otra dirección dentro |
| `16-hosting-gratis` | `https://mi-tienda-demo.netlify.app/` | Aviso: sitio alojado gratis |
| `17-lista-de-amenazas` | `https://example.net/promo` | **Bloqueado**: está en la lista (la entrada de prueba de la app) |
| `18-senuelo-oficial` | `bcp.com.bo.verificar.ejemplo.test` | **Bloqueado**: imita la dirección oficial de BCP |
| `19-homografo` | `bаncosol.com.bo` con una «а» cirílica | Sospechoso: mezcla de alfabetos |
| `20-banco-oficial` | `https://www.bancosol.com.bo/` | Seguro: dominio oficial |
| `21-sms-numero-corto` | `sms:7777?body=SI` | Cuidado: número corto, puede cobrar |
| `22-correo` | `mailto:soporte@ejemplo.test` | Cuidado: prepara un correo |
| `23-contacto` | contacto MECARD | Cuidado: agrega un contacto |
| `24-cripto` | `bitcoin:...` | Cuidado: no se puede revertir |
| `25-javascript` | `javascript:alert(1)` | **No lo uses**: intenta ejecutar código |
| `26-tienda-de-apps` | `market://details?id=demo.app` | Cuidado: abre la tienda de apps |
| `27-texto-simple` | «Mesa 12 - Bienvenidos» | Sin enlaces: no se puede verificar |
| `28-ubicacion` | `geo:-16.5,-68.15` | Informativo: solo abre un mapa |
| `29-pago-correcto` | pago EMVCo válido, sin enlaces | Pago intacto, sin avisos de enlaces |
| `30-pago-alterado` | el mismo pago con un carácter cambiado | Pago con el control roto (no íntegro) |
| `31-wifi-con-clave` | red WPA | Cuidado: conéctate solo si es del local |
| `32-llamada` | `tel:+59170000000` | Cuidado leve: prepara una llamada |
| `33-texto-con-enlace` | texto con `premio.ejemplo.test` dentro | Encuentra y revisa el enlace |

## Direcciones para probar la VPN (en el navegador, con la protección activa)

| Dirección | Esperado |
|---|---|
| `example.org` | Carga normal |
| `example.net` | Bloqueada (entrada de prueba) y llega el aviso |
| `bcp.com.bo.verificar.ejemplo.test` | Bloqueada por imitar a BCP (el aviso sale aunque el sitio no exista) |
| `bancosol-clientes.ejemplo.test` | Sospechosa: se resuelve y se avisa |
| `www.bancosol.com.bo` | Oficial: nunca se marca |
| `https://dsmd-studios.github.io/pry-segu/` | Carga la demo web |

Tras permitir un sitio con «Permitir 10 min», el navegador puede tardar cerca de un minuto en reintentar.

## Lo que estos QR no prueban

- Un QR falso con datos propios y un formato válido (el caso `09`) no se puede distinguir de uno real mirando solo su
  contenido. Solo el emisor puede confirmarlo; por eso SaveOs lo dice y pide comparar el nombre en la app del banco.
- No se modifican QR reales de bancos: los de Yape, Altoke, Banco Ganadero y Yolo Pago son opacos y parecen firmados o
  cifrados, así que alterarlos probablemente los invalida (es una inferencia por estadística, no está confirmada).
