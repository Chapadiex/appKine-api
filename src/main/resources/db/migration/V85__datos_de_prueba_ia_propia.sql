-- =====================================================================================
-- AKINE — Datos de prueba: la organizacion 1 (el centro de prueba), si tiene la IA integrada, pasa a
-- la IA con su propia clave. Sin la organizacion 1 o sin IA contratada no hace nada.
-- =====================================================================================

UPDATE subscription_adicional SET adicional = 'IA_PROPIA' WHERE organization_id = 1 AND adicional = 'IA';
