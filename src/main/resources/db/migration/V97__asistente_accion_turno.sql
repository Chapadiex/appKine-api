-- =====================================================================================
-- AKINE — El asistente da turnos (AKINE-asistente-acciones §6.7, 11/12/2026)
--
-- Suma TURNO a los tipos de accion que el asistente propone y graba al confirmar. Solo cambia el
-- CHECK de V46 (ninguna migracion posterior lo toco): la fila sigue guardando solo ids.
-- V91 a V96 quedan reservadas por otra rama.
-- =====================================================================================

ALTER TABLE asistente_accion DROP CONSTRAINT ck_asistente_accion_tipo;
ALTER TABLE asistente_accion ADD CONSTRAINT ck_asistente_accion_tipo
    CHECK (tipo IN ('ASISTENCIA_CLASE', 'PAGO', 'ATENCION', 'LLEGADA', 'PACIENTE_ALTA', 'PACIENTE_EDICION', 'TURNO'));
