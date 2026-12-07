-- IA en tres niveles (06/12/2026, docs/diseno/AKINE-ia-con-key-propia.md): sin IA, con la key del
-- centro (IA_PROPIA, US$ 5) o integrada (IA, US$ 15). Los dos niveles son excluyentes.

-- 1. El adicional IA_PROPIA, y a lo sumo un nivel de IA por centro.
ALTER TABLE subscription_adicional DROP CONSTRAINT ck_subscription_adicional;
ALTER TABLE subscription_adicional
    ADD CONSTRAINT ck_subscription_adicional CHECK (adicional IN ('IA', 'IA_PROPIA'));
CREATE UNIQUE INDEX uq_subscription_adicional_un_nivel_de_ia
    ON subscription_adicional (organization_id) WHERE adicional IN ('IA', 'IA_PROPIA');
COMMENT ON TABLE subscription_adicional IS 'Adicionales contratados por el centro. IA: asistente, evolucion, sugerencias, dictado y biblioteca con la IA de AKINE. IA_PROPIA: las mismas funciones con la key del proveedor del centro (por ahora solo se vende; la carga de la key llega despues). Excluyentes. Propietario: modulo organization';

-- 2. Lo que se compra y lo que se pide guardan tambien la IA propia.
ALTER TABLE intento_de_pago ADD COLUMN ia_propia boolean DEFAULT false NOT NULL;
ALTER TABLE intento_de_pago ADD CONSTRAINT ck_intento_de_pago_un_nivel_de_ia CHECK (NOT (ia AND ia_propia));
ALTER TABLE pedido_de_cambio_de_plan ADD COLUMN ia_propia boolean DEFAULT false NOT NULL;
ALTER TABLE pedido_de_cambio_de_plan ADD COLUMN ia_propia_anterior boolean DEFAULT false NOT NULL;
ALTER TABLE pedido_de_cambio_de_plan
    ADD CONSTRAINT ck_pedido_de_cambio_de_plan_un_nivel_de_ia CHECK (NOT (ia AND ia_propia));
ALTER TABLE solicitud_de_prueba ADD COLUMN nivel_ia varchar(12);
ALTER TABLE solicitud_de_prueba
    ADD CONSTRAINT ck_solicitud_de_prueba_nivel_ia CHECK (nivel_ia IN ('NINGUNA', 'PROPIA', 'INTEGRADA'));
COMMENT ON COLUMN solicitud_de_prueba.nivel_ia IS 'Nivel de IA que le interesa: NINGUNA, PROPIA (con su key) o INTEGRADA. Nulo en los pedidos anteriores a V82; interesa_ia queda en linea';

-- 3. Precio de la IA con key propia: US$ 5 con la misma vigencia que el de la IA vigente, para que la
--    tanda vigente siga completa. Es la unica semilla de precio: el resto los carga la plataforma.
INSERT INTO precio (concepto, codigo, servicios, monto_mensual, vigente_desde, cargado_por)
SELECT 'ADICIONAL', 'IA_PROPIA', NULL, 5.00, p.vigente_desde, p.cargado_por
  FROM precio p
 WHERE p.concepto = 'ADICIONAL' AND p.codigo = 'IA'
   AND p.vigente_desde = (SELECT max(q.vigente_desde) FROM precio q
                           WHERE q.concepto = 'ADICIONAL' AND q.codigo = 'IA' AND q.vigente_desde <= now())
ON CONFLICT DO NOTHING;

