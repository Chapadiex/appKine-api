-- Importe y descuento del cobro manual (01/12/2026). La plataforma registra cuanto cobro en dolares
-- (total_usd, que ya existia para Mercado Pago) y el descuento que aplico, sugeridos desde los
-- precios vigentes y editables.

ALTER TABLE subscription_cobro
    ADD COLUMN descuento_porcentaje numeric(5, 2);

ALTER TABLE subscription_cobro
    ADD CONSTRAINT ck_subscription_cobro_descuento
        CHECK (descuento_porcentaje IS NULL OR (descuento_porcentaje >= 0 AND descuento_porcentaje <= 100));
