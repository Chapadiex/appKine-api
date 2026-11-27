-- Medidas del examen fisico precargadas para todos los centros (tanda del 27/11/2026).
--
-- Hasta aca el catalogo de medidas (medicion_definicion, V4) nacia vacio: un centro nuevo no podia
-- registrar ninguna medicion en la atencion hasta que quien lo administra cargara cada definicion.
-- Estas filas son GLOBALES (organization_id NULL, owner_key 0, ADR-0021): las lecturas ya filtran
-- por owner_key IN (0, org), asi que aparecen en todos los centros junto con las propias, y cada
-- centro puede sumar las suyas. El codigo no cambia nunca; el nombre se puede corregir.
-- mejora_cuando (V17) dice hacia donde se mueve el valor cuando el paciente mejora: lo usa el
-- analizador de evolucion para calificar la serie.

INSERT INTO medicion_definicion
    (organization_id, codigo, name, descripcion, tipo, unidad, minimo, maximo, mejora_cuando,
     created_at, updated_at)
VALUES
    -- Goniometria (amplitud articular), en grados: mejora cuando sube.
    (NULL, 'GONIO_RODILLA_FLEX', 'Flexión de rodilla', 'Goniometría, en grados', 'NUMERICO', '°', 0, 160, 'SUBE', now(), now()),
    (NULL, 'GONIO_RODILLA_EXT', 'Extensión de rodilla', 'Goniometría; el déficit de extensión se anota en negativo', 'NUMERICO', '°', -30, 15, 'SUBE', now(), now()),
    (NULL, 'GONIO_HOMBRO_FLEX', 'Flexión de hombro', 'Goniometría, en grados', 'NUMERICO', '°', 0, 180, 'SUBE', now(), now()),
    (NULL, 'GONIO_HOMBRO_ABD', 'Abducción de hombro', 'Goniometría, en grados', 'NUMERICO', '°', 0, 180, 'SUBE', now(), now()),
    (NULL, 'GONIO_HOMBRO_RE', 'Rotación externa de hombro', 'Goniometría, en grados', 'NUMERICO', '°', 0, 90, 'SUBE', now(), now()),
    (NULL, 'GONIO_HOMBRO_RI', 'Rotación interna de hombro', 'Goniometría, en grados', 'NUMERICO', '°', 0, 90, 'SUBE', now(), now()),
    (NULL, 'GONIO_CODO_FLEX', 'Flexión de codo', 'Goniometría, en grados', 'NUMERICO', '°', 0, 150, 'SUBE', now(), now()),
    (NULL, 'GONIO_MUNECA_FLEX', 'Flexión de muñeca', 'Goniometría, en grados', 'NUMERICO', '°', 0, 90, 'SUBE', now(), now()),
    (NULL, 'GONIO_MUNECA_EXT', 'Extensión de muñeca', 'Goniometría, en grados', 'NUMERICO', '°', 0, 80, 'SUBE', now(), now()),
    (NULL, 'GONIO_CADERA_FLEX', 'Flexión de cadera', 'Goniometría, en grados', 'NUMERICO', '°', 0, 130, 'SUBE', now(), now()),
    (NULL, 'GONIO_CADERA_ABD', 'Abducción de cadera', 'Goniometría, en grados', 'NUMERICO', '°', 0, 50, 'SUBE', now(), now()),
    (NULL, 'GONIO_TOBILLO_DORSI', 'Dorsiflexión de tobillo', 'Goniometría, en grados', 'NUMERICO', '°', 0, 30, 'SUBE', now(), now()),
    (NULL, 'GONIO_TOBILLO_PLANTAR', 'Flexión plantar de tobillo', 'Goniometría, en grados', 'NUMERICO', '°', 0, 50, 'SUBE', now(), now()),
    (NULL, 'GONIO_CERVICAL_ROT', 'Rotación cervical', 'Goniometría, en grados, hacia el lado indicado', 'NUMERICO', '°', 0, 90, 'SUBE', now(), now()),
    -- Fuerza.
    (NULL, 'FUERZA_DANIELS', 'Fuerza muscular (Daniels)', 'Escala de 0 a 5 del grupo muscular evaluado', 'ESCALA', 'grado', 0, 5, 'SUBE', now(), now()),
    (NULL, 'DINAMOMETRIA_MANO', 'Fuerza de prensión (dinamometría)', 'Dinamómetro de mano, en kilos', 'NUMERICO', 'kg', 0, 120, 'SUBE', now(), now()),
    -- Perimetros: el edema mejora cuando baja; el trofismo muscular se mide aparte.
    (NULL, 'PERIMETRO_RODILLA', 'Perímetro de rodilla (edema)', 'Centímetros, a nivel del polo superior de la rótula', 'NUMERICO', 'cm', 20, 80, 'BAJA', now(), now()),
    (NULL, 'PERIMETRO_TOBILLO', 'Perímetro de tobillo (edema)', 'Centímetros, en figura de ocho', 'NUMERICO', 'cm', 30, 80, 'BAJA', now(), now()),
    (NULL, 'PERIMETRO_MUSLO', 'Perímetro de muslo (trofismo)', 'Centímetros, a 10 cm del polo superior de la rótula', 'NUMERICO', 'cm', 20, 90, 'SUBE', now(), now()),
    -- Flexibilidad y pruebas funcionales.
    (NULL, 'DISTANCIA_DEDOS_SUELO', 'Distancia dedos-suelo', 'Centímetros desde la punta de los dedos al suelo en flexión de tronco', 'NUMERICO', 'cm', 0, 60, 'BAJA', now(), now()),
    (NULL, 'SCHOBER', 'Test de Schober', 'Centímetros de aumento de la distancia lumbar en flexión', 'NUMERICO', 'cm', 0, 10, 'SUBE', now(), now()),
    (NULL, 'TIMED_UP_AND_GO', 'Timed Up and Go', 'Segundos para levantarse, caminar 3 m, volver y sentarse', 'NUMERICO', 's', 0, 120, 'BAJA', now(), now()),
    (NULL, 'APOYO_MONOPODAL', 'Apoyo monopodal', 'Segundos en apoyo sobre una pierna', 'NUMERICO', 's', 0, 120, 'SUBE', now(), now()),
    -- Pruebas clinicas: positivo o negativo.
    (NULL, 'TEST_LASEGUE', 'Test de Lasègue', 'Positivo si reproduce dolor ciático entre 30° y 70°', 'BOOLEANO', NULL, NULL, NULL, NULL, now(), now()),
    (NULL, 'TEST_NEER', 'Test de Neer', 'Positivo si reproduce dolor subacromial', 'BOOLEANO', NULL, NULL, NULL, NULL, now(), now()),
    (NULL, 'TEST_PHALEN', 'Test de Phalen', 'Positivo si reproduce parestesias en el territorio del mediano', 'BOOLEANO', NULL, NULL, NULL, NULL, now(), now()),
    (NULL, 'TEST_CAJON_ANTERIOR', 'Cajón anterior de rodilla', 'Positivo si hay desplazamiento anterior de la tibia', 'BOOLEANO', NULL, NULL, NULL, NULL, now(), now());
