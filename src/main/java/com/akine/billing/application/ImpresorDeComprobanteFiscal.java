package com.akine.billing.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Arma el PDF de un comprobante autorizado, con el QR de ARCA (RG 4892). */
public interface ImpresorDeComprobanteFiscal {

	byte[] imprimir(Impresion impresion);

	/**
	 * Todo lo que va impreso. {@code asociado} es el numero de la factura que cancela una nota de
	 * credito; {@code simulado} agrega la leyenda de que no tiene validez fiscal. {@code detalle}
	 * son las prestaciones que el cobro pago, una por renglon.
	 */
	record Impresion(
			String titulo,
			String letra,
			int tipoComprobante,
			String numero,
			int puntoVenta,
			long numeroSinFormato,
			LocalDate fecha,
			String razonSocial,
			String cuitEmisor,
			String condicionIva,
			String domicilio,
			String sede,
			String receptorNombre,
			int receptorDocTipo,
			long receptorDocNro,
			List<Linea> detalle,
			BigDecimal importe,
			String moneda,
			String cae,
			LocalDate caeVence,
			String asociado,
			boolean simulado) {
	}

	/** Un renglon del detalle: que se pago y cuanto. */
	record Linea(String descripcion, BigDecimal importe) {
	}
}
