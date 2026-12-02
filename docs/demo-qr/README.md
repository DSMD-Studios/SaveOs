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

## Lo que estos QR no prueban

- Un QR falso con datos propios y un formato válido (el caso `09`) no se puede distinguir de uno real mirando solo su
  contenido. Solo el emisor puede confirmarlo; por eso SaveOs lo dice y pide comparar el nombre en la app del banco.
- No se modifican QR reales de bancos: los de Yape, Altoke, Banco Ganadero y Yolo Pago son opacos y parecen firmados o
  cifrados, así que alterarlos probablemente los invalida (es una inferencia por estadística, no está confirmada).
