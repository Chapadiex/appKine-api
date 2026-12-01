-- V66 — La prestacion se cobra con las reglas de cobertura (01/12/2026).
--
-- REQ "Aranceles, coberturas y coseguro", fase 4. Desde aca una practica con arancel propio
-- (practica_arancel, V65) se resuelve por reglas de cobertura en la recepcion y en el cierre de la
-- sesion; una practica sin arancel propio sigue por convenio y arancel de convenio, como hasta V65.
--
-- 1. La foto de la obligacion guarda la regla que se aplico. El convenio y el arancel de convenio
--    pasan a ser opcionales: una regla puede valer para un plan que no tiene convenio. El plan, la
--    cobertura, la practica, los importes y los requisitos siguen siendo obligatorios.
-- 2. Para no perder cobertura en el corte, cada arancel de convenio vigente de una practica que ya
--    tiene arancel propio se copia como regla MONTO: mismo financiador, plan, sede, practica, importe
--    y vigencia. Los aranceles especificos de una oferta (oferta_id) no tienen equivalente y no se
--    copian: esa practica pasa a la regla general.

ALTER TABLE obligacion ADD COLUMN snapshot_regla_id bigint;
COMMENT ON COLUMN obligacion.snapshot_regla_id IS 'Regla de cobertura que se aplico (V65). NULL si la cobertura salio de un arancel de convenio. Copia: no tiene FK, como el resto del snapshot';

ALTER TABLE obligacion DROP CONSTRAINT ck_obligacion_snapshot_convenio_coherente;
ALTER TABLE obligacion ADD CONSTRAINT ck_obligacion_snapshot_convenio_coherente CHECK (
    ((concepto = 'PARTICULAR')
        and (snapshot_convenio_id is null) and (snapshot_arancel_id is null)
        and (snapshot_regla_id is null) and (snapshot_plan_id is null)
        and (cobertura_id is null) and (snapshot_importe_total is null))
    or ((concepto <> 'PARTICULAR')
        and ((snapshot_arancel_id is not null) or (snapshot_regla_id is not null))
        and ((snapshot_convenio_id is null)
            or ((snapshot_convenio_codigo is not null) and (snapshot_convenio_nombre is not null)))
        and (snapshot_plan_id is not null) and (cobertura_id is not null)
        and (practica_id is not null)
        and (snapshot_importe_total is not null) and (snapshot_importe_financiador is not null)
        and (snapshot_coseguro is not null)
        and (snapshot_requeria_orden is not null) and (snapshot_requeria_autorizacion is not null)
        and (snapshot_requeria_credencial is not null) and (snapshot_credencial_vencida is not null)
        and (snapshot_vigente_el is not null) and (snapshot_capturado_en is not null)));

INSERT INTO regla_cobertura (organization_id, financiador_id, plan_id, servicio_id, practica_id,
                             consultorio_id, tipo, valor, vigencia_desde, vigencia_hasta, version,
                             created_at, updated_at)
SELECT c.organization_id,
       c.financiador_id,
       c.plan_id,
       pa.servicio_id,
       a.practica_id,
       c.consultorio_id,
       'MONTO',
       a.importe_financiador,
       GREATEST(c.vigencia_desde, a.vigencia_desde),
       CASE
           WHEN c.vigencia_hasta IS NULL THEN a.vigencia_hasta
           WHEN a.vigencia_hasta IS NULL THEN c.vigencia_hasta
           ELSE LEAST(c.vigencia_hasta, a.vigencia_hasta)
       END,
       0,
       now(),
       now()
  FROM convenio_arancel a
  JOIN convenio c
    ON c.id = a.convenio_id
   AND c.organization_id = a.organization_id
  JOIN practica_arancel pa
    ON pa.organization_id = a.organization_id
   AND pa.practica_id = a.practica_id
 WHERE a.active
   AND c.active
   AND a.oferta_id IS NULL
   AND GREATEST(c.vigencia_desde, a.vigencia_desde)
       <= COALESCE(LEAST(c.vigencia_hasta, a.vigencia_hasta), c.vigencia_hasta, a.vigencia_hasta,
                   DATE '9999-12-31')
   AND NOT EXISTS (
        SELECT 1 FROM regla_cobertura r
         WHERE r.organization_id = c.organization_id
           AND r.financiador_id = c.financiador_id
           AND r.plan_id IS NOT DISTINCT FROM c.plan_id
           AND r.practica_id = a.practica_id
           AND r.consultorio_id IS NOT DISTINCT FROM c.consultorio_id);
