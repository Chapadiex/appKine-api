package com.akine.organization.application;

import java.time.Instant;

import com.akine.organization.spi.AmbienteArca;
import com.akine.organization.spi.CondicionIva;

/**
 * Configuracion de ARCA de un centro, sin secretos. {@code version} 0 si nunca se edito.
 *
 * @param cuitSugerido      el CUIT de los datos fiscales de la organizacion, para precargar
 * @param pedidoPendiente   hay una clave generada en AKINE esperando el certificado de ARCA
 */
public record ArcaView(
		long organizationId,
		long version,
		EstadoArca estado,
		AmbienteArca ambiente,
		String cuit,
		CondicionIva condicionIva,
		Integer puntoVenta,
		String cuitSugerido,
		String certificadoSujeto,
		Instant certificadoVence,
		boolean pedidoPendiente,
		Instant ultimaPruebaEn,
		Boolean ultimaPruebaOk,
		String ultimaPruebaDetalle,
		boolean facturarCobrosAutomaticamente) {
}
