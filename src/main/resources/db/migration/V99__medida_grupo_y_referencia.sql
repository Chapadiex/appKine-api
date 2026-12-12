-- =====================================================================================
-- AKINE — Grupo y referencia de cambio de las medidas (D3 y D5 del plan de evolucion)
--
-- grupo: como se agrupan las medidas en la pestana Evolucion (FUNCION, MOVILIDAD, FUERZA,
-- EDEMA, EQUILIBRIO, OTRO). NOT NULL con OTRO por defecto: las definiciones propias de los
-- centros entran en OTRO hasta que alguien las clasifique.
-- cambio_importante: cuanto tiene que moverse el valor para que el cambio se lea como
-- importante (la «diferencia minima clinicamente importante» cuando se conoce). NULL = sin
-- referencia: la evolucion dice solo «Mejora» o «Empeora». Solo en los tipos numericos.
--
-- Se clasifican las 27 globales de V64 y se suma la medida global LEFS (Lower Extremity
-- Functional Scale): puntaje total de 0 a 80, sube cuando mejora, referencia 9 puntos.
-- =====================================================================================

ALTER TABLE medicion_definicion ADD COLUMN grupo varchar(16) COLLATE akine_ci NOT NULL DEFAULT 'OTRO';
ALTER TABLE medicion_definicion ADD COLUMN cambio_importante numeric(10,3);

ALTER TABLE medicion_definicion ADD CONSTRAINT ck_medicion_definicion_grupo CHECK (grupo IN (
    'FUNCION','MOVILIDAD','FUERZA','EDEMA','EQUILIBRIO','OTRO'));
ALTER TABLE medicion_definicion ADD CONSTRAINT ck_medicion_definicion_cambio_importante CHECK (
    cambio_importante IS NULL OR (cambio_importante > 0 AND tipo IN ('NUMERICO','ESCALA')));

COMMENT ON COLUMN medicion_definicion.grupo IS 'Grupo de la medida en la evolucion del paciente: FUNCION, MOVILIDAD, FUERZA, EDEMA, EQUILIBRIO u OTRO (V99)';
COMMENT ON COLUMN medicion_definicion.cambio_importante IS 'Diferencia a partir de la cual un cambio se lee como importante, en la unidad de la medida. NULL = sin referencia. Solo tipos numericos (V99)';

UPDATE medicion_definicion SET grupo = 'MOVILIDAD'
 WHERE organization_id IS NULL
   AND codigo IN ('GONIO_RODILLA_FLEX','GONIO_RODILLA_EXT','GONIO_HOMBRO_FLEX','GONIO_HOMBRO_ABD',
                  'GONIO_HOMBRO_RE','GONIO_HOMBRO_RI','GONIO_CODO_FLEX','GONIO_MUNECA_FLEX',
                  'GONIO_MUNECA_EXT','GONIO_CADERA_FLEX','GONIO_CADERA_ABD','GONIO_TOBILLO_DORSI',
                  'GONIO_TOBILLO_PLANTAR','GONIO_CERVICAL_ROT','DISTANCIA_DEDOS_SUELO','SCHOBER');

-- El perimetro de muslo mide trofismo muscular, no edema: va con la fuerza.
UPDATE medicion_definicion SET grupo = 'FUERZA'
 WHERE organization_id IS NULL
   AND codigo IN ('FUERZA_DANIELS','DINAMOMETRIA_MANO','PERIMETRO_MUSLO');

UPDATE medicion_definicion SET grupo = 'EDEMA'
 WHERE organization_id IS NULL
   AND codigo IN ('PERIMETRO_RODILLA','PERIMETRO_TOBILLO');

-- Timed Up and Go mide movilidad funcional (levantarse, caminar, girar): va con la funcion.
UPDATE medicion_definicion SET grupo = 'FUNCION'
 WHERE organization_id IS NULL
   AND codigo IN ('TIMED_UP_AND_GO');

UPDATE medicion_definicion SET grupo = 'EQUILIBRIO'
 WHERE organization_id IS NULL
   AND codigo IN ('APOYO_MONOPODAL');

-- Las pruebas clinicas (Lasegue, Neer, Phalen, cajon anterior) quedan en OTRO por defecto.

INSERT INTO medicion_definicion
    (organization_id, codigo, name, descripcion, tipo, unidad, minimo, maximo, mejora_cuando,
     grupo, cambio_importante, created_at, updated_at)
SELECT NULL, 'LEFS', 'LEFS (cuestionario de miembro inferior)',
       'Lower Extremity Functional Scale: puntaje total de las 20 preguntas, de 0 a 80',
       'ESCALA', 'puntos', 0, 80, 'SUBE', 'FUNCION', 9, now(), now()
 WHERE NOT EXISTS (
       SELECT 1 FROM medicion_definicion
        WHERE owner_key = 0 AND deleted_at IS NULL
          AND (codigo = 'LEFS' OR name = 'LEFS (cuestionario de miembro inferior)'));
