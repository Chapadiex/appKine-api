-- El arancel es de la practica (02/12/2026, pedido del usuario): el servicio deja de ser
-- obligatorio en el arancel y en las reglas de cobertura.
--
-- Las filas existentes conservan su servicio. Una regla con servicio sigue valiendo solo para las
-- practicas de ese servicio; una regla sin servicio vale para cualquier practica. Al resolver, la
-- regla con servicio le gana a la general sin servicio de la misma combinacion (desempate de menor
-- peso, ver ReglaDeCobertura.puntaje()).
--
-- Las foreign keys a servicio se mantienen: un NULL no las viola.

ALTER TABLE practica_arancel ALTER COLUMN servicio_id DROP NOT NULL;

ALTER TABLE regla_cobertura ALTER COLUMN servicio_id DROP NOT NULL;

COMMENT ON COLUMN practica_arancel.servicio_id IS
    'Servicio de la practica. Opcional desde V72: el arancel es de la practica';

COMMENT ON COLUMN regla_cobertura.servicio_id IS
    'NULL = cualquier practica (reglas desde V72). Con valor, solo las practicas de ese servicio';
