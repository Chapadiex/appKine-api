-- Correcciones de alcance y coherencia de las vistas existentes del asistente.

CREATE OR REPLACE VIEW asistente_sql.profesionales WITH (security_barrier=true) AS
SELECT m.id AS profesional_id, cu.apellido, cu.nombre, m.role_code AS rol,
       m.consultorio_id AS sede_id, (m.active AND m.deleted_at IS NULL) AS activo
FROM membership m JOIN cuenta cu ON cu.id=m.account_id
WHERE m.organization_id=asistente_sql.org() AND m.role_code <> 'PACIENTE';

CREATE OR REPLACE VIEW asistente_sql.servicios WITH (security_barrier=true) AS
SELECT o.id AS servicio_id, coalesce(o.nombre_comercial,s.nombre) AS nombre,
       o.modalidad,o.duracion_minutos,o.capacidad,o.precio_base,o.moneda,
       o.admite_obra_social,o.active AS activo,
       o.vigencia_desde,o.vigencia_hasta,
       coalesce(p.importe,o.precio_base) AS precio_oferta_vigente_hoy,
       coalesce(p.moneda,o.moneda) AS moneda_oferta_vigente_hoy
FROM oferta_servicio_consultorio o
JOIN servicio s ON s.id=o.servicio_id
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

CREATE OR REPLACE VIEW asistente_sql.convenios WITH (security_barrier = true) AS
SELECT cv.id AS convenio_id,
	cv.financiador_id,
	f.nombre AS financiador,
	pc.nombre AS plan,
	cv.codigo,
	cv.nombre,
	cv.modalidad,
	cv.moneda,
	cv.vigencia_desde,
	cv.vigencia_hasta,
	cv.requiere_orden,
	cv.requiere_autorizacion,
	cv.requiere_credencial,
	cv.limite_sesiones_mensual,
	cv.active AS activo,
	(cv.consultorio_id IS NULL) AS alcance_organizacional
FROM convenio cv
LEFT JOIN financiador f ON f.id = cv.financiador_id
LEFT JOIN plan_cobertura pc ON pc.id = cv.plan_id
WHERE cv.organization_id = asistente_sql.org() AND (cv.consultorio_id = asistente_sql.sede() OR cv.consultorio_id IS NULL) AND asistente_sql.sede() IS NOT NULL
	AND cv.deleted_at IS NULL;

CREATE OR REPLACE VIEW asistente_sql.aranceles WITH (security_barrier = true) AS
SELECT ar.id AS arancel_id,
	ar.convenio_id,
	cv.nombre AS convenio,
	f.nombre AS financiador,
	pc.nombre AS plan,
	ar.practica_id,
	pa.codigo AS practica_codigo,
	pa.name AS practica,
	ar.oferta_id AS servicio_id,
	ar.importe_total,
	ar.importe_financiador,
	ar.coseguro,
	ar.moneda,
	ar.vigencia_desde,
	ar.vigencia_hasta,
	ar.active AS activo,
	(cv.active AND cv.deleted_at IS NULL) AS convenio_activo,
	(ar.consultorio_id IS NULL) AS alcance_organizacional
FROM convenio_arancel ar
JOIN convenio cv ON cv.id = ar.convenio_id
LEFT JOIN financiador f ON f.id = cv.financiador_id
LEFT JOIN plan_cobertura pc ON pc.id = cv.plan_id
LEFT JOIN practica pa ON pa.id = ar.practica_id
WHERE ar.organization_id = asistente_sql.org() AND (ar.consultorio_id = asistente_sql.sede() OR ar.consultorio_id IS NULL) AND asistente_sql.sede() IS NOT NULL
	AND ar.deleted_at IS NULL;

CREATE OR REPLACE VIEW asistente_sql.practicas WITH (security_barrier=true) AS
SELECT pa.id AS practica_id, pa.codigo, pa.name AS nombre,
       (pa.organization_id IS NULL) AS global, pa.active AS activa,
       pa.valid_from AS vigente_desde, pa.valid_until AS vigente_hasta,
       (pa.active AND pa.valid_from <= CURRENT_TIMESTAMP
        AND (pa.valid_until IS NULL OR CURRENT_TIMESTAMP < pa.valid_until)) AS vigente
FROM practica pa
WHERE (pa.organization_id IS NULL OR pa.organization_id = asistente_sql.org())
  AND asistente_sql.org() IS NOT NULL AND pa.deleted_at IS NULL;

CREATE OR REPLACE VIEW asistente_sql.sesiones WITH (security_barrier=true) AS
SELECT se.id AS sesion_id, hc.persona_id, se.turno_id, se.caso_id,
       se.oferta_id AS servicio_id, se.profesional_membership_id AS profesional_id,
       se.estado, se.modo, se.asistencia, se.numero_sesion, se.iniciada_en, se.cerrada_en,
       (coalesce(se.cerrada_en, se.iniciada_en) AT TIME ZONE c.timezone)::date AS fecha,
       se.numero_en_caso
FROM sesion se
JOIN consultorio c ON c.id = se.consultorio_id
LEFT JOIN historia_clinica hc ON hc.id = se.historia_clinica_id
WHERE se.organization_id = asistente_sql.org() AND se.consultorio_id = asistente_sql.sede()
  AND se.deleted_at IS NULL;

CREATE OR REPLACE VIEW asistente_sql.clinico_antecedentes WITH (security_barrier=true) AS
SELECT an.id AS antecedente_id, hc.persona_id, an.tipo, an.descripcion, an.registrado_en,
       an.origen, an.revisado_en, an.zona, an.anio
FROM historia_clinica_antecedente an
JOIN historia_clinica hc ON hc.id=an.historia_clinica_id AND hc.organization_id=an.organization_id
WHERE an.organization_id=asistente_sql.org() AND an.deleted_at IS NULL
  AND hc.deleted_at IS NULL;

CREATE OR REPLACE VIEW asistente_sql.clinico_tratamiento_parametros WITH (security_barrier=true) AS
SELECT tp.id AS parametro_id, tp.tratamiento_realizado_id AS tratamiento_id,
       tp.clave AS parametro, tp.tipo_dato, tp.valor_numerico, tp.valor_texto,
       tp.valor_booleano, tp.unidad, tp.orden
FROM tratamiento_parametro tp
JOIN tratamiento_realizado tr ON tr.id=tp.tratamiento_realizado_id AND tr.organization_id=tp.organization_id
JOIN sesion se ON se.id=tr.sesion_id AND se.organization_id=tr.organization_id AND se.consultorio_id=tr.consultorio_id
WHERE tp.organization_id=asistente_sql.org() AND tr.consultorio_id=asistente_sql.sede()
  AND tr.deleted_at IS NULL AND se.deleted_at IS NULL;

CREATE OR REPLACE VIEW asistente_sql.clinico_casos WITH (security_barrier=true) AS
SELECT ca.id AS caso_id,
	hc.persona_id,
	ca.numero_caso,
	ca.oferta_id AS servicio_id,
	ca.diagnostico_presuntivo AS diagnostico,
	ca.objetivo_terapeutico AS objetivo,
	ca.estado,
	ca.abierto_en,
	ca.cerrado_en,
	ca.motivo_cierre
FROM caso_clinico ca
JOIN historia_clinica hc ON hc.id = ca.historia_clinica_id AND hc.organization_id = ca.organization_id
WHERE ca.organization_id = asistente_sql.org() AND hc.deleted_at IS NULL;

CREATE OR REPLACE VIEW asistente_sql.clinico_planes WITH (security_barrier=true) AS
SELECT pt.id AS plan_id,
	pt.caso_clinico_id AS caso_id,
	hc.persona_id,
	pt.numero_plan,
	pt.estado,
	pv.numero_version AS version_vigente,
	pv.objetivos,
	pv.indicaciones,
	pv.frecuencia_semanal,
	pv.duracion_semanas,
	(SELECT string_agg(pi.oferta_nombre || ' x' || pi.cantidad_planificada, ', ' ORDER BY pi.id)
		FROM plan_item pi WHERE pi.plan_tratamiento_version_id = pv.id AND pi.organization_id = pt.organization_id) AS items,
	(SELECT sum(pi.cantidad_planificada)
		FROM plan_item pi WHERE pi.plan_tratamiento_version_id = pv.id AND pi.organization_id = pt.organization_id) AS sesiones_planificadas,
	pt.creado_en,
	pt.activado_en,
	pt.suspendido_en,
	pt.motivo_suspension,
	pt.finalizado_en,
	pt.motivo_finalizacion
FROM plan_tratamiento pt
JOIN caso_clinico ca ON ca.id = pt.caso_clinico_id AND ca.organization_id = pt.organization_id
JOIN historia_clinica hc ON hc.id = ca.historia_clinica_id AND hc.organization_id = ca.organization_id
LEFT JOIN plan_tratamiento_version pv
	ON pv.plan_tratamiento_id = pt.id AND pv.organization_id = pt.organization_id AND pv.numero_version = pt.ultimo_numero_version
WHERE pt.organization_id = asistente_sql.org() AND hc.deleted_at IS NULL;

CREATE OR REPLACE VIEW asistente_sql.clinico_sesiones WITH (security_barrier=true) AS
SELECT se.id AS sesion_id,
	hc.persona_id,
	se.caso_id,
	se.turno_id,
	se.oferta_id AS servicio_id,
	se.profesional_membership_id AS profesional_id,
	se.estado,
	se.numero_sesion,
	se.numero_en_caso,
	(coalesce(se.cerrada_en, se.iniciada_en) AT TIME ZONE c.timezone)::date AS fecha,
	se.motivo_clinico AS motivo,
	se.dolor_eva,
	se.dolor_zona,
	se.dolor_lateralidad,
	se.evolucion,
	se.objetivo_sesion,
	se.limitacion_funcional,
	se.respuesta_tratamiento,
	se.tolerancia,
	se.indicaciones,
	se.proxima_conducta,
	se.nota_de_cierre
FROM sesion se
JOIN consultorio c ON c.id = se.consultorio_id AND c.organization_id = se.organization_id
LEFT JOIN historia_clinica hc ON hc.id = se.historia_clinica_id AND hc.organization_id = se.organization_id
WHERE se.organization_id = asistente_sql.org() AND se.consultorio_id = asistente_sql.sede()
	AND se.deleted_at IS NULL;

CREATE OR REPLACE VIEW asistente_sql.clinico_tratamientos WITH (security_barrier=true) AS
SELECT tr.id AS tratamiento_id,
	tr.sesion_id,
	hc.persona_id,
	coalesce(tr.profesional_membership_id, se.profesional_membership_id) AS profesional_id,
	(coalesce(se.cerrada_en, se.iniciada_en, tr.registrado_en) AT TIME ZONE c.timezone)::date AS fecha,
	tr.practica_id,
	tr.practica_codigo,
	tr.practica_nombre AS practica,
	tr.tecnica,
	tr.zona,
	tr.lateralidad,
	tr.duracion_minutos,
	tr.espacio_nombre AS espacio,
	tr.observacion,
	tr.registrado_en
FROM tratamiento_realizado tr
JOIN sesion se ON se.id = tr.sesion_id AND se.organization_id = tr.organization_id AND se.consultorio_id = tr.consultorio_id
JOIN consultorio c ON c.id = tr.consultorio_id AND c.organization_id = tr.organization_id
LEFT JOIN historia_clinica hc ON hc.id = se.historia_clinica_id AND hc.organization_id = se.organization_id
WHERE tr.organization_id = asistente_sql.org() AND tr.consultorio_id = asistente_sql.sede()
	AND tr.deleted_at IS NULL AND se.deleted_at IS NULL;

CREATE OR REPLACE VIEW asistente_sql.clinico_mediciones WITH (security_barrier=true) AS
SELECT sm.id AS medicion_id,
	sm.sesion_id,
	hc.persona_id,
	(coalesce(se.cerrada_en, se.iniciada_en, sm.registrada_en) AT TIME ZONE c.timezone)::date AS fecha,
	sm.definicion_id,
	sm.definicion_codigo AS codigo,
	sm.definicion_nombre AS medicion,
	sm.definicion_tipo AS tipo,
	sm.definicion_unidad AS unidad,
	md.mejora_cuando,
	sm.lateralidad,
	sm.valor_numerico,
	sm.valor_texto,
	sm.valor_booleano,
	sm.nota,
	sm.registrada_en
FROM sesion_medicion sm
JOIN sesion se ON se.id = sm.sesion_id AND se.organization_id = sm.organization_id
JOIN consultorio c ON c.id = se.consultorio_id AND c.organization_id = se.organization_id
LEFT JOIN historia_clinica hc ON hc.id = se.historia_clinica_id AND hc.organization_id = se.organization_id
LEFT JOIN medicion_definicion md ON md.id = sm.definicion_id AND (md.organization_id IS NULL OR md.organization_id = sm.organization_id)
WHERE sm.organization_id = asistente_sql.org() AND se.consultorio_id = asistente_sql.sede()
	AND se.deleted_at IS NULL;
