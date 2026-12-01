-- Anulacion del ultimo cobro manual de una suscripcion (01/12/2026). El cobro no se borra: queda
-- en el historial con quien lo anulo, cuando y por que, y el periodo pagado vuelve atras.

ALTER TABLE subscription_cobro
    ADD COLUMN anulado_en timestamptz(6),
    ADD COLUMN anulado_por bigint,
    ADD COLUMN motivo_anulacion varchar(200) COLLATE akine_ci;

ALTER TABLE subscription_cobro
    ADD CONSTRAINT ck_subscription_cobro_anulacion
        CHECK ((anulado_en IS NULL) = (motivo_anulacion IS NULL) AND (anulado_en IS NULL) = (anulado_por IS NULL));
