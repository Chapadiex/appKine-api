-- =====================================================================================
-- AKINE — Con que modelo responde el asistente de cada centro
-- (docs/diseno/AKINE-asistente-clave-anthropic.md).
--
-- El ORG_ADMIN elige entre el modelo del servidor (el que configura el despliegue, hoy Qwen local)
-- y Claude con la clave de API de Anthropic del propio centro. Sin fila, el modelo del servidor.
--
-- La clave va cifrada (AES-256-GCM, clave del despliegue AKINE_IA_CLAVE, con la organizacion como
-- dato asociado: copiada a otra fila no se descifra). Nunca vuelve por la API: lo unico que se
-- muestra son sus ultimos cuatro caracteres. Borrarla deja la fila sin clave y vuelve al modelo del
-- servidor. version sube con cada cambio: el agente la usa para no reusar un cliente viejo.
-- =====================================================================================

CREATE TABLE asistente_proveedor_del_centro
(
    organization_id bigint NOT NULL,
    eleccion varchar(20) NOT NULL DEFAULT 'SERVIDOR',
    clave_anthropic_cifrada text,
    clave_ultimos4 varchar(4),
    clave_cargada_por bigint,
    clave_cargada_en timestamptz(6),
    version bigint NOT NULL DEFAULT 0,
    creado_en timestamptz(6) NOT NULL,
    actualizado_en timestamptz(6) NOT NULL,
    CONSTRAINT pk_asistente_proveedor_del_centro PRIMARY KEY (organization_id),
    CONSTRAINT fk_asistente_proveedor_del_centro_org FOREIGN KEY (organization_id) REFERENCES organization (id),
    CONSTRAINT fk_asistente_proveedor_del_centro_cuenta FOREIGN KEY (clave_cargada_por) REFERENCES cuenta (id),
    CONSTRAINT ck_asistente_proveedor_del_centro_eleccion CHECK (eleccion IN ('SERVIDOR', 'CLAUDE')),
    CONSTRAINT ck_asistente_proveedor_del_centro_clave CHECK (eleccion <> 'CLAUDE' OR clave_anthropic_cifrada IS NOT NULL),
    CONSTRAINT ck_asistente_proveedor_del_centro_datos CHECK (
        (clave_anthropic_cifrada IS NULL) = (clave_ultimos4 IS NULL))
);
COMMENT ON TABLE asistente_proveedor_del_centro IS 'Modelo con el que responde el asistente del centro: el del servidor o Claude con la clave de Anthropic del centro, cifrada. Sin fila, el del servidor.';
COMMENT ON COLUMN asistente_proveedor_del_centro.clave_anthropic_cifrada IS 'AES-256-GCM con la clave del despliegue y la organizacion como dato asociado. Nunca sale por la API.';
