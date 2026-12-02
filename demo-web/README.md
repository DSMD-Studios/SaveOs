# Página de demostración: "un QR que hace algo por detrás"

Una página estática que parece el programa de un evento. Al abrirla, sin que la persona haga nada, anota en un
contador público (GoatCounter) datos que cualquier página recibe del navegador, y a los 3 segundos le **muestra** lo
que se llevó. Sirve para enseñar qué podría hacer una página maliciosa detrás de un QR, y cómo SaveOs ayuda.

## Qué recopila (y qué no)

- Sí: modelo del teléfono (si el navegador lo informa), sistema, navegador, idioma, zona horaria, tamaño de pantalla,
  tipo de conexión y hora. Son datos que ya recibe cualquier sitio.
- No: IP, ubicación, cookies, contactos, fotos, huellas por canvas/fuentes, ni formularios. GoatCounter no usa cookies.
- iPhone: Safari no dice el modelo, solo "iPhone". En Android, Chrome sí lo informa.
- Es una demostración: úsala con personas que sepan que es una demo y avísales al final.

## Montarla

1. Crea una cuenta gratis en [goatcounter.com](https://www.goatcounter.com/signup) y anota tu código
   (`CODIGO.goatcounter.com`). Ahí verás las visitas en vivo: cada una aparece como un evento con la hora, el
   modelo, el sistema y el navegador.
2. Pon ese código en [config.js](config.js) (`goatcounter: "CODIGO"`). Vacío = modo local: no envía nada.
3. Publica la carpeta `demo-web/` en GitHub Pages (o cualquier hosting estático).
4. Genera el QR de la dirección publicada:

   ```bash
   docker compose run --rm -e DEMO_SITE_URL=https://USUARIO.github.io/REPO/ shell gradle :core:test --tests '*DemoQrTest*' --no-daemon
   ```

   La imagen queda en `core/build/demo-qr/10-sitio-demo.png`.
5. Escanéalo con SaveOs (**Revisar**): debe avisar de que es un sitio alojado gratis. Luego ábrelo con otro teléfono
   y mira el contador en otra pestaña.

## Probar en local

```bash
cd demo-web && python -m http.server 8765
```

GoatCounter no cuenta desde `localhost`, así que en local solo se ve la pantalla, no el registro.
