-- Cambios en vivo en las pantallas del paciente (12/12/2026).
--
-- 1. El aviso suma `p`: los pacientes afectados (hasta 20), para que la ficha y la cuenta corriente de un
--    paciente reaccionen solo a lo suyo. Turnos y cobros lo llevan; caja no.
-- 2. Tema nuevo `cobros`: alta al registrar un cobro (por pantalla, asistente o Telegram) y cambio al anularlo.
--
-- Igual que V102: triggers por sentencia, pg_notify se entrega recien en el COMMIT y el aviso no lleva datos de
-- negocio.

CREATE OR REPLACE FUNCTION akine_notificar_cambio(org bigint, sede bigint, tema text, tipo text, ids bigint[],
                                                  cuenta bigint, total bigint, personas bigint[]) RETURNS void
    LANGUAGE plpgsql AS
$$
BEGIN
    PERFORM pg_notify('akine_cambios', json_build_object(
            'o', org, 's', sede, 't', tema, 'op', tipo,
            'ids', COALESCE(ids[1:20], ARRAY[]::bigint[]),
            'p', COALESCE(personas[1:20], ARRAY[]::bigint[]),
            'n', total, 'c', cuenta)::text);
END;
$$;

-- La firma vieja (sin personas) queda para la caja y la jornada.
CREATE OR REPLACE FUNCTION akine_notificar_cambio(org bigint, sede bigint, tema text, tipo text, ids bigint[],
                                                  cuenta bigint, total bigint) RETURNS void
    LANGUAGE plpgsql AS
$$
BEGIN
    PERFORM akine_notificar_cambio(org, sede, tema, tipo, ids, cuenta, total, NULL::bigint[]);
END;
$$;

CREATE OR REPLACE FUNCTION akine_cambios_turno_evento() RETURNS trigger
    LANGUAGE plpgsql AS
$$
DECLARE
    g record;
BEGIN
    FOR g IN SELECT n.organization_id, n.consultorio_id, (n.tipo = 'RESERVA') AS alta, n.actor_cuenta_id,
                    array_agg(DISTINCT n.turno_id) AS ids, count(DISTINCT n.turno_id) AS total,
                    array_agg(DISTINCT t.persona_id) FILTER (WHERE t.persona_id IS NOT NULL) AS personas
             FROM nuevas n
                      LEFT JOIN turno t ON t.id = n.turno_id
             GROUP BY n.organization_id, n.consultorio_id, (n.tipo = 'RESERVA'), n.actor_cuenta_id
        LOOP
            PERFORM akine_notificar_cambio(g.organization_id, g.consultorio_id, 'turnos',
                                           CASE WHEN g.alta THEN 'alta' ELSE 'cambio' END, g.ids,
                                           g.actor_cuenta_id, g.total, g.personas);
        END LOOP;
    RETURN NULL;
END;
$$;

CREATE OR REPLACE FUNCTION akine_cambios_de_turno() RETURNS trigger
    LANGUAGE plpgsql AS
$$
DECLARE
    g record;
BEGIN
    FOR g IN SELECT organization_id, consultorio_id, array_agg(DISTINCT id) AS ids, count(*) AS total,
                    array_agg(DISTINCT persona_id) FILTER (WHERE persona_id IS NOT NULL) AS personas
             FROM nuevas GROUP BY organization_id, consultorio_id
        LOOP
            PERFORM akine_notificar_cambio(g.organization_id, g.consultorio_id, 'turnos', 'cambio', g.ids, NULL,
                                           g.total, g.personas);
        END LOOP;
    RETURN NULL;
END;
$$;

CREATE OR REPLACE FUNCTION akine_cambios_de_recepcion() RETURNS trigger
    LANGUAGE plpgsql AS
$$
DECLARE
    g record;
BEGIN
    FOR g IN SELECT r.organization_id, r.consultorio_id, array_agg(DISTINCT r.turno_id) AS ids, count(*) AS total,
                    array_agg(DISTINCT t.persona_id) FILTER (WHERE t.persona_id IS NOT NULL) AS personas
             FROM nuevas r
                      LEFT JOIN turno t ON t.id = r.turno_id
             GROUP BY r.organization_id, r.consultorio_id
        LOOP
            PERFORM akine_notificar_cambio(g.organization_id, g.consultorio_id, 'turnos', 'cambio', g.ids, NULL,
                                           g.total, g.personas);
        END LOOP;
    RETURN NULL;
END;
$$;

CREATE OR REPLACE FUNCTION akine_cambios_de_cobro() RETURNS trigger
    LANGUAGE plpgsql AS
$$
DECLARE
    g record;
BEGIN
    -- Alta: quien lo cobro. Anulacion: quien lo anulo (si no se sabe, null y la pantalla lo trata como ajeno).
    FOR g IN SELECT organization_id, consultorio_id,
                    CASE WHEN TG_OP = 'INSERT' THEN cobrado_por_cuenta_id ELSE anulado_por_cuenta_id END AS cuenta,
                    array_agg(id ORDER BY id) AS ids, count(*) AS total,
                    array_agg(DISTINCT persona_id) FILTER (WHERE persona_id IS NOT NULL) AS personas
             FROM nuevas
             GROUP BY organization_id, consultorio_id,
                      CASE WHEN TG_OP = 'INSERT' THEN cobrado_por_cuenta_id ELSE anulado_por_cuenta_id END
        LOOP
            PERFORM akine_notificar_cambio(g.organization_id, g.consultorio_id, 'cobros',
                                           CASE WHEN TG_OP = 'INSERT' THEN 'alta' ELSE 'cambio' END, g.ids,
                                           g.cuenta, g.total, g.personas);
        END LOOP;
    RETURN NULL;
END;
$$;

CREATE TRIGGER trg_cobro_alta_cambios_en_vivo
    AFTER INSERT ON cobro REFERENCING NEW TABLE AS nuevas
    FOR EACH STATEMENT EXECUTE FUNCTION akine_cambios_de_cobro();

CREATE TRIGGER trg_cobro_cambio_cambios_en_vivo
    AFTER UPDATE ON cobro REFERENCING NEW TABLE AS nuevas
    FOR EACH STATEMENT EXECUTE FUNCTION akine_cambios_de_cobro();
