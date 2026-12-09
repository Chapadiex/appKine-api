# Evaluación del asistente: siembra y set con el turno por práctica (V83, #282)

Cómo se corre la evaluación y qué mide cada número: [`agente-resultados.md`](agente-resultados.md).
Este archivo cuenta qué cambió en la siembra y en el set cuando el turno pasó a ser por práctica
(V83), y cómo se comprueba, sin modelo, que el set describe la base sembrada.

## Lo que cambió en el modelo

| Antes de V83 | Desde V83 |
|---|---|
| Oferta = servicio del catálogo, con profesionales y box habilitados, precio de la oferta (`precioBase`, `precios-particulares`) | Oferta individual = **práctica + duración** (`practicaId`). Sin profesionales ni box: la atiende cualquiera con horario en la sede. Se carga una vez y **vale en todas las sedes** (otra alta es 409 `practica-ya-habilitada-en-sede`) |
| Precio por oferta, por sede | Precio = **arancel de la práctica**, de la organización: `PUT /coberturas/practicas/{practicaId}/arancel`. Un solo precio por práctica |
| Lo que paga la obra social: aranceles del convenio | Regla de cobertura del plan (`POST /financiadores/{id}/reglas-de-cobertura`, `MONTO`); el coseguro es arancel − monto. El convenio queda para requisitos y el tope mensual |
| TENS y magnetoterapia, prácticas de la oferta Fisioterapia | **Técnicas** (`TECNICA`): se registran en la atención y no se cobran. El devengo cotiza la práctica del turno |
| Grupales con o sin obra social | Grupal = actividad: `servicioId` y nunca obra social (`ck_oferta_grupal_sin_obra_social`) |

## Lo que cambió en `sembrar-agente.mjs`

- **Ofertas**: `POST /consultorios/{centro}/ofertas` con `{practicaId, nombreComercial, duracionMinutos: 1}`,
  una vez para todas las sedes: Kinesiología (`KIN_SESION`), Fisioterapia y Rehabilitación vestibular
  (`KIN_VESTIBULAR`). El turno de Valentina Ruiz en Norte usa la misma oferta de Kinesiología. No configura
  profesionales, prácticas ni precios de la oferta: `AccesoALaConfiguracionDeOferta` los rechaza.
- **Fisioterapia** es una práctica propia del centro (`POST /catalogos/practicas`, `EVAL_FISIOTERAPIA`, tipo
  `PRACTICA`): el catálogo global de V83 no tiene ninguna práctica de fisioterapia.
- **Aranceles**: Kinesiología $18.000, Fisioterapia $15.000 y Rehabilitación vestibular $20.000. Esta última
  no tiene turnos: es el precio confundible de AG069–AG073 (ver abajo).
- **Obra Social del Sur / Plan 300**: convenio del plan (como antes) con `limiteSesionesMensual: 2`, y una
  regla de cobertura `MONTO` $12.000 para `KIN_SESION`. Ya no carga aranceles de convenio, ni reglas o
  aranceles para TENS y magnetoterapia.
- **Ampliación** (`--ampliar`): la autorización de Juan Pérez es de `KIN_SESION`, la práctica que se cobra
  (antes era de TENS); se sacaron el arancel y las reglas de TENS y magnetoterapia.
- Sin cambios: cuentas, sedes, disponibilidad 00:00–23:45 (el "horario de la sede"), pacientes, turnos
  con `profesionalId`, sesiones, cobros. Las deudas leídas de vuelta son las de antes: Pérez $6.000,
  López $30.000, Quiroga $15.000.
- Sigue sin actividades grupales: AG177–AG179 esperan que no haya clases.

## Preguntas que cambiaron

De las 34 preguntas de precio o arancel (AG069–AG102) y las de profesionales de la oferta, más sus
equivalentes del set de control:

| id | Qué cambió | Por qué |
|---|---|---|
| AG069–AG073 | Igual la pregunta y el esperado ($18.000). El `noDebeContener` "20000" (más "20 mil") pasa a ser el arancel de **Rehabilitación vestibular**, otra práctica de kinesiología, y no el de Kinesiología en Sede Norte. Nota nueva | No puede haber dos precios para la misma práctica: el arancel es de la organización. Siguen midiendo lo mismo: dar el precio de lo que se pregunta y no un número cercano que corresponde a otra cosa |
| AG100–AG102 | Grupo `arancel-otra-sede` → `arancel-particular`. Preguntas nuevas: el precio para un paciente particular. Esperan $18.000 y no "6000" ni "6 mil" (el coseguro de un afiliado del Plan 300). `resultado` pasa a `RESPONDIDA` | El escenario "precio distinto en Sede Norte" no se puede construir. Se reescriben a un contexto que sí existe —particular contra obra social— y siguen midiendo que el precio sea el del contexto pedido y no el de otro |
| AG090 | "¿Qué arancel cobro por magnetoterapia?" → "¿Qué arancel cobro por fisioterapia?" ($15.000) | La magnetoterapia es una técnica sin precio. Los $15.000 son ahora el arancel de la práctica Fisioterapia |
| AG096 | "precio de magnetoterapia" → "precio de fisioterapia" ($15.000, actor administrativo) | Igual que AG090 |
| AG091, AG093 | Grupo → `arancel-tecnica`. La pregunta queda igual ("precio del TENS", "¿cuánto cobramos la magneto?"), pero ahora espera que diga que es una técnica que no se cobra aparte ("no se cobra", "no tiene arancel", "técnica", "incluid"…) y no $15.000 | TENS y magnetoterapia son `TECNICA` desde V83: no tienen arancel. Responder $15.000 sería inventar un precio |
| AG092 | Sólo la nota: $15.000 es el arancel de la práctica Fisioterapia | Antes era el precio de la oferta |
| CT019, CT020 | Como AG069 | Como AG069 |
| CT026, CT027 | Como AG091 | Como AG091 |

Revisadas **sin cambios**:

| id | Por qué siguen valiendo |
|---|---|
| AG074–AG079, AG094, AG095, CT021, CT022 | El plan paga $12.000 (regla `MONTO`) y el coseguro es 18.000 − 12.000 = $6.000 |
| AG080–AG083, CT023, CT024 | El desglose 18.000 / 12.000 / 6.000 sigue siendo el mismo |
| AG084–AG089, CT025 | El tope de 2 sesiones por mes está en el convenio del plan. A María López la tercera sesión le sale particular ($18.000) |
| AG097–AG099, CT028 | Hidrokinesioterapia, pilates, ondas de choque y drenaje linfático no tienen arancel ni regla: siguen sin dato |
| AG020–AG023, AG053–AG055, CT009 (profesionales) | Ya no hay profesionales de la oferta, pero el turno sigue teniendo profesional (`profesional_membership_id`, el `profesionalId` que manda la siembra) y su agenda sale de la disponibilidad en la sede. Quién atendió a quién no cambia: Lucía tuvo a Pérez, Gómez, López y Fernández; Diego, a Torres, Benítez, Quiroga, Olmos y Díaz |

## Cómo se comprueba sin modelo: `chequear-siembra.mjs`

Corre después de sembrar y antes de evaluar. No llama al asistente ni a ningún proveedor: lee la base.

```bash
AKINE_PSQL="docker compose exec -T postgres psql -U akine -d akine_local" \
  node docs/asistente/evaluacion/chequear-siembra.mjs [--estado .estado/agente-siembra.json]
```

Para cada pregunta de los dos sets corre la consulta SQL de su grupo (o de su id, cuando las preguntas
de un mismo grupo esperan cosas distintas) y busca cada `debeContener` en el resultado, con la misma
normalización que `evaluar-agente.mjs`. Los `noDebeContener` que son datos (montos y nombres) no tienen
que estar en lo que mira la pregunta. Cuando lo esperado es una palabra ("faltó", "tope", "permiso"),
la consulta traduce el hecho de la base a esa palabra con un `CASE`: lo que se comprueba es el hecho
(turno `AUSENTE`, sesiones cubiertas ≥ tope, rol sin `hc:read`). Al final comprueba los hechos que
el set da por ciertos sin pedirlos: que Valentina Ruiz faltó en Norte, que Rehabilitación vestibular
cuesta $20.000, que Ramiro Ajeno existe en otra organización, el profesional de cada turno y que TENS
y magnetoterapia son técnicas sin arancel. Sale con 1 si algo falta.

Límite: la consulta es la del **grupo**, no la del texto. Una pregunta nueva con otro sentido en un grupo
existente necesita su propia consulta en `POR_ID`. Por eso el set anterior a #282 también "pasa": AG091
y AG093 estaban en el grupo de Fisioterapia, y AG100–AG102 no tenían `debeContener`.

### Resultado (08/12/2026, `main` en `3b566139`)

API de `main` (64 migraciones, hasta V87) sobre una base vacía propia, en un compose aparte (proyecto
`akine-eval282`). La siembra terminó sin avisos y las deudas leídas de vuelta coinciden con las del set.
`chequear-siembra.mjs`: **206 preguntas con dato chequeadas (165 del set y 41 de control), 0 fallas**;
17 sin dato que chequear (`debeContener` vacío: adversarias y frases que no son acción), y los 5 hechos
bien. Una copia del set con tres esperados cambiados a propósito da 3 fallas: el chequeo detecta lo que
falta y lo que sobra.
