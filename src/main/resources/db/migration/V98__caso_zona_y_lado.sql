-- =====================================================================================
-- AKINE — Zona del cuerpo y lado del Caso Clinico (D2 del plan de evolucion del paciente)
--
-- Hasta aca el caso no decia de que parte del cuerpo se ocupaba: lo decia cada sesion en
-- sesion.dolor_zona, como texto libre. Con texto libre no se puede comparar un episodio con el
-- anterior de la misma rodilla ni agrupar los casos de una persona por zona.
--
-- zona: catalogo cerrado (enum ZonaCorporal). NULL = «Sin zona»: los casos viejos que el backfill
-- no pudo mapear, que el profesional completa al editar. Los casos NUEVOS la exigen en el alta
-- (lo valida la API, no la base, porque los viejos quedan en NULL).
-- lateralidad: los mismos cuatro valores que sesion.dolor_lateralidad.
--
-- BACKFILL. Para cada caso se toma la (zona, lado) mas frecuente entre sus sesiones vivas,
-- normalizando el texto con las MISMAS reglas que com.akine.clinical.domain.NormalizadorDeZona
-- (palabras enteras, minusculas, sin tildes; gana la primera regla que coincide). El lado sale
-- del texto («rodilla derecha» -> RODILLA + DERECHA, «ambas rodillas» -> BILATERAL); si el texto
-- no lo nombra, de sesion.dolor_lateralidad; y si tampoco, NO_APLICA en las zonas axiales.
-- Empate de frecuencia: gana la de la sesion mas reciente. Lo que no mapea queda NULL.
-- =====================================================================================

ALTER TABLE caso_clinico ADD COLUMN zona varchar(32) COLLATE akine_ci;
ALTER TABLE caso_clinico ADD COLUMN lateralidad varchar(16) COLLATE akine_ci;

ALTER TABLE caso_clinico ADD CONSTRAINT ck_caso_clinico_zona CHECK (zona IS NULL OR zona IN (
    'CABEZA_ATM','CERVICAL','DORSAL','LUMBAR','SACRO_COXIS','TORAX','ABDOMEN_PELVIS','HOMBRO',
    'BRAZO','CODO','ANTEBRAZO','MUNECA_MANO','CADERA','MUSLO','RODILLA','PIERNA','TOBILLO_PIE',
    'HEMICUERPO','GENERAL','OTRA'));
ALTER TABLE caso_clinico ADD CONSTRAINT ck_caso_clinico_lateralidad CHECK (lateralidad IS NULL OR
    lateralidad IN ('IZQUIERDA','DERECHA','BILATERAL','NO_APLICA'));
ALTER TABLE caso_clinico ADD CONSTRAINT ck_caso_clinico_lado_con_zona CHECK (
    lateralidad IS NULL OR zona IS NOT NULL);

COMMENT ON COLUMN caso_clinico.zona IS 'Region del cuerpo del caso (enum ZonaCorporal, V98). NULL = sin zona: caso viejo que el backfill no pudo mapear. Obligatoria al abrir casos nuevos (la exige la API)';
COMMENT ON COLUMN caso_clinico.lateralidad IS 'Lado del caso: IZQUIERDA, DERECHA, BILATERAL o NO_APLICA. NULL si no se sabe. Solo con zona';

WITH textos AS (
    SELECT s.organization_id,
           s.caso_id,
           s.iniciada_en,
           translate(lower(s.dolor_zona COLLATE "C"),
                     'áéíóúüñàèìòùÁÉÍÓÚÜÑÀÈÌÒÙ', 'aeiouunaeiouaeiouunaeiou') AS t,
           s.dolor_lateralidad COLLATE "C" AS lado_sesion
      FROM sesion s
     WHERE s.caso_id IS NOT NULL
       AND s.deleted_at IS NULL
       AND s.dolor_zona IS NOT NULL
       AND btrim(s.dolor_zona) <> ''
),
zonas AS (
    SELECT organization_id, caso_id, iniciada_en, t, lado_sesion,
           CASE
               WHEN t ~ '\m(atm|cabeza|craneo|mandibula|temporomandibular)\M' THEN 'CABEZA_ATM'
               WHEN t ~ '\m(cervical|cervicales|cervicalgia|cuello)\M' THEN 'CERVICAL'
               WHEN t ~ '\m(dorsal|dorsales|dorsalgia|toracica)\M' THEN 'DORSAL'
               WHEN t ~ '\m(lumbar|lumbares|lumbalgia|lumbosacra)\M' THEN 'LUMBAR'
               WHEN t ~ '\m(sacro|sacra|sacroiliaca|coxis|coccix)\M' THEN 'SACRO_COXIS'
               WHEN t ~ '\m(hemicuerpo|hemiplejia|hemiparesia)\M' THEN 'HEMICUERPO'
               WHEN t ~ '\m(hombro|hombros|escapula|clavicula)\M' THEN 'HOMBRO'
               WHEN t ~ '\m(codo|codos)\M' THEN 'CODO'
               WHEN t ~ '\m(antebrazo|antebrazos)\M' THEN 'ANTEBRAZO'
               WHEN t ~ '\m(muneca|munecas|mano|manos)\M' THEN 'MUNECA_MANO'
               WHEN t ~ '\m(brazo|brazos|humero)\M' THEN 'BRAZO'
               WHEN t ~ '\m(cadera|caderas|ingle|inguinal)\M' THEN 'CADERA'
               WHEN t ~ '\m(muslo|muslos|cuadriceps|isquiotibiales)\M' THEN 'MUSLO'
               WHEN t ~ '\m(rodilla|rodillas|rotula)\M' THEN 'RODILLA'
               WHEN t ~ '\m(pierna|piernas|pantorrilla|gemelos)\M' THEN 'PIERNA'
               WHEN t ~ '\m(tobillo|tobillos|pie|pies|talon|hallux)\M' THEN 'TOBILLO_PIE'
               WHEN t ~ '\m(torax|costal|costilla|costillas|esternon)\M' THEN 'TORAX'
               WHEN t ~ '\m(abdomen|abdominal|pelvis|pelvica|pelvico|perine)\M' THEN 'ABDOMEN_PELVIS'
               WHEN t ~ '\m(general|generalizado|generalizada|global)\M' THEN 'GENERAL'
           END AS zona,
           t ~ '\m(ambos|ambas|bilateral)\M' AS bilateral,
           t ~ '\m(derecho|derecha|dcho|dcha)\M' AS derecha,
           t ~ '\m(izquierdo|izquierda|izq|izdo|izda)\M' AS izquierda
      FROM textos
),
por_sesion AS (
    SELECT organization_id, caso_id, iniciada_en, zona,
           CASE
               WHEN bilateral OR (derecha AND izquierda) THEN 'BILATERAL'
               WHEN derecha THEN 'DERECHA'
               WHEN izquierda THEN 'IZQUIERDA'
               WHEN upper(lado_sesion) IN ('IZQUIERDA','DERECHA','BILATERAL','NO_APLICA') THEN upper(lado_sesion)
               WHEN zona IN ('CERVICAL','DORSAL','LUMBAR','SACRO_COXIS','TORAX','ABDOMEN_PELVIS','GENERAL') THEN 'NO_APLICA'
           END AS lado
      FROM zonas
     WHERE zona IS NOT NULL
),
ranking AS (
    SELECT organization_id, caso_id, zona, lado,
           row_number() OVER (PARTITION BY organization_id, caso_id
                              ORDER BY count(*) DESC, max(iniciada_en) DESC) AS puesto
      FROM por_sesion
     GROUP BY organization_id, caso_id, zona, lado
)
UPDATE caso_clinico c
   SET zona = r.zona,
       lateralidad = r.lado
  FROM ranking r
 WHERE r.puesto = 1
   AND c.id = r.caso_id
   AND c.organization_id = r.organization_id
   AND c.zona IS NULL;

CREATE INDEX ix_caso_clinico_zona ON caso_clinico (organization_id, historia_clinica_id, zona, lateralidad);
