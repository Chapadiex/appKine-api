package com.akine.billing.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.akine.billing.domain.ClaseComprobanteFiscal;
import com.akine.billing.domain.ComprobanteFiscal;
import com.akine.billing.domain.EstadoComprobanteFiscal;

/** Un comprobante fiscal tal como lo muestra la pantalla del cobro. */
public record ComprobanteFiscalView(
		long id,
		long cobroId,
		ClaseComprobanteFiscal clase,
		Long comprobanteAsociadoId,
		EstadoComprobanteFiscal estado,
		String ambiente,
		String cuitEmisor,
		Integer tipoComprobante,
		String letra,
		String numero,
		LocalDate fecha,
		BigDecimal importe,
		String moneda,
		Integer receptorDocTipo,
		Long receptorDocNro,
		String receptorNombre,
		String cae,
		LocalDate caeVence,
		String detalleRechazo,
		int intentos,
		Instant creadoEn) {

	public static ComprobanteFiscalView de(ComprobanteFiscal c) {
		return new ComprobanteFiscalView(c.getId(), c.getCobroId(), c.getClase(), c.getComprobanteAsociadoId(),
				c.getEstado(), c.getAmbiente(), c.getCuitEmisor(), c.getTipoComprobante(), letra(c.getTipoComprobante()),
				numero(c.getPuntoVenta(), c.getNumero()), c.getFecha(), c.getImporte(), c.getMoneda(),
				c.getReceptorDocTipo(), c.getReceptorDocNro(), c.getReceptorNombre(), c.getCae(), c.getCaeVence(),
				c.getDetalleRechazo(), c.getIntentos(), c.getCreatedAt());
	}

	/** C para 11 y 13, B para 6 y 8. */
	static String letra(Integer tipoComprobante) {
		if (tipoComprobante == null) {
			return null;
		}
		return tipoComprobante == 6 || tipoComprobante == 8 ? "B" : "C";
	}

	/** {@code 00003-00000012}, como va impreso. */
	static String numero(Integer puntoVenta, Long numero) {
		return puntoVenta == null || numero == null ? null : String.format("%05d-%08d", puntoVenta, numero);
	}
}
