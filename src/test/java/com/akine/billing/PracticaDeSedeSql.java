package com.akine.billing;

import com.akine.testsupport.InsertarConId;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;

/**
 * Lo que los ITs de cobro insertan por SQL desde V83 (turno por practica): la oferta INDIVIDUAL
 * apunta a una practica del catalogo de la organizacion (sin servicio), y el precio particular de
 * una individual es el arancel de esa practica ({@code practica_arancel}).
 */
final class PracticaDeSedeSql {

	private PracticaDeSedeSql() {
	}

	/** Una practica de tipo PRACTICA de la organizacion, con su especialidad propia. */
	static long practica(JdbcTemplate jdbc, long organizationId, String codigo) {
		long especialidadId = InsertarConId.insertar(jdbc, """
				INSERT INTO especialidad (organization_id, codigo, name, valid_from, active,
				                          version, created_at, updated_at)
				VALUES (?, ?, ?, '2020-01-01 00:00:00.000000', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", organizationId, codigo, "Especialidad " + codigo);
		return InsertarConId.insertar(jdbc, """
				INSERT INTO practica (organization_id, especialidad_id, codigo, name, valid_from,
				                      active, tipo, version, created_at, updated_at)
				VALUES (?, ?, ?, ?, '2020-01-01 00:00:00.000000', true, 'PRACTICA', 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", organizationId, especialidadId, codigo, "Practica " + codigo);
	}

	/** El arancel de la practica: el precio particular de la atencion individual. */
	static long arancel(JdbcTemplate jdbc, long organizationId, long practicaId, String importe) {
		return InsertarConId.insertar(jdbc, """
				INSERT INTO practica_arancel (organization_id, practica_id, importe, moneda, version,
				                              created_at, updated_at)
				VALUES (?, ?, CAST(? AS numeric), 'ARS', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", organizationId, practicaId, new BigDecimal(importe));
	}

	/**
	 * Una regla de cobertura del financiador (plan y practica opcionales), vigente desde 2020. Es lo
	 * que reemplaza al {@code convenio_arancel} desde V83: lo que paga la obra social de una practica.
	 *
	 * @param valor nulo para TOTAL y NO_CUBRE
	 */
	static long regla(JdbcTemplate jdbc, long organizationId, long financiadorId, Long planId,
			Long practicaId, String tipo, String valor) {
		return InsertarConId.insertar(jdbc, """
				INSERT INTO regla_cobertura (organization_id, financiador_id, plan_id, practica_id, tipo,
				                             valor, vigencia_desde, version, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, CAST(? AS numeric), '2020-01-01', 0, CURRENT_TIMESTAMP,
				        CURRENT_TIMESTAMP)
				""", organizationId, financiadorId, planId, practicaId, tipo,
				valor == null ? null : new BigDecimal(valor));
	}
}
