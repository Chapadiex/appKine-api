-- =====================================================================================
-- AKINE — Subdominio propuesto en el pedido de prueba de la landing
--
-- docs/diseno/multitenant-subdominios.md §3.3 (09/12/2026). Opcional: quien pide la prueba propone
-- el subdominio de su centro; la plataforma lo ve en la bandeja y puede corregirlo al aprobar. La
-- aplicacion lo guarda ya normalizado y con formato valido; no se exige que este libre.
-- =====================================================================================

ALTER TABLE solicitud_de_prueba ADD COLUMN slug_propuesto varchar(64) COLLATE akine_ci;
COMMENT ON COLUMN solicitud_de_prueba.slug_propuesto IS 'Subdominio propuesto por quien pide la prueba; nulo si no propuso. Se aplica (o se corrige) al aprobar';
