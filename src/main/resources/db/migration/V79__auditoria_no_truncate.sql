-- RN-M24-001, issue #255. TRUNCATE no dispara los triggers de fila de V12.
-- Se conserva el mismo rechazo append-only para UPDATE, DELETE y TRUNCATE.
CREATE TRIGGER trg_audit_event_no_truncate BEFORE TRUNCATE ON public.audit_event
    FOR EACH STATEMENT EXECUTE FUNCTION public.akine_auditoria_append_only();
