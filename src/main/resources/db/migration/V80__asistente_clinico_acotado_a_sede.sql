-- #254: el contexto del asistente siempre es la organizacion y sede activas.
-- No cambia la HC organizacional ni los servicios/pantallas clinicos (ADR-0010).
-- Los casos y planes usan la sede de la oferta que origino el caso.
CREATE OR REPLACE VIEW asistente_sql.casos WITH (security_barrier = true) AS
SELECT ca.id AS caso_id, hc.persona_id, ca.numero_caso, ca.oferta_id AS servicio_id,
       ca.estado, ca.abierto_en, ca.cerrado_en
FROM caso_clinico ca
JOIN historia_clinica hc ON hc.id = ca.historia_clinica_id AND hc.organization_id = ca.organization_id
WHERE ca.organization_id = asistente_sql.org()
  AND ca.oferta_consultorio_id = asistente_sql.sede() AND hc.deleted_at IS NULL;

CREATE OR REPLACE VIEW asistente_sql.clinico_casos WITH (security_barrier = true) AS
SELECT ca.id AS caso_id, hc.persona_id, ca.numero_caso, ca.oferta_id AS servicio_id,
       ca.diagnostico_presuntivo AS diagnostico, ca.objetivo_terapeutico AS objetivo,
       ca.estado, ca.abierto_en, ca.cerrado_en, ca.motivo_cierre
FROM caso_clinico ca
JOIN historia_clinica hc ON hc.id = ca.historia_clinica_id AND hc.organization_id = ca.organization_id
WHERE ca.organization_id = asistente_sql.org()
  AND ca.oferta_consultorio_id = asistente_sql.sede() AND hc.deleted_at IS NULL;

CREATE OR REPLACE VIEW asistente_sql.clinico_planes WITH (security_barrier = true) AS
SELECT pt.id AS plan_id, pt.caso_clinico_id AS caso_id, hc.persona_id, pt.numero_plan, pt.estado,
       pv.numero_version AS version_vigente, pv.objetivos, pv.indicaciones,
       pv.frecuencia_semanal, pv.duracion_semanas,
       (SELECT string_agg(pi.oferta_nombre || ' x' || pi.cantidad_planificada, ', ' ORDER BY pi.id)
          FROM plan_item pi WHERE pi.plan_tratamiento_version_id = pv.id
            AND pi.organization_id = pt.organization_id) AS items,
       (SELECT sum(pi.cantidad_planificada) FROM plan_item pi
         WHERE pi.plan_tratamiento_version_id = pv.id AND pi.organization_id = pt.organization_id)
         AS sesiones_planificadas,
       pt.creado_en, pt.activado_en, pt.suspendido_en, pt.motivo_suspension,
       pt.finalizado_en, pt.motivo_finalizacion
FROM plan_tratamiento pt
JOIN caso_clinico ca ON ca.id = pt.caso_clinico_id AND ca.organization_id = pt.organization_id
JOIN historia_clinica hc ON hc.id = ca.historia_clinica_id AND hc.organization_id = ca.organization_id
LEFT JOIN plan_tratamiento_version pv
       ON pv.plan_tratamiento_id = pt.id AND pv.organization_id = pt.organization_id
      AND pv.numero_version = pt.ultimo_numero_version
WHERE pt.organization_id = asistente_sql.org()
  AND ca.oferta_consultorio_id = asistente_sql.sede() AND hc.deleted_at IS NULL;

-- Los antecedentes son comunes a la HC: no se les inventa una sede de origen.
-- Solo se ofrecen para pacientes vinculados clinicamente a la sede activa.
-- Las cuatro columnas finales preservan el esquema de la V78 local, si ya estaba aplicada.
CREATE OR REPLACE VIEW asistente_sql.clinico_antecedentes WITH (security_barrier = true) AS
SELECT an.id AS antecedente_id, hc.persona_id, an.tipo, an.descripcion, an.registrado_en,
       an.origen, an.revisado_en, an.zona, an.anio
FROM historia_clinica_antecedente an
JOIN historia_clinica hc ON hc.id = an.historia_clinica_id AND hc.organization_id = an.organization_id
WHERE an.organization_id = asistente_sql.org() AND an.deleted_at IS NULL AND hc.deleted_at IS NULL
  AND (
      EXISTS (SELECT 1 FROM caso_clinico ca
               WHERE ca.organization_id = hc.organization_id AND ca.historia_clinica_id = hc.id
                 AND ca.oferta_consultorio_id = asistente_sql.sede())
      OR EXISTS (SELECT 1 FROM sesion se
                  WHERE se.organization_id = hc.organization_id AND se.historia_clinica_id = hc.id
                    AND se.consultorio_id = asistente_sql.sede() AND se.deleted_at IS NULL)
      OR EXISTS (SELECT 1 FROM turno t
                  WHERE t.organization_id = hc.organization_id AND t.persona_id = hc.persona_id
                    AND t.consultorio_id = asistente_sql.sede() AND t.deleted_at IS NULL
                    AND t.estado IN ('RESERVADO', 'CONFIRMADO'))
  );
