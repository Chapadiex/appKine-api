package com.akine.organization.application;

import java.time.Instant;

import com.akine.organization.spi.AmbienteArca;

/**
 * Resultado de probar la conexion con ARCA. Una falla no es un error HTTP: es el dato.
 *
 * @param etapa              {@code null} si salio bien; si no, donde fallo (DATOS, CERTIFICADO, ACCESO,
 *                           SERVICIO, CONSULTA)
 * @param ultimoComprobante  ultimo numero autorizado del punto de venta para la factura a consumidor
 *                           final; {@code null} si no se llego a consultar
 */
public record ArcaPruebaView(
		boolean ok,
		AmbienteArca ambiente,
		String etapa,
		String detalle,
		String tipoComprobante,
		Long ultimoComprobante,
		Instant probadaEn,
		long version) {
}
