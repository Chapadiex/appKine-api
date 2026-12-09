-- =====================================================================================
-- AKINE — IA: consumo estimado, cupo mensual y costo oficial (docs/diseno/AKINE-ia-consumo-y-cupo.md).
--
-- ia_consumo_diario: una fila por centro, dia (UTC), funcion y modelo, que se suma con un upsert atomico
-- cada vez que una funcion de IA consulta a Claude. Nunca se borra. El costo es una ESTIMACION con los
-- precios de la configuracion; NULL si el modelo no tiene precio (no es cero).
-- ia_cupo_del_centro: cupo mensual en dolares de la IA integrada. Solo se agregan filas (rige la mas
-- reciente con vigente_desde <= ahora); sin ninguna, rige el del despliegue.
-- ia_costo_oficial_diario: lo que Anthropic informa haber cobrado por el workspace del centro en cada dia
-- UTC; lo escribe la tarea programada, solo con AKINE_ANTHROPIC_ADMIN_KEY.
-- ia_tarea_lock: lease por nombre para que la tarea corra en un solo nodo. No es de ningun centro.
-- Propietaria de las cuatro: organization.
-- =====================================================================================


CREATE TABLE ia_consumo_diario
(
    organization_id bigint NOT NULL,
    dia date NOT NULL,
    funcion varchar(40) NOT NULL,
    modelo varchar(80) NOT NULL,
    consultas bigint NOT NULL,
    tokens_entrada bigint NOT NULL,
    tokens_salida bigint NOT NULL,
    tokens_cache_leida bigint NOT NULL,
    tokens_cache_escrita bigint NOT NULL,
    costo_estimado_usd numeric(14, 6),
    actualizado_en timestamptz(6) NOT NULL,
    CONSTRAINT pk_ia_consumo_diario PRIMARY KEY (organization_id, dia, funcion, modelo),
    CONSTRAINT fk_ia_consumo_diario_org FOREIGN KEY (organization_id) REFERENCES organization (id),
    CONSTRAINT ck_ia_consumo_diario_valores CHECK (consultas >= 0 AND tokens_entrada >= 0 AND tokens_salida >= 0
        AND tokens_cache_leida >= 0 AND tokens_cache_escrita >= 0 AND (costo_estimado_usd IS NULL OR costo_estimado_usd >= 0))
);
CREATE INDEX ix_ia_consumo_diario_dia ON ia_consumo_diario (dia, organization_id);
COMMENT ON TABLE ia_consumo_diario IS 'Consumo estimado de IA por centro, dia UTC, funcion y modelo; se suma con upsert y no se borra. Propietario: modulo organization';

CREATE TABLE ia_cupo_del_centro
(
    id bigint GENERATED ALWAYS AS IDENTITY,
    organization_id bigint NOT NULL,
    cupo_usd numeric(10, 2) NOT NULL,
    vigente_desde timestamptz(6) NOT NULL,
    fijado_por bigint,
    fijado_en timestamptz(6) NOT NULL,
    CONSTRAINT pk_ia_cupo_del_centro PRIMARY KEY (id),
    CONSTRAINT fk_ia_cupo_del_centro_org FOREIGN KEY (organization_id) REFERENCES organization (id),
    CONSTRAINT fk_ia_cupo_del_centro_cuenta FOREIGN KEY (fijado_por) REFERENCES cuenta (id),
    CONSTRAINT ck_ia_cupo_del_centro_cupo CHECK (cupo_usd > 0)
);
CREATE INDEX ix_ia_cupo_del_centro_org ON ia_cupo_del_centro (organization_id, vigente_desde DESC, id DESC);
COMMENT ON TABLE ia_cupo_del_centro IS 'Historia del cupo mensual de IA integrada en dolares: rige la fila mas reciente con vigente_desde <= ahora. Solo se agregan filas. Propietario: modulo organization';


CREATE TABLE ia_costo_oficial_diario
(
    organization_id bigint NOT NULL,
    dia date NOT NULL,
    costo_usd numeric(14, 6) NOT NULL,
    sincronizado_en timestamptz(6) NOT NULL,
    CONSTRAINT pk_ia_costo_oficial_diario PRIMARY KEY (organization_id, dia),
    CONSTRAINT fk_ia_costo_oficial_diario_org FOREIGN KEY (organization_id) REFERENCES organization (id),
    CONSTRAINT ck_ia_costo_oficial_diario_costo CHECK (costo_usd >= 0)
);
COMMENT ON TABLE ia_costo_oficial_diario IS 'Costo oficial informado por Anthropic por centro y dia UTC (Admin API, opcional). Propietario: modulo organization';

CREATE TABLE ia_tarea_lock
(
    nombre varchar(60) NOT NULL,
    bloqueado_hasta timestamptz(6) NOT NULL,
    nodo varchar(120) NOT NULL,
    CONSTRAINT pk_ia_tarea_lock PRIMARY KEY (nombre)
);
COMMENT ON TABLE ia_tarea_lock IS 'Lease de las tareas programadas de IA: una sola instancia a la vez. No es de ningun centro. Propietario: modulo organization';
