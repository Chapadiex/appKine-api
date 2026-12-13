# AKINE — Cambios en vivo (12/12/2026)

Agenda, Caja y las pantallas del paciente (ficha y cuenta corriente) se actualizan solas cuando otra persona, el asistente o el bot de Telegram graba algo.
Maqueta aprobada: «Maqueta actualización en vivo AKINE 12-12-2026».

## Cómo viaja un cambio

```
servicio graba ──COMMIT──> trigger (V102) ──pg_notify('akine_cambios')──> EscuchaDeCambios (LISTEN)
   ──> CambiosEnVivo (reparto por sede y tema) ──SSE──> pestañas de esa sede ──> la pantalla relee lo suyo
```

1. **En la base, no en el código.** Triggers por sentencia en `turno_evento` (insert), `turno` (update),
   `recepcion` (insert/update), `movimiento_caja` (insert) y `jornada_caja` (insert/update). Cubren todos los
   caminos que graban (pantalla, asistente, Telegram, jobs) sin tocar un servicio. `pg_notify` se entrega
   recién en el COMMIT y nunca en un ROLLBACK: la pantalla no se entera de algo que no quedó grabado.
2. **El aviso no lleva datos.** `{o, s, t: turnos|caja, op: alta|cambio, ids (hasta 20), n, c: cuenta}`. La
   pantalla vuelve a pedir lo suyo por la API con sus permisos.
3. **Una conexión propia** escucha el canal (no una del pool). Si se corta, reintenta con espera de 1 a 30 s.
   Apagable con `akine.cambios-en-vivo.enabled=false`.
4. **SSE y no WebSocket.** El aviso va en un solo sentido (servidor → navegador), por HTTP común: pasa por
   Cloudflare y nginx como cualquier pedido (`X-Accel-Buffering: no`), y el navegador lo lee con `fetch`
   llevando el `Authorization` de siempre.

## Endpoint

`GET /api/v1/consultorios/{consultorioId}/cambios` (`text/event-stream`)

- La sede tiene que ser la del contexto de la sesión; si no, 404.
- «turnos» llega solo a quien tiene `turno:read` en la sede, «caja» solo a quien tiene `caja:operate`. Sin
  ninguno de los dos, 403.
- Eventos: `listo` al conectar (la pantalla relee al reconectarse, por si se perdió algo) y `cambio` con
  `{tema, tipo, ids, cuentaId}`. Latido (comentario) cada 25 s: Cloudflare corta a los 100 s sin datos.
- El servidor cierra a los 30 minutos y el cliente se reconecta solo.
- `cuentaId` es quien lo hizo (reserva, cancelación, movimiento) o `null` si no se sabe (llegada, jornada): la
  pantalla no avisa de lo que hizo la misma cuenta.

## Límites

- Una sola instancia del API hoy. Con varias, cada una escucha el canal: el reparto ya funciona igual porque el
  aviso sale de la base.
- Los triggers son por sentencia: un insert de varias filas en una sola sentencia es un aviso por sede. Si se graban de a una (JPA), llegan varios avisos seguidos y la pantalla los junta antes de releer.
- Sin nadie escuchando, `pg_notify` no acumula nada.

## Pantallas del paciente (V103, 12/12/2026)

- El aviso suma `p` (en el SSE, `personaIds`): los pacientes afectados, hasta 20. Lo llevan `turnos` y `cobros`; `caja` no.
- Tema `cobros`: trigger en `cobro`; alta al registrarlo (cuenta: quien cobró) y cambio al anularlo o modificarlo (cuenta:
  quien lo anuló). Llega solo a quien tiene `cobro:register`, el mismo permiso con el que se leen los cobros del paciente.
- La ficha y la cuenta corriente reaccionan solo a los avisos cuyo `personaIds` incluye a su paciente.
