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
-- No migra datos: las bases se recrean desde V1 (decision del usuario). Sobre una base con
-- ofertas individuales cargadas el CHECK de la oferta no se cumpliria.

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

COMMENT ON COLUMN obligacion.practica_id IS 'Practica facturada: la del turno (V83). NULL en lo que no es una practica (clases, packs)';

-- ---------------------------------------------------------------------------------------------
-- 4. Plan de tratamiento, aranceles y reglas
-- ---------------------------------------------------------------------------------------------

ALTER TABLE plan_item ALTER COLUMN servicio_id DROP NOT NULL;
COMMENT ON COLUMN plan_item.servicio_id IS 'Servicio de la actividad. NULL cuando el item es una practica de la sede (V83)';

ALTER TABLE practica_arancel DROP COLUMN servicio_id;
ALTER TABLE regla_cobertura DROP COLUMN servicio_id;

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
