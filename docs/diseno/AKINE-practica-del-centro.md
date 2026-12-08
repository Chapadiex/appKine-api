# AKINE — La práctica es del centro (V86, contrato 0.225.0)

Fecha: 08/12/2026. Rama `akine-practica-del-centro`. Sigue a `AKINE-turno-por-practica.md` (V83).

## Qué cambia

Decisión del usuario: la oferta **INDIVIDUAL** (práctica) es de la **organización**. Se habilita
una vez para todo el centro, tiene una sola duración, se reserva en todas las sedes y la atiende
cualquier profesional de la sede del turno. La oferta **GRUPAL** (clase) sigue siendo de su sede.
El patrón es el de V43 para el convenio del plan: `consultorio_id` NULL = toda la organización.

## Decisiones

1. **Columna nullable, no tabla nueva.** `oferta_servicio_consultorio.consultorio_id` admite NULL.
   El CHECK `ck_oferta_practica_o_servicio` exige INDIVIDUAL ⇒ sin sede y GRUPAL ⇒ con sede.
2. **Uniques parciales.** En PostgreSQL varios NULL no chocan, así que el unique de V83 y el de
   nombre de V4 dejan de proteger las prácticas. Se reemplazan por `uk_oferta_practica_centro
   (organization_id, practica_id, deleted_key)` y `uk_oferta_centro_nombre_vigente
   (organization_id, nombre_comercial, deleted_key)`, los dos `WHERE consultorio_id IS NULL`. El 409
   conserva el tipo `practica-ya-habilitada-en-sede` para no romper el cliente.
3. **"De la sede" incluye las del centro.** Los finders del repositorio que reciben sede
   (`findByIdAndOrganizationIdAndConsultorioId`, listados, el lock de configuración) pasan a
   `@Query` con `(consultorio_id = :sede OR consultorio_id IS NULL)`. Así turnos, sesiones,
   cobros, coberturas y el directorio `spi` resuelven la práctica desde cualquier sede sin cambiar
   a cada consumidor.
4. **La sede del turno sale del pedido.** `OfertaSnapshot.consultorioId` es nullable, con
   `delCentro()` y `sedeVistaDesde(sede)`. La agenda y el plan de tratamiento usan la sede del
   contexto, no la de la oferta.
5. **Autorización.** Crear, editar y dar de baja una práctica exige `consultorio:manage` **a nivel
   organización** (`PermissionQuery` con `consultorioId = null`), además del chequeo de la sede
   desde la que se opera. Lo tiene un `ORG_ADMIN` de toda la organización (el fundador lo es); un
   `ORG_ADMIN` invitado a una sola sede, o cualquier rol con el permiso sólo
   en una sede recibe 403. Motivo: una práctica del centro cambia la oferta de todas las sedes, y
   quien administra una sola no debe poder hacerlo. Las clases no cambian.
6. **Portal.** `ofertas` lista la práctica una vez por sede activa (`ConsultorioDirectory.activas`).
   Disponibilidad y reserva reciben `consultorioId` opcional: obligatorio para una práctica del
   centro si hay más de una sede activa (400 si falta); con una sola sede se usa esa. La
   configuración del portal muestra "Todas las sedes".
7. **Asistente SQL.** La vista `asistente_sql.servicios` incluye las prácticas del centro en la
   sede del contexto.

## Datos existentes (V86)

- Prácticas vigentes repetidas en varias sedes (misma org y práctica): queda la de menor id; las
  otras se dan de baja lógica con motivo "Unificada en la práctica del centro (V86)", con el
  instante corrido 1 µs por fila para no chocar en `deleted_key`.
- Prácticas distintas con el mismo nombre en sedes distintas: la que choca pasa a
  `nombre (id)` para que el centro la renombre.
- Todas las prácticas, también las bajas, quedan sin sede: los turnos y deudas viejos siguen
  resolviendo su oferta.

## Riesgos y pendientes

- **Duplicados unificados:** sus habilitaciones, precios particulares y turnos futuros siguen
  apuntando a la oferta dada de baja. No se reapuntan. Si el centro tenía distinta duración o
  precio por sede, queda la de la oferta más vieja. Revisar en una base real antes del deploy.
- **Habilitaciones:** son por membership y lista vacía significa todos. Una práctica unificada que
  tenía habilitados en la sede A y no en la B queda restringida a los de A también en B.
- **ITs que cargan la misma práctica o el mismo nombre en dos sedes** de una organización chocan
  ahora con los uniques parciales. Se adaptaron los conocidos; el resto lo mostrará el CI.
- La web necesita el cliente 0.225.0: `OfertaResponse.consultorioId` puede venir vacío y el portal
  debe mandar `consultorioId`.
