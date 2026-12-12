-- =====================================================================================
-- AKINE — Cambios en vivo: avisar a las pantallas abiertas que algo cambio (12/12/2026)
--
-- Cada cambio de turnos, recepcion y caja hace un pg_notify en el canal 'akine_cambios'. Postgres
-- entrega la notificacion recien cuando la transaccion hace COMMIT (y nunca si hace ROLLBACK), asi
-- que la pantalla nunca se entera de algo que no quedo grabado. Al estar en la base cubre todos los
-- caminos que graban (pantalla, asistente, Telegram, jobs) sin tocar el codigo de negocio.
--
-- El API escucha el canal (CambiosDeLaBase) y lo reparte por SSE a quien mira esa sede.
--
-- Triggers por SENTENCIA con tabla de transicion: un insert de 50 turnos de una serie hace un aviso
-- por sede y no 50. El aviso no lleva datos: org, sede, tema, alta/cambio, hasta 20 ids y la cuenta
-- que lo hizo cuando se sabe. La pantalla vuelve a pedir lo suyo con sus permisos.
--
-- pg_notify sin nadie escuchando no cuesta nada: Postgres descarta la cola si no hay LISTEN.
-- =====================================================================================

CREATE OR REPLACE FUNCTION akine_notificar_cambio(org bigint, sede bigint, tema text, tipo text, ids bigint[],
                                                  cuenta bigint, total bigint) RETURNS void
    LANGUAGE plpgsql AS
$$
BEGIN
    PERFORM pg_notify('akine_cambios', json_build_object(
            'o', org, 's', sede, 't', tema, 'op', tipo,
            'ids', COALESCE(ids[1:20], ARRAY[]::bigint[]), 'n', total, 'c', cuenta)::text);
END;
$$;

-- turno_evento: cada reserva, confirmacion, cancelacion, ausencia o reprogramacion, con quien la hizo.
CREATE OR REPLACE FUNCTION akine_cambios_turno_evento() RETURNS trigger
    LANGUAGE plpgsql AS
$$
DECLARE
    g record;
BEGIN
    FOR g IN SELECT organization_id, consultorio_id, (tipo = 'RESERVA') AS alta, actor_cuenta_id,
                    array_agg(DISTINCT turno_id) AS ids, count(DISTINCT turno_id) AS total
             FROM nuevas
             GROUP BY organization_id, consultorio_id, (tipo = 'RESERVA'), actor_cuenta_id
        LOOP
            PERFORM akine_notificar_cambio(g.organization_id, g.consultorio_id, 'turnos',
                                           CASE WHEN g.alta THEN 'alta' ELSE 'cambio' END, g.ids,
                                           g.actor_cuenta_id, g.total);
        END LOOP;
    RETURN NULL;
END;
$$;

-- turno y recepcion: cambios que no dejan turno_evento (llegada, atencion, sala de espera).
CREATE OR REPLACE FUNCTION akine_cambios_de_turno() RETURNS trigger
    LANGUAGE plpgsql AS
$$
DECLARE
    g record;
BEGIN
    FOR g IN SELECT organization_id, consultorio_id, array_agg(DISTINCT id) AS ids, count(*) AS total
             FROM nuevas GROUP BY organization_id, consultorio_id
        LOOP
            PERFORM akine_notificar_cambio(g.organization_id, g.consultorio_id, 'turnos', 'cambio', g.ids, NULL,
                                           g.total);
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
    FOR g IN SELECT organization_id, consultorio_id, array_agg(DISTINCT turno_id) AS ids, count(*) AS total
             FROM nuevas GROUP BY organization_id, consultorio_id
        LOOP
            PERFORM akine_notificar_cambio(g.organization_id, g.consultorio_id, 'turnos', 'cambio', g.ids, NULL,
                                           g.total);
        END LOOP;
    RETURN NULL;
END;
$$;

-- movimiento_caja: cada ingreso, egreso o reversion, con quien lo registro.
CREATE OR REPLACE FUNCTION akine_cambios_movimiento_caja() RETURNS trigger
    LANGUAGE plpgsql AS
$$
DECLARE
    g record;
BEGIN
    FOR g IN SELECT organization_id, consultorio_id, registrado_por_cuenta_id, array_agg(id ORDER BY id) AS ids,
                    count(*) AS total
             FROM nuevas GROUP BY organization_id, consultorio_id, registrado_por_cuenta_id
        LOOP
            PERFORM akine_notificar_cambio(g.organization_id, g.consultorio_id, 'caja', 'alta', g.ids,
                                           g.registrado_por_cuenta_id, g.total);
        END LOOP;
    RETURN NULL;
END;
$$;

-- jornada_caja: abrir, arquear o cerrar la caja (las cifras de arriba de la pantalla).
CREATE OR REPLACE FUNCTION akine_cambios_jornada_caja() RETURNS trigger
    LANGUAGE plpgsql AS
$$
DECLARE
    g record;
BEGIN
    FOR g IN SELECT DISTINCT organization_id, consultorio_id FROM nuevas
        LOOP
            PERFORM akine_notificar_cambio(g.organization_id, g.consultorio_id, 'caja', 'cambio', NULL, NULL, 0);
        END LOOP;
    RETURN NULL;
END;
$$;

CREATE TRIGGER trg_turno_evento_cambios_en_vivo
    AFTER INSERT ON turno_evento REFERENCING NEW TABLE AS nuevas
    FOR EACH STATEMENT EXECUTE FUNCTION akine_cambios_turno_evento();

CREATE TRIGGER trg_turno_cambios_en_vivo
    AFTER UPDATE ON turno REFERENCING NEW TABLE AS nuevas
    FOR EACH STATEMENT EXECUTE FUNCTION akine_cambios_de_turno();

CREATE TRIGGER trg_recepcion_alta_cambios_en_vivo
    AFTER INSERT ON recepcion REFERENCING NEW TABLE AS nuevas
    FOR EACH STATEMENT EXECUTE FUNCTION akine_cambios_de_recepcion();

CREATE TRIGGER trg_recepcion_cambio_cambios_en_vivo
    AFTER UPDATE ON recepcion REFERENCING NEW TABLE AS nuevas
    FOR EACH STATEMENT EXECUTE FUNCTION akine_cambios_de_recepcion();

CREATE TRIGGER trg_movimiento_caja_cambios_en_vivo
    AFTER INSERT ON movimiento_caja REFERENCING NEW TABLE AS nuevas
    FOR EACH STATEMENT EXECUTE FUNCTION akine_cambios_movimiento_caja();

CREATE TRIGGER trg_jornada_caja_alta_cambios_en_vivo
    AFTER INSERT ON jornada_caja REFERENCING NEW TABLE AS nuevas
    FOR EACH STATEMENT EXECUTE FUNCTION akine_cambios_jornada_caja();

CREATE TRIGGER trg_jornada_caja_cambio_cambios_en_vivo
    AFTER UPDATE ON jornada_caja REFERENCING NEW TABLE AS nuevas
    FOR EACH STATEMENT EXECUTE FUNCTION akine_cambios_jornada_caja();
