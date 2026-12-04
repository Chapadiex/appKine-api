-- Catalogo global reducido a las diez practicas mas usadas (03/12/2026, pedido del usuario).
--
-- Quedan kinesiologia y fisioterapia: sesion, evaluacion, respiratoria, domicilio, electroterapia,
-- ultrasonido, magnetoterapia, laser, TENS y masoterapia. El resto del catalogo global (V13 y V38:
-- fonoaudiologia, nutricion, psicologia, terapia ocupacional y las demas tecnicas) se da de baja
-- logica: las filas siguen, con su motivo, porque aranceles, reglas, ofertas y sesiones viejas
-- pueden apuntarles y la historia se tiene que poder leer.
--
-- Las practicas propias de cada centro (organization_id con valor) no se tocan.

UPDATE practica
SET active = false,
    deleted_at = CURRENT_TIMESTAMP,
    deactivation_reason = 'Catalogo reducido a las 10 practicas mas usadas (V73)',
    version = version + 1,
    updated_at = CURRENT_TIMESTAMP
WHERE organization_id IS NULL
  AND active = true
  AND codigo NOT IN ('KIN_SESION', 'KIN_EVAL', 'KIN_RESPIRAT', 'KIN_DOMICILIO', 'FIS_ELECTRO',
                     'FIS_ULTRASONIDO', 'FIS_MAGNETO', 'FIS_LASER', 'FIS_TENS', 'KIN_MASOTERAPIA');
