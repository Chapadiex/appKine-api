-- Tope de sesiones por mes en la regla de cobertura (04/12/2026, pedido del usuario).
--
-- Hasta aca el tope vivia solo en el convenio (limite_sesiones_mensual) y una obra social cargada
-- solo con reglas no tenia tope. Ahora la regla puede traer el suyo: cuantas sesiones por mes cubre
-- la obra social a cada paciente con ese plan. Si la regla es de una practica, cuenta solo las
-- sesiones de esa practica; si es de todas, cuenta las del plan. Pasado el tope, la sesion se
-- cobra como particular, igual que con el tope del convenio.
--
-- NULL = sin tope. Aditiva: las reglas existentes quedan sin tope.

ALTER TABLE regla_cobertura
    ADD COLUMN limite_sesiones_mensual integer;

ALTER TABLE regla_cobertura
    ADD CONSTRAINT ck_regla_cobertura_limite_positivo
        CHECK (limite_sesiones_mensual IS NULL OR limite_sesiones_mensual > 0);
