-- La practica es del centro (08/12/2026, decision del usuario).
-- Diseno: docs/diseno/AKINE-practica-del-centro.md.
--
--   * La oferta INDIVIDUAL (practica, V83) deja de ser de una sede: es de la organizacion, con una
--     duracion, se reserva en todas sus sedes y la atiende cualquier profesional con horario en la
--     sede del turno. consultorio_id queda NULL. Es el mismo criterio que V43 uso para el convenio
--     del plan (consultorio_id NULL = toda la organizacion).
--   * La oferta GRUPAL (actividad, clase) sigue siendo de su sede.
--
-- V84 y V85 estan reservadas por los PR de ARCA.

-- ---------------------------------------------------------------------------------------------
-- 1. La sede de la oferta pasa a ser opcional
-- ---------------------------------------------------------------------------------------------

ALTER TABLE oferta_servicio_consultorio ALTER COLUMN consultorio_id DROP NOT NULL;

COMMENT ON COLUMN oferta_servicio_consultorio.consultorio_id IS 'Sede de la actividad GRUPAL. NULL en la practica del centro (INDIVIDUAL, V86): es de la organizacion y vale en todas sus sedes. Los turnos llevan su propia sede';

-- ---------------------------------------------------------------------------------------------
-- 2. Datos: una practica del centro por practica del catalogo
-- ---------------------------------------------------------------------------------------------

-- De las practicas vigentes repetidas en varias sedes queda la mas vieja; las otras se dan de baja
-- logica. Los turnos, sesiones y deudas viejos siguen apuntando a su oferta, que resuelve desde
-- cualquier sede porque queda sin sede. El instante de baja se corre un microsegundo por fila:
-- deleted_key forma parte del unique de abajo y dos bajas en el mismo instante chocarian.
WITH repetidas AS (
    SELECT id,
           row_number() OVER (PARTITION BY organization_id, practica_id ORDER BY id) AS orden
    FROM oferta_servicio_consultorio
    WHERE practica_id IS NOT NULL
      AND active = true
)
UPDATE oferta_servicio_consultorio o
SET active = false,
    deleted_at = CURRENT_TIMESTAMP + (r.orden * interval '1 microsecond'),
    deactivation_reason = 'Unificada en la práctica del centro (V86)',
    version = o.version + 1,
    updated_at = CURRENT_TIMESTAMP
FROM repetidas r
WHERE o.id = r.id
  AND r.orden > 1;

-- Dos practicas distintas con el mismo nombre comercial en sedes distintas chocarian en el unique
-- de nombre del centro: la segunda lleva su id en el nombre, para que el centro la renombre.
WITH mismo_nombre AS (
    SELECT id,
           row_number() OVER (PARTITION BY organization_id, nombre_comercial ORDER BY id) AS orden
    FROM oferta_servicio_consultorio
    WHERE practica_id IS NOT NULL
      AND active = true
)
UPDATE oferta_servicio_consultorio o
SET nombre_comercial = left(o.nombre_comercial, 140) || ' (' || o.id || ')',
    version = o.version + 1,
    updated_at = CURRENT_TIMESTAMP
FROM mismo_nombre m
WHERE o.id = m.id
  AND m.orden > 1;

-- Todas las practicas quedan sin sede, tambien las dadas de baja: lo exige el CHECK de abajo, y
-- una baja vieja tiene que seguir resolviendo para los turnos que la referencian. Las bajas viejas
-- de la misma practica en sedes distintas podrian compartir instante: se corren igual.
WITH bajas AS (
    SELECT id,
           row_number() OVER (PARTITION BY organization_id, practica_id, deleted_at ORDER BY id) AS orden
    FROM oferta_servicio_consultorio
    WHERE practica_id IS NOT NULL
      AND active = false
)
UPDATE oferta_servicio_consultorio o
SET deleted_at = o.deleted_at + ((b.orden - 1) * interval '1 microsecond')
FROM bajas b
WHERE o.id = b.id
  AND b.orden > 1;

UPDATE oferta_servicio_consultorio
SET consultorio_id = NULL,
    version = version + 1,
    updated_at = CURRENT_TIMESTAMP
WHERE practica_id IS NOT NULL
  AND consultorio_id IS NOT NULL;

-- ---------------------------------------------------------------------------------------------
-- 3. Reglas
-- ---------------------------------------------------------------------------------------------

ALTER TABLE oferta_servicio_consultorio DROP CONSTRAINT ck_oferta_practica_o_servicio;
ALTER TABLE oferta_servicio_consultorio
    ADD CONSTRAINT ck_oferta_practica_o_servicio CHECK (
        ((modalidad = 'INDIVIDUAL') and (practica_id is not null) and (servicio_id is null)
            and (consultorio_id is null))
        or ((modalidad = 'GRUPAL') and (practica_id is null) and (servicio_id is not null)
            and (consultorio_id is not null)));

-- En PostgreSQL varios NULL no chocan en un unique: con consultorio_id NULL, ni el unique de V83
-- ni el de nombre de V4 protegen nada. Por eso indices unicos parciales sobre las filas del centro.
ALTER TABLE oferta_servicio_consultorio DROP CONSTRAINT uk_oferta_practica_sede;
CREATE UNIQUE INDEX uk_oferta_practica_centro
    ON oferta_servicio_consultorio (organization_id, practica_id, deleted_key)
    WHERE consultorio_id IS NULL;
CREATE UNIQUE INDEX uk_oferta_centro_nombre_vigente
    ON oferta_servicio_consultorio (organization_id, nombre_comercial, deleted_key)
    WHERE consultorio_id IS NULL;

COMMENT ON COLUMN oferta_servicio_consultorio.practica_id IS 'Practica del centro (V83, V86): la que se reserva y se cobra. Solo en ofertas INDIVIDUAL, sin sede; una vigente por organizacion';

-- ---------------------------------------------------------------------------------------------
-- 4. Vista del asistente: la sede ve sus actividades y las practicas del centro
-- ---------------------------------------------------------------------------------------------

CREATE OR REPLACE VIEW asistente_sql.servicios WITH (security_barrier=true) AS
SELECT o.id AS servicio_id, coalesce(o.nombre_comercial,pr.name,s.nombre) AS nombre,
       o.modalidad,o.duracion_minutos,o.capacidad,coalesce(pa.importe,o.precio_base) AS precio_base,
       coalesce(pa.moneda,o.moneda) AS moneda,
       o.admite_obra_social,o.active AS activo,
       o.vigencia_desde,o.vigencia_hasta,
       coalesce(pa.importe,p.importe,o.precio_base) AS precio_oferta_vigente_hoy,
       coalesce(pa.moneda,p.moneda,o.moneda) AS moneda_oferta_vigente_hoy
FROM oferta_servicio_consultorio o
LEFT JOIN servicio s ON s.id=o.servicio_id
LEFT JOIN practica pr ON pr.id=o.practica_id
LEFT JOIN practica_arancel pa ON pa.organization_id=o.organization_id AND pa.practica_id=o.practica_id
JOIN consultorio c ON c.id=asistente_sql.sede() AND c.organization_id=o.organization_id
LEFT JOIN LATERAL (
  SELECT pp.importe,pp.moneda FROM oferta_precio_particular pp
  WHERE pp.organization_id=o.organization_id AND pp.oferta_id=o.id AND pp.active
    AND pp.vigencia_desde <= (now() AT TIME ZONE c.timezone)::date
    AND (pp.vigencia_hasta IS NULL OR pp.vigencia_hasta >= (now() AT TIME ZONE c.timezone)::date)
  ORDER BY pp.vigencia_desde DESC,pp.id DESC LIMIT 1
) p ON true
WHERE o.organization_id=asistente_sql.org()
  AND (o.consultorio_id IS NULL OR o.consultorio_id=asistente_sql.sede())
  AND o.deleted_at IS NULL;
