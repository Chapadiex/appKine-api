-- =====================================================================================
-- AKINE — Cuanto se repiten las preguntas al asistente
--
-- Instrumento para decidir si vale una cache de preguntas frecuentes. Una fila por forma de
-- pregunta (en frio o como repregunta) y herramientas usadas, con su contador: no hay una fila por consulta, ni cuenta, ni
-- texto de ninguna pregunta. huella = HMAC-SHA256 de la forma normalizada con una clave del
-- despliegue (AKINE_ASISTENTE_HUELLAS_CLAVE), truncado a 16 bytes. Sin clave no se escribe.
-- =====================================================================================

CREATE TABLE asistente_forma_de_pregunta
(
    organization_id bigint NOT NULL,
    consultorio_id bigint NOT NULL,
    huella char(32) NOT NULL,
    con_historial boolean NOT NULL,
    herramientas varchar(1000) NOT NULL,
    veces bigint NOT NULL DEFAULT 1,
    primera_vez timestamptz(6) NOT NULL,
    ultima_vez timestamptz(6) NOT NULL,
    CONSTRAINT pk_asistente_forma_de_pregunta
        PRIMARY KEY (organization_id, consultorio_id, huella, con_historial, herramientas),
    CONSTRAINT fk_asistente_forma_de_pregunta_org FOREIGN KEY (organization_id) REFERENCES organization (id),
    CONSTRAINT fk_asistente_forma_de_pregunta_sede FOREIGN KEY (consultorio_id) REFERENCES consultorio (id)
);
COMMENT ON TABLE asistente_forma_de_pregunta IS 'Conteo de preguntas repetidas al asistente por sede, sin texto: huella con clave de la forma normalizada.';
