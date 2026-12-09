-- El turno es de una practica (07/12/2026, pedido del usuario).
-- Diseno: docs/diseno/AKINE-turno-por-practica.md.
--
--   * practica.tipo separa lo que se reserva y se cobra (PRACTICA) de lo que se aplica dentro de
--     una atencion (TECNICA). El catalogo global queda con 20 practicas generales y las tecnicas.
--   * La oferta INDIVIDUAL es la "practica de la sede": apunta a una practica y no a un servicio.
--     La GRUPAL (actividad, clase) sigue con su servicio y nunca se cobra a una obra social.
--   * turno, turno_serie y lista_espera_turno guardan la practica que se cobra.
--   * El arancel es de la practica: arancel y reglas pierden el servicio.
--   * oferta_practica y oferta_duracion_profesional dejan de existir: una practica y una
--     duracion por oferta.
--
-- Datos existentes (#282, 08/12/2026). La primera version no migraba datos y sobre una base con
-- ofertas individuales el CHECK de la oferta no se cumplia, asi que ninguna migracion posterior
-- llegaba a correr. Ahora la V83 hace el backfill adentro, sin borrar ofertas, turnos ni precios:
--
--   * Cada oferta INDIVIDUAL pasa a apuntar a una practica (tabla temporal v83_oferta_mapeo):
--       1. la practica general de la V83 cuyo nombre (o un alias fijo, abajo) coincide con el
--          nombre comercial de la oferta o, si no, con el nombre de su servicio;
--       2. si no hay coincidencia, o si otra oferta de la misma sede ya ocupa esa practica
--          (uk_oferta_practica_sede), una practica PROPIA de la organizacion con el nombre de la
--          oferta: la existente con ese nombre o una nueva (codigo V83_OFERTA_<id>).
--     No se decide nada clinico: lo que no coincide por nombre queda como practica del centro.
--   * turno, turno_serie y lista_espera_turno copian la practica de su oferta.
--   * El arancel de cada practica nueva sale de lo que la oferta cobraba: su precio vigente o,
--     si no tenia, el arancel de su practica principal vieja. Uno existente no se pisa.
--   * Las reglas de cobertura de un servicio que valian para "todas sus practicas" se reescriben
--     sobre las practicas a las que fueron sus ofertas; sin servicio valdrian para todo.
--   * Las grupales con obra social pasan a admite_obra_social = false (decision del 07/12).
--   * Si algo no se puede mapear, RAISE EXCEPTION con la oferta y la organizacion.
--
-- CHECKSUM: este cambio altera el checksum de la V83. Donde la version anterior ya se aplico con
-- exito (bases recreadas desde V1, sin ofertas individuales viejas) hay que correr
-- `flyway repair` antes de migrar. No tiene efecto sobre el esquema: el backfill no hace nada en
-- una base que ya paso la V83.

-- ---------------------------------------------------------------------------------------------
-- 1. Practicas y tecnicas
-- ---------------------------------------------------------------------------------------------

ALTER TABLE practica ADD COLUMN tipo varchar(16) COLLATE akine_ci DEFAULT 'PRACTICA' NOT NULL;
ALTER TABLE practica ADD CONSTRAINT ck_practica_tipo CHECK (tipo in ('PRACTICA','TECNICA'));
COMMENT ON COLUMN practica.tipo IS 'PRACTICA: se reserva en un turno y se cobra. TECNICA: se registra como tratamiento realizado dentro de una atencion y no se cobra (V83)';

-- Todo lo global vuelve a estar vigente (V77 habia dado de baja casi todo) y pasa a TECNICA;
-- las practicas generales se corrigen abajo.
UPDATE practica
SET active = true,
    deleted_at = NULL,
    deactivation_reason = NULL,
    tipo = 'TECNICA',
    version = version + 1,
    updated_at = CURRENT_TIMESTAMP
WHERE organization_id IS NULL;

CREATE TEMPORARY TABLE semilla_practica_general
(
    codigo varchar(48) NOT NULL,
    especialidad_id bigint NOT NULL,
    nombre varchar(160) NOT NULL,
    descripcion varchar(280) NOT NULL
);

INSERT INTO semilla_practica_general (codigo, especialidad_id, nombre, descripcion) VALUES
    ('KIN_EVAL', 1, 'Evaluación kinésica', 'Primera consulta y evaluación kinésica.'),
    ('KIN_SESION', 1, 'Sesión de kinesiología', 'Fisiokinesioterapia ambulatoria: traumatológica, deportiva y postural.'),
    ('KIN_RESPIRAT', 1, 'Kinesiología respiratoria', 'Sesión de kinesiología respiratoria y cardiorrespiratoria.'),
    ('KIN_NEURO', 1, 'Rehabilitación neurológica', 'Sesión de rehabilitación neurológica.'),
    ('KIN_PEDIATRICA', 1, 'Kinesiología pediátrica', 'Kinesiología pediátrica y estimulación temprana.'),
    ('KIN_LINFATICO', 1, 'Drenaje linfático', 'Drenaje linfático y kinesiología dermatofuncional.'),
    ('KIN_SUELO_PELVICO', 1, 'Rehabilitación de suelo pélvico', 'Rehabilitación de suelo pélvico y uroginecológica.'),
    ('KIN_VESTIBULAR', 1, 'Rehabilitación vestibular', 'Rehabilitación vestibular y del equilibrio.'),
    ('KIN_CARDIO', 1, 'Rehabilitación cardiovascular', 'Rehabilitación cardiovascular.'),
    ('KIN_DOMICILIO', 1, 'Kinesiología a domicilio', 'Sesión de kinesiología en el domicilio del paciente.'),
    ('KIN_HIDRO', 1, 'Hidrokinesioterapia', 'Rehabilitación en pileta.'),
    ('KIN_INTERNACION', 1, 'Kinesiología en internación', 'Kinesiología en clínica o sanatorio.'),
    ('TO_EVAL', 3, 'Evaluación de terapia ocupacional', 'Primera consulta de terapia ocupacional.'),
    ('TO_SESION', 3, 'Sesión de terapia ocupacional', 'Sesión de terapia ocupacional.'),
    ('FON_EVAL', 4, 'Evaluación fonoaudiológica', 'Primera consulta de fonoaudiología.'),
    ('FON_SESION', 4, 'Sesión de fonoaudiología', 'Sesión de fonoaudiología.'),
    ('NUT_PRIMERA', 5, 'Consulta nutricional inicial', 'Primera consulta de nutrición.'),
    ('NUT_CONTROL', 5, 'Control nutricional', 'Control de nutrición.'),
    ('PSI_PRIMERA', 6, 'Primera entrevista psicológica', 'Primera entrevista de psicología.'),
    ('PSI_SESION', 6, 'Sesión de psicoterapia', 'Sesión de psicoterapia.');

UPDATE practica p
SET tipo = 'PRACTICA',
    name = s.nombre,
    descripcion = s.descripcion,
    especialidad_id = s.especialidad_id,
    version = p.version + 1,
    updated_at = CURRENT_TIMESTAMP
FROM semilla_practica_general s
WHERE p.organization_id IS NULL AND p.codigo = s.codigo;

INSERT INTO practica (organization_id, especialidad_id, codigo, name, descripcion, valid_from, active,
                      tipo, version, created_at, updated_at)
SELECT NULL, s.especialidad_id, s.codigo, s.nombre, s.descripcion, CURRENT_TIMESTAMP, true,
       'PRACTICA', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM semilla_practica_general s
WHERE NOT EXISTS (SELECT 1 FROM practica p WHERE p.organization_id IS NULL AND p.codigo = s.codigo);

DROP TABLE semilla_practica_general;

-- Los servicios globales individuales eran la version "servicio" de una practica: su lugar lo
-- ocupan ahora las practicas. Quedan los grupales, que son las actividades.
UPDATE servicio
SET active = false,
    deleted_at = CURRENT_TIMESTAMP,
    deactivation_reason = 'V83: lo individual se reserva por practica; los servicios quedan para actividades',
    version = version + 1,
    updated_at = CURRENT_TIMESTAMP
WHERE organization_id IS NULL
  AND active = true
  AND modalidad_default = 'INDIVIDUAL';

-- ---------------------------------------------------------------------------------------------
-- 2. La oferta individual es la practica de la sede
-- ---------------------------------------------------------------------------------------------

ALTER TABLE oferta_servicio_consultorio ADD COLUMN practica_id bigint;
ALTER TABLE oferta_servicio_consultorio ALTER COLUMN servicio_id DROP NOT NULL;
ALTER TABLE oferta_servicio_consultorio
    ADD CONSTRAINT fk_oferta_practica FOREIGN KEY (practica_id) REFERENCES practica (id);

-- 2.1 Backfill de las ofertas existentes (#282). En una base vacia no hace nada.

-- Clave de comparacion de nombres: sin mayusculas, tildes ni espacios repetidos.
CREATE FUNCTION pg_temp.v83_clave(nombre text) RETURNS text
    LANGUAGE sql IMMUTABLE AS
$$ SELECT lower(btrim(regexp_replace(translate(nombre COLLATE "C", 'ÁÉÍÓÚÜÑáéíóúüñ', 'AEIOUUNaeiouun'),
                                     '\s+', ' ', 'g'))) $$;

-- Nombres que se reconocen como una practica general: el de cada una y unos alias fijos.
CREATE TEMPORARY TABLE v83_alias_practica
(
    clave text PRIMARY KEY,
    codigo varchar(48) NOT NULL
);

INSERT INTO v83_alias_practica (clave, codigo)
SELECT DISTINCT ON (pg_temp.v83_clave(p.name)) pg_temp.v83_clave(p.name), p.codigo
FROM practica p
WHERE p.organization_id IS NULL AND p.tipo = 'PRACTICA' AND p.active
ORDER BY pg_temp.v83_clave(p.name), p.id;

INSERT INTO v83_alias_practica (clave, codigo) VALUES
    ('kinesiologia general', 'KIN_SESION'),
    ('kinesiologia', 'KIN_SESION'),
    ('fisiokinesioterapia', 'KIN_SESION'),
    ('evaluacion kinesiologica', 'KIN_EVAL'),
    ('rehabilitacion respiratoria', 'KIN_RESPIRAT'),
    ('estimulacion temprana', 'KIN_PEDIATRICA'),
    ('drenaje linfatico manual', 'KIN_LINFATICO'),
    ('kinesiologia dermatofuncional', 'KIN_LINFATICO'),
    ('kinesiologia domiciliaria', 'KIN_DOMICILIO'),
    ('hidroterapia', 'KIN_HIDRO')
ON CONFLICT (clave) DO NOTHING;

CREATE TEMPORARY TABLE v83_oferta_mapeo
(
    oferta_id bigint PRIMARY KEY,
    organization_id bigint NOT NULL,
    consultorio_id bigint NOT NULL,
    deleted_key timestamptz NOT NULL,
    servicio_id bigint NOT NULL,
    nombre varchar(160) NOT NULL,
    practica_vieja_id bigint,
    especialidad_id bigint NOT NULL,
    practica_id bigint,
    prioridad integer
);

-- La practica principal vieja solo aporta la especialidad de una practica propia y, mas abajo, el
-- arancel que se cobraba: no decide el mapeo.
INSERT INTO v83_oferta_mapeo (oferta_id, organization_id, consultorio_id, deleted_key, servicio_id, nombre,
                              practica_vieja_id, especialidad_id)
SELECT o.id, o.organization_id, o.consultorio_id, o.deleted_key, o.servicio_id, o.nombre_comercial,
       pv.id, coalesce(pv.especialidad_id, 1)
FROM oferta_servicio_consultorio o
LEFT JOIN LATERAL (
    SELECT pr.id, pr.especialidad_id
    FROM oferta_practica op
    JOIN practica pr ON pr.id = op.practica_id
    WHERE op.organization_id = o.organization_id AND op.oferta_id = o.id AND op.principal
    ORDER BY op.active DESC, op.id
    LIMIT 1
) pv ON true
WHERE o.modalidad = 'INDIVIDUAL';

-- Paso 1: practica general por nombre de la oferta (prioridad 1) o de su servicio (prioridad 2).
UPDATE v83_oferta_mapeo m
SET practica_id = c.practica_id,
    prioridad = c.prioridad
FROM (
    SELECT DISTINCT ON (m2.oferta_id) m2.oferta_id, p.id AS practica_id, x.prioridad
    FROM v83_oferta_mapeo m2
    JOIN servicio s ON s.id = m2.servicio_id
    CROSS JOIN LATERAL (VALUES (1, pg_temp.v83_clave(m2.nombre)), (2, pg_temp.v83_clave(s.nombre))) x(prioridad, clave)
    JOIN v83_alias_practica a ON a.clave = x.clave
    JOIN practica p ON p.organization_id IS NULL AND p.codigo = a.codigo AND p.tipo = 'PRACTICA' AND p.active
    ORDER BY m2.oferta_id, x.prioridad
) c
WHERE m.oferta_id = c.oferta_id;

-- Dos ofertas de la misma sede no pueden ir a la misma practica (uk_oferta_practica_sede): se la
-- queda la de mejor coincidencia y, a igualdad, la mas vieja. Las otras siguen al paso 2.
UPDATE v83_oferta_mapeo m
SET practica_id = NULL,
    prioridad = NULL
FROM (
    SELECT oferta_id,
           row_number() OVER (PARTITION BY organization_id, consultorio_id, deleted_key, practica_id
                              ORDER BY prioridad, oferta_id) AS orden
    FROM v83_oferta_mapeo
    WHERE practica_id IS NOT NULL
) r
WHERE m.oferta_id = r.oferta_id
  AND r.orden > 1;

-- Paso 2: practica propia de la organizacion con el nombre de la oferta. Si ya hay una vigente con
-- ese nombre se usa; si no, se crea una por nombre (las sedes que tengan una oferta con el mismo
-- nombre comparten la practica, como la comparte el centro desde V86).
UPDATE v83_oferta_mapeo m
SET practica_id = c.practica_id,
    prioridad = 3
FROM (
    SELECT DISTINCT ON (m2.oferta_id) m2.oferta_id, p.id AS practica_id
    FROM v83_oferta_mapeo m2
    JOIN practica p ON p.organization_id = m2.organization_id AND p.active AND p.tipo = 'PRACTICA'
                   AND pg_temp.v83_clave(p.name) = pg_temp.v83_clave(m2.nombre)
    WHERE m2.practica_id IS NULL
    ORDER BY m2.oferta_id, p.id
) c
WHERE m.oferta_id = c.oferta_id;

INSERT INTO practica (organization_id, especialidad_id, codigo, name, descripcion, valid_from, active,
                      tipo, version, created_at, updated_at)
SELECT DISTINCT ON (m.organization_id, pg_temp.v83_clave(m.nombre))
       m.organization_id, m.especialidad_id, 'V83_OFERTA_' || m.oferta_id, m.nombre,
       left('Práctica del centro creada al migrar la oferta «' || m.nombre || '» (V83)', 280),
       o.created_at, true, 'PRACTICA', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM v83_oferta_mapeo m
JOIN oferta_servicio_consultorio o ON o.id = m.oferta_id
WHERE m.practica_id IS NULL
ORDER BY m.organization_id, pg_temp.v83_clave(m.nombre), m.oferta_id;

UPDATE v83_oferta_mapeo m
SET practica_id = p.id,
    prioridad = 4
FROM practica p
WHERE m.practica_id IS NULL
  AND p.organization_id = m.organization_id
  AND p.codigo COLLATE "C" LIKE 'V83\_OFERTA\_%'
  AND p.deleted_at IS NULL
  AND pg_temp.v83_clave(p.name) = pg_temp.v83_clave(m.nombre);

DO $$
DECLARE
    fila record;
BEGIN
    SELECT m.oferta_id, m.nombre, m.organization_id INTO fila
    FROM v83_oferta_mapeo m WHERE m.practica_id IS NULL ORDER BY m.oferta_id LIMIT 1;
    IF FOUND THEN
        RAISE EXCEPTION 'V83: la oferta % (%) de la organizacion % no se pudo llevar a una practica',
            fila.oferta_id, fila.nombre, fila.organization_id;
    END IF;
    SELECT m.oferta_id, m.nombre, m.organization_id, m.consultorio_id INTO fila
    FROM v83_oferta_mapeo m
    WHERE EXISTS (SELECT 1 FROM v83_oferta_mapeo otra
                  WHERE otra.oferta_id <> m.oferta_id AND otra.organization_id = m.organization_id
                    AND otra.consultorio_id = m.consultorio_id AND otra.deleted_key = m.deleted_key
                    AND otra.practica_id = m.practica_id)
    ORDER BY m.oferta_id LIMIT 1;
    IF FOUND THEN
        RAISE EXCEPTION 'V83: la oferta % (%) de la organizacion % comparte practica con otra oferta de la sede %',
            fila.oferta_id, fila.nombre, fila.organization_id, fila.consultorio_id;
    END IF;
END
$$;

-- La oferta individual queda como practica de la sede: sin servicio y sin box, como la crea la
-- aplicacion. Precio base, precios particulares y prepago historico no se tocan.
UPDATE oferta_servicio_consultorio o
SET practica_id = m.practica_id,
    servicio_id = NULL,
    requiere_profesional = true,
    requiere_espacio = false,
    version = o.version + 1,
    updated_at = CURRENT_TIMESTAMP
FROM v83_oferta_mapeo m
WHERE o.id = m.oferta_id;

DO $$
DECLARE
    cantidad integer;
BEGIN
    UPDATE oferta_servicio_consultorio
    SET admite_obra_social = false,
        version = version + 1,
        updated_at = CURRENT_TIMESTAMP
    WHERE modalidad = 'GRUPAL' AND admite_obra_social = true;
    GET DIAGNOSTICS cantidad = ROW_COUNT;
    IF cantidad > 0 THEN
        RAISE NOTICE 'V83: % ofertas grupales dejan de admitir obra social', cantidad;
    END IF;
END
$$;

ALTER TABLE oferta_servicio_consultorio
    ADD CONSTRAINT ck_oferta_practica_o_servicio CHECK (
        ((modalidad = 'INDIVIDUAL') and (practica_id is not null) and (servicio_id is null))
        or ((modalidad = 'GRUPAL') and (practica_id is null) and (servicio_id is not null)));
ALTER TABLE oferta_servicio_consultorio
    ADD CONSTRAINT ck_oferta_grupal_sin_obra_social CHECK ((modalidad <> 'GRUPAL') or (admite_obra_social = false));
ALTER TABLE oferta_servicio_consultorio
    ADD CONSTRAINT uk_oferta_practica_sede UNIQUE (organization_id, consultorio_id, practica_id, deleted_key);
CREATE INDEX ix_oferta_practica ON oferta_servicio_consultorio (practica_id);

COMMENT ON COLUMN oferta_servicio_consultorio.practica_id IS 'Practica de la sede (V83): la que se reserva y se cobra. Solo en ofertas INDIVIDUAL; una por sede';
COMMENT ON COLUMN oferta_servicio_consultorio.servicio_id IS 'Servicio de la actividad. Solo en ofertas GRUPAL desde V83';

DROP TABLE oferta_practica;
DROP TABLE oferta_duracion_profesional;

-- ---------------------------------------------------------------------------------------------
-- 3. Turno, serie y lista de espera con la practica que se cobra
-- ---------------------------------------------------------------------------------------------

ALTER TABLE turno ADD COLUMN practica_id bigint;
ALTER TABLE turno ADD CONSTRAINT fk_turno_practica FOREIGN KEY (practica_id) REFERENCES practica (id);
CREATE INDEX ix_turno_practica ON turno (organization_id, practica_id, inicio);
COMMENT ON COLUMN turno.practica_id IS 'Practica que se cobra (V83). Copiada de la oferta al reservar; recepcion la cambia antes del cierre junto con oferta_id';

ALTER TABLE turno_serie ADD COLUMN practica_id bigint;
ALTER TABLE turno_serie ADD CONSTRAINT fk_turno_serie_practica FOREIGN KEY (practica_id) REFERENCES practica (id);
CREATE INDEX ix_turno_serie_practica ON turno_serie (practica_id);

ALTER TABLE lista_espera_turno ADD COLUMN practica_id bigint;
ALTER TABLE lista_espera_turno ADD CONSTRAINT fk_lista_espera_practica FOREIGN KEY (practica_id) REFERENCES practica (id);
CREATE INDEX ix_lista_espera_practica ON lista_espera_turno (practica_id);

-- Backfill (#282): cada turno, serie y espera de una oferta individual toma la practica de su
-- oferta. Los de clases quedan en NULL.
UPDATE turno t
SET practica_id = o.practica_id
FROM oferta_servicio_consultorio o
WHERE o.id = t.oferta_id AND o.practica_id IS NOT NULL;

UPDATE turno_serie t
SET practica_id = o.practica_id
FROM oferta_servicio_consultorio o
WHERE o.id = t.oferta_id AND o.practica_id IS NOT NULL;

UPDATE lista_espera_turno t
SET practica_id = o.practica_id
FROM oferta_servicio_consultorio o
WHERE o.id = t.oferta_id AND o.practica_id IS NOT NULL;

COMMENT ON COLUMN obligacion.practica_id IS 'Practica facturada: la del turno (V83). NULL en lo que no es una practica (clases, packs)';

-- ---------------------------------------------------------------------------------------------
-- 4. Plan de tratamiento, aranceles y reglas
-- ---------------------------------------------------------------------------------------------

ALTER TABLE plan_item ALTER COLUMN servicio_id DROP NOT NULL;
COMMENT ON COLUMN plan_item.servicio_id IS 'Servicio de la actividad. NULL cuando el item es una practica de la sede (V83)';

-- Backfill (#282). Sin servicio, una regla "todas las practicas del servicio S" pasaria a valer para
-- todas las practicas de la organizacion. Se reescribe sobre las practicas a las que fueron las
-- ofertas individuales de S: la fila original toma la primera y se copia para las demas. Si S no
-- tenia ofertas individuales, la regla solo alcanzaba a clases, que desde aca no se cobran a una
-- obra social: se borra y se avisa. Las reglas con practica, o sin servicio, no cambian.
CREATE TEMPORARY TABLE v83_regla_destino AS
SELECT r.id AS regla_id,
       d.practica_id,
       row_number() OVER (PARTITION BY r.id ORDER BY d.practica_id) AS orden
FROM regla_cobertura r
JOIN (SELECT DISTINCT organization_id, servicio_id, practica_id FROM v83_oferta_mapeo) d
  ON d.organization_id = r.organization_id AND d.servicio_id = r.servicio_id
WHERE r.servicio_id IS NOT NULL AND r.practica_id IS NULL;

INSERT INTO regla_cobertura (organization_id, financiador_id, plan_id, servicio_id, practica_id, consultorio_id,
                             tipo, valor, vigencia_desde, vigencia_hasta, version, created_at, updated_at)
SELECT r.organization_id, r.financiador_id, r.plan_id, r.servicio_id, d.practica_id, r.consultorio_id,
       r.tipo, r.valor, r.vigencia_desde, r.vigencia_hasta, 0, r.created_at, CURRENT_TIMESTAMP
FROM v83_regla_destino d
JOIN regla_cobertura r ON r.id = d.regla_id
WHERE d.orden > 1;

UPDATE regla_cobertura r
SET practica_id = d.practica_id,
    version = r.version + 1,
    updated_at = CURRENT_TIMESTAMP
FROM v83_regla_destino d
WHERE r.id = d.regla_id AND d.orden = 1;

DO $$
DECLARE
    fila record;
BEGIN
    FOR fila IN
        DELETE FROM regla_cobertura r
        WHERE r.servicio_id IS NOT NULL AND r.practica_id IS NULL
        RETURNING r.id, r.organization_id, r.servicio_id, r.financiador_id
    LOOP
        RAISE NOTICE 'V83: se borra la regla de cobertura % (organizacion %, financiador %): su servicio % no tiene practicas individuales',
            fila.id, fila.organization_id, fila.financiador_id, fila.servicio_id;
    END LOOP;
END
$$;

DROP TABLE v83_regla_destino;

ALTER TABLE practica_arancel DROP COLUMN servicio_id;
ALTER TABLE regla_cobertura DROP COLUMN servicio_id;

-- Backfill (#282): cada practica que quedo en una oferta individual y no tiene arancel en la
-- organizacion toma lo que la oferta cobraba: su precio particular vigente hoy o su precio base y,
-- si no tenia precio, el arancel de su practica principal vieja (V66). Si varias ofertas van a la
-- misma practica decide la vigente mas vieja, la que conserva V86. Un arancel existente no se pisa.
INSERT INTO practica_arancel (organization_id, practica_id, importe, moneda, version, created_at, updated_at)
SELECT DISTINCT ON (m.organization_id, m.practica_id)
       m.organization_id, m.practica_id,
       coalesce(pp.importe, o.precio_base, pv.importe),
       CASE WHEN pp.importe IS NOT NULL THEN pp.moneda
            WHEN o.precio_base IS NOT NULL THEN o.moneda
            ELSE pv.moneda END,
       0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM v83_oferta_mapeo m
JOIN oferta_servicio_consultorio o ON o.id = m.oferta_id
LEFT JOIN LATERAL (
    SELECT p.importe, p.moneda
    FROM oferta_precio_particular p
    WHERE p.organization_id = o.organization_id AND p.oferta_id = o.id AND p.active
      AND p.vigencia_desde <= CURRENT_DATE
      AND (p.vigencia_hasta IS NULL OR p.vigencia_hasta >= CURRENT_DATE)
    ORDER BY p.vigencia_desde DESC, p.id DESC
    LIMIT 1
) pp ON true
LEFT JOIN practica_arancel pv ON pv.organization_id = m.organization_id AND pv.practica_id = m.practica_vieja_id
WHERE coalesce(pp.importe, o.precio_base, pv.importe) IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM practica_arancel a
                  WHERE a.organization_id = m.organization_id AND a.practica_id = m.practica_id)
ORDER BY m.organization_id, m.practica_id, o.active DESC, o.id;

DROP TABLE v83_oferta_mapeo;
DROP TABLE v83_alias_practica;
DROP FUNCTION pg_temp.v83_clave(text);

-- ---------------------------------------------------------------------------------------------
-- 5. Vista del asistente: la oferta individual toma nombre y precio de su practica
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
JOIN consultorio c ON c.id=o.consultorio_id AND c.organization_id=o.organization_id
LEFT JOIN LATERAL (
  SELECT pp.importe,pp.moneda FROM oferta_precio_particular pp
  WHERE pp.organization_id=o.organization_id AND pp.oferta_id=o.id AND pp.active
    AND pp.vigencia_desde <= (now() AT TIME ZONE c.timezone)::date
    AND (pp.vigencia_hasta IS NULL OR pp.vigencia_hasta >= (now() AT TIME ZONE c.timezone)::date)
  ORDER BY pp.vigencia_desde DESC,pp.id DESC LIMIT 1
) p ON true
WHERE o.organization_id=asistente_sql.org() AND o.consultorio_id=asistente_sql.sede()
  AND o.deleted_at IS NULL;
