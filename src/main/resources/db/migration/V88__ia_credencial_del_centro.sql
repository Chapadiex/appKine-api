-- =====================================================================================
-- AKINE — IA: credencial, workspace y modelo de cada centro
-- (docs/diseno/AKINE-ia-con-key-propia.md).
--
-- La venta (adicionales IA e IA_PROPIA, excluyentes) es de V82. Aca va con que clave de Anthropic se
-- atiende a cada centro:
--   IA        = integrada: la plataforma presta el servicio con una clave propia de ese cliente,
--               creada en su workspace y cargada por el administrador de plataforma.
--   IA_PROPIA = el ORG_ADMIN carga la clave de Anthropic del centro.
-- Sin respaldo a otra clave ni a otro modelo.
--
-- ia_credencial_del_centro: una sola fila por centro; el nivel contratado dice que origen vale.
-- version sale de una secuencia y no de un contador por fila: borrar la credencial y cargar otra no
-- puede repetir una version, porque el cliente HTTP de cada centro se reusa mientras no cambie.
--
-- Cifrado de la clave: AES-256-GCM con AKINE_IA_CLAVE, proposito "akine-asistente-clave-anthropic" y
-- dato asociado "asistente_proveedor_del_centro:<organization_id>" (nombre historico que se conserva
-- para no cambiar el formato de lo cifrado).
--
-- Reemplaza a asistente_proveedor_del_centro (V87, eleccion SERVIDOR/CLAUDE con respaldo al servidor): las
-- claves cargadas pasan aca como origen CENTRO, con el cifrado tal cual, y la tabla se borra. La eleccion no
-- se migra: ahora decide el plan.
--
-- El workspace y el modelo viven aparte porque existen antes que la clave (clave_cifrada es NOT NULL).
-- Propietario de las tres: organization.
-- =====================================================================================

CREATE SEQUENCE ia_credencial_del_centro_version_seq;

CREATE TABLE ia_credencial_del_centro
(
    organization_id bigint NOT NULL,
    origen varchar(12) NOT NULL,
    proveedor varchar(16) NOT NULL DEFAULT 'ANTHROPIC',
    clave_cifrada text NOT NULL,
    clave_ultimos4 varchar(4) NOT NULL,
    cargada_por bigint,
    cargada_en timestamptz(6) NOT NULL,
    workspace_id varchar(80),
    modelo varchar(80),
    api_key_id varchar(80),
    version bigint NOT NULL DEFAULT nextval('ia_credencial_del_centro_version_seq'),
    creado_en timestamptz(6) NOT NULL,
    actualizado_en timestamptz(6) NOT NULL,
    CONSTRAINT pk_ia_credencial_del_centro PRIMARY KEY (organization_id),
    CONSTRAINT fk_ia_credencial_del_centro_org FOREIGN KEY (organization_id) REFERENCES organization (id),
    CONSTRAINT fk_ia_credencial_del_centro_cuenta FOREIGN KEY (cargada_por) REFERENCES cuenta (id),
    CONSTRAINT ck_ia_credencial_del_centro_origen CHECK (origen IN ('PLATAFORMA', 'CENTRO')),
    CONSTRAINT ck_ia_credencial_del_centro_proveedor CHECK (proveedor IN ('ANTHROPIC')),
    CONSTRAINT ck_ia_credencial_del_centro_ultimos4 CHECK (char_length(clave_ultimos4) = 4),
    -- Workspace y modelo son de la credencial de plataforma; la del centro usa el modelo del despliegue.
    CONSTRAINT ck_ia_credencial_del_centro_propios CHECK (origen = 'PLATAFORMA' OR (workspace_id IS NULL AND modelo IS NULL)),
    CONSTRAINT ck_ia_credencial_del_centro_api_key CHECK (api_key_id IS NULL OR origen = 'PLATAFORMA')
);
COMMENT ON TABLE ia_credencial_del_centro IS 'Clave de Anthropic con la que se atiende la IA del centro: origen PLATAFORMA (IA integrada, la carga el administrador de plataforma) o CENTRO (IA_PROPIA, la carga el ORG_ADMIN). Una fila por centro; el nivel contratado dice cual origen vale. Propietario: modulo organization';
COMMENT ON COLUMN ia_credencial_del_centro.clave_cifrada IS 'AES-256-GCM con la clave del despliegue (AKINE_IA_CLAVE) y la organizacion como dato asociado. Nunca sale por la API.';
COMMENT ON COLUMN ia_credencial_del_centro.version IS 'Sale de ia_credencial_del_centro_version_seq y cambia con cada escritura: el cliente HTTP del centro se reusa mientras no cambie.';
COMMENT ON COLUMN ia_credencial_del_centro.api_key_id IS 'Id de la API key en Anthropic, solo origen PLATAFORMA con Admin API. Para archivarla al dejar la IA integrada.';


CREATE TABLE ia_workspace_del_centro
(
    organization_id bigint NOT NULL,
    workspace_id varchar(80) NOT NULL,
    nombre varchar(120) NOT NULL,
    creado_por bigint,
    creado_en timestamptz(6) NOT NULL,
    CONSTRAINT pk_ia_workspace_del_centro PRIMARY KEY (organization_id),
    CONSTRAINT fk_ia_workspace_del_centro_org FOREIGN KEY (organization_id) REFERENCES organization (id),
    CONSTRAINT fk_ia_workspace_del_centro_cuenta FOREIGN KEY (creado_por) REFERENCES cuenta (id)
);
COMMENT ON TABLE ia_workspace_del_centro IS 'Workspace de Anthropic del centro con IA integrada: lo crea la Admin API o lo registra a mano el administrador de plataforma. Un workspace por centro. Propietario: modulo organization';

CREATE TABLE ia_modelo_del_centro
(
    organization_id bigint NOT NULL,
    modelo varchar(80) NOT NULL,
    elegido_por bigint,
    elegido_en timestamptz(6) NOT NULL,
    CONSTRAINT pk_ia_modelo_del_centro PRIMARY KEY (organization_id),
    CONSTRAINT fk_ia_modelo_del_centro_org FOREIGN KEY (organization_id) REFERENCES organization (id),
    CONSTRAINT fk_ia_modelo_del_centro_cuenta FOREIGN KEY (elegido_por) REFERENCES cuenta (id)
);
COMMENT ON TABLE ia_modelo_del_centro IS 'Modelo de IA elegido por la plataforma para el centro con IA integrada, haya o no clave cargada. Propietario: modulo organization';

INSERT INTO ia_credencial_del_centro (organization_id, origen, clave_cifrada, clave_ultimos4, cargada_por,
                                      cargada_en, creado_en, actualizado_en)
SELECT organization_id, 'CENTRO', clave_anthropic_cifrada, clave_ultimos4, clave_cargada_por,
       COALESCE(clave_cargada_en, actualizado_en), creado_en, actualizado_en
FROM asistente_proveedor_del_centro
WHERE clave_anthropic_cifrada IS NOT NULL;

DROP TABLE asistente_proveedor_del_centro;
