-- =====================================================================================
-- AKINE — La atencion registra la llegada del paciente (contrato 0.240.0)
--
-- Iniciar la atencion de un turno cierra la recepcion: si nadie marco la llegada en el mostrador
-- la registra en ese momento (llegada implicita, origen AL_INICIAR_ATENCION), y si la persona
-- estaba en la sala la recepcion pasa a PASO_A_ATENCION en vez de quedar abierta para siempre.
--
-- Toma V91: la rama de subdominios multitenant (PR #306, sin mergear) usaba V91 y V92 y tendra que
-- renumerar al integrarse. Mejor que el choque aparezca en su build que en el Flyway de produccion.
-- No hay backfill: las recepciones viejas quedan como estaban y todas valen MOSTRADOR.
-- =====================================================================================

ALTER TABLE recepcion
    ADD COLUMN origen_llegada varchar(24) COLLATE akine_ci NOT NULL DEFAULT 'MOSTRADOR';

ALTER TABLE recepcion
    ADD CONSTRAINT ck_recepcion_origen_llegada
        CHECK (origen_llegada in ('MOSTRADOR','AL_INICIAR_ATENCION'));

COMMENT ON COLUMN recepcion.origen_llegada IS
    'MOSTRADOR (check-in) o AL_INICIAR_ATENCION (implicita: la hora es la del inicio de la atencion). Las implicitas NO cuentan para tiempos de espera ni puntualidad.';

ALTER TABLE recepcion DROP CONSTRAINT ck_recepcion_estado;
ALTER TABLE recepcion
    ADD CONSTRAINT ck_recepcion_estado
        CHECK (estado in ('LLEGO','VALIDADA','OBSERVADA','EN_ESPERA','LLAMADA','ANULADA','CERRADA',
                          'RETIRADO','PASO_A_ATENCION'));

-- PASO_A_ATENCION es terminal, como ANULADA, CERRADA y RETIRADO: lleva cerrada_en.
ALTER TABLE recepcion DROP CONSTRAINT ck_recepcion_cierre;
ALTER TABLE recepcion
    ADD CONSTRAINT ck_recepcion_cierre
        CHECK ((estado in ('ANULADA','CERRADA','RETIRADO','PASO_A_ATENCION')) = (cerrada_en is not null));

ALTER TABLE recepcion_evento DROP CONSTRAINT ck_recepcion_evento_tipo;
ALTER TABLE recepcion_evento
    ADD CONSTRAINT ck_recepcion_evento_tipo
        CHECK (tipo in ('LLEGADA','VALIDACION','PARTICULAR','ESPERA','LLAMADO','ANULACION',
                        'CIERRE_POR_CANCELACION','RETIRO','LLEGADA_AL_INICIAR','INICIO_DE_ATENCION'));

-- La vista del asistente expone el origen al final (CREATE OR REPLACE solo admite agregar
-- columnas al final), para que una pregunta de espera o puntualidad pueda excluir las implicitas.
CREATE OR REPLACE VIEW asistente_sql.recepciones AS
SELECT r.id AS recepcion_id,
	r.turno_id,
	t.persona_id,
	r.estado,
	r.modalidad,
	r.practica_id,
	r.llegada_en,
	(r.llegada_en AT TIME ZONE c.timezone)::date AS fecha,
	r.validada_en,
	r.en_espera_desde,
	r.llamada_en,
	r.cerrada_en,
	r.origen_llegada
FROM recepcion r
JOIN consultorio c ON c.id = r.consultorio_id
LEFT JOIN turno t ON t.id = r.turno_id
WHERE r.organization_id = asistente_sql.org() AND r.consultorio_id = asistente_sql.sede();

ALTER VIEW asistente_sql.recepciones SET (security_barrier = true);
