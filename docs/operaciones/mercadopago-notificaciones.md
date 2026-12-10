# Avisos de Mercado Pago: cómo llegan y qué hay que habilitar

Cómo le avisa Mercado Pago a AKINE que un pago cambió, qué hace el backend con cada aviso y qué
tiene que dejar pasar el borde (proxy, WAF, CDN) para que lleguen. El diseño está en
[`../diseno/AKINE-pago-mercadopago.md`](../diseno/AKINE-pago-mercadopago.md) §6.2. Este documento
cuenta lo que se comprobó con pagos reales de prueba el 09 y 10/12/2026.

## 1. Recorrido

1. Al crear el pago, el backend manda `notification_url` dentro de la preferencia
   (`AKINE_MP_NOTIFICATION_URL`, que tiene que terminar en `/api/v1/public/mercadopago/notificaciones`).
   Esa URL tiene prioridad sobre la configurada en el panel de Mercado Pago, así que cada entorno
   recibe los avisos de sus propios pagos aunque varios compartan la misma aplicación.
2. Cuando el pago cambia (aprobado, rechazado, pendiente, devuelto), Mercado Pago hace
   `POST <notification_url>?...`. No reintenta solo una vez: ante un error o un bloqueo reintenta
   durante horas con intervalos crecientes.
3. El backend valida la firma, **vuelve a consultar el pago** a Mercado Pago con el access token y
   aplica el resultado al intento por `external_reference`. Del aviso solo se usa el id: el cuerpo
   no se cree nunca.

El aviso no es el único camino. Cuando el comprador vuelve de Mercado Pago a AKINE, la página de
resultado también consulta el pago (§6.4 del diseño). Sin avisos, un pago se confirma igual **si el
comprador vuelve**. Si cierra la pestaña antes, el pago queda sin aplicar hasta que llegue un aviso.

## 2. Desde dónde llegan

Los avisos salen de servidores de Mercado Pago en la nube, **en EE. UU.**, aunque el pago sea en
pesos y entre cuentas argentinas. En las pruebas llegaron desde:

| Red | Ejemplos de IP | Ubicación |
|---|---|---|
| Google Cloud | `35.245.20.104`, `35.245.91.34`, `35.186.182.146` | EE. UU. |
| Amazon Web Services | `18.213.114.129`, `54.88.218.97` | EE. UU. |

Mercado Pago no publica un rango fijo de IPs, y en un mismo día llegaron desde dos nubes. Por eso
**no se filtra por IP ni por país**: lo que protege es la firma más la consulta del pago.

## 3. Qué tiene que dejar pasar el borde

Si delante del frontend hay un WAF o una CDN con reglas por país, bots o reputación de IP (por
ejemplo Cloudflare), tiene que dejar pasar **solo** esto:

```
POST /api/v1/public/mercadopago/notificaciones
```

Ejemplo para una regla propia de Cloudflare que deja entrar solo a algunos países:

```
(not ip.geoip.country in {"AR" "CL"} and not (http.request.method eq "POST" and http.request.uri.path eq "/api/v1/public/mercadopago/notificaciones"))
```

- La excepción es por método y ruta, no por país: abrir EE. UU. dejaría pasar cualquier cosa.
- Un `GET` a la misma ruta sigue bloqueado. Mercado Pago siempre usa `POST`.
- Si el bloqueo es *Bot Fight Mode* de Cloudflare, en el plan gratuito no admite excepciones por
  ruta: hay que apagarlo o usar *Super Bot Fight Mode*.

**Síntoma de un borde que bloquea:** los pagos se aprueban en Mercado Pago, pero en el log de acceso
del frontend no aparece ningún `POST .../mercadopago/notificaciones`. En los eventos de seguridad
del WAF aparecen bloqueados, con agente `MercadoPago WebHook v1.0` o `MercadoPago Feed v2.0`.

## 4. Los dos formatos de aviso

Por cada pago llegan dos familias de avisos a la misma URL:

| Agente | Query | Firma | Respuesta de AKINE |
|---|---|---|---|
| `MercadoPago WebHook v1.0` | `?data.id=<pago>&type=payment` | `x-signature` válida | **200**, y se procesa el pago |
| `MercadoPago Feed v2.0` (IPN) | `?id=<pago>&topic=payment` o `?id=<orden>&topic=merchant_order` | `x-signature` que no valida con el manifiesto de los webhooks | **401** `Notificacion de Mercado Pago con firma invalida` |

El que importa es el `WebHook v1.0`: trae lo mismo y su firma valida. Los `Feed v2.0` se rechazan
por la regla "firma presente con HMAC inválido → 401" y no hacen falta. Efecto secundario: Mercado
Pago los reintenta y dejan advertencias `firma invalida` en el log del backend. No indican un ataque
si el agente es `MercadoPago Feed v2.0` y la IP es de las redes de la §2.

Los avisos de `merchant_order` se ignoran siempre (200 si la firma no está o valida): AKINE solo
consulta `payment` y los dos tipos del débito automático.

## 5. Cómo comprobar que llegan

1. Hacer un pago de prueba (`docs/qa/pago-mercadopago.md`). En modo prueba, el email del pagador
   tiene que ser el de un **usuario comprador de prueba**: con otro email el checkout responde "No
   podés pagar con este e-mail". El nombre del titular decide el resultado (`APRO` aprueba).
2. En el log de acceso del frontend, en uno o dos minutos:

   ```bash
   docker logs --since 10m <contenedor-web> | grep 'mercadopago/notificaciones'
   ```

   Tiene que aparecer `POST ...?data.id=<pago>&type=payment` con **200** y agente
   `MercadoPago WebHook v1.0`.
3. En el log del backend, el pago aplicado (por ejemplo `Compra directa pagada` para la compra
   pública) y, en la base, el intento en `APROBADO`:

   ```sql
   SELECT referencia, estado, estado_mp, pago_mp_id FROM intento_de_pago ORDER BY id DESC LIMIT 5;
   ```

Para probar solo el borde, sin pagar: un `POST` a la ruta desde una IP de fuera del país tiene que
llegar al log del frontend; un `GET` desde afuera tiene que seguir bloqueado. `check-host.net` sirve
para el `GET` (solo hace `GET`); el `POST` real lo manda Mercado Pago con un pago de prueba.

## 6. Diagnóstico rápido

| Síntoma | Causa probable | Dónde mirar |
|---|---|---|
| Ningún `POST` en el log del frontend | El borde bloquea (§3) o `AKINE_MP_NOTIFICATION_URL` mal | Eventos del WAF; `notification_url` del pago en `GET /v1/payments/{id}` |
| `POST` con 401 y agente `WebHook v1.0` | `AKINE_MP_WEBHOOK_SECRET` no es la clave de la aplicación | Panel de Mercado Pago → Webhooks → clave secreta |
| `POST` con 401 y agente `Feed v2.0` | Esperado (§4) | — |
| `POST` con 404 | Pago en línea apagado (`AKINE_MP_ENABLED=false`) | `.env.api` |
| `POST` con 500 | Mercado Pago no respondió a la consulta o error interno: Mercado Pago reintenta | Log del backend, `level=ERROR` |
| Intento queda en `CREADO` | El comprador no volvió y el aviso no llegó | Las filas anteriores |
