package com.akine.organization.spi;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

/**
 * Autorizacion de comprobantes con la configuracion de ARCA de un centro
 * (docs/diseno/AKINE-arca-facturas.md). La consume {@code billing} para facturar los cobros.
 *
 * <p>{@link #autorizar} toma la fila de {@code organization_arca} {@code FOR UPDATE} y se une a la
 * transaccion de quien llama: el numero se pide adentro, asi que dos emisiones del mismo centro
 * nunca se pisan y un rechazo no gasta numero. Nunca lanza por una respuesta de ARCA: la devuelve
 * como {@link Resultado.Rechazado}, para que quien llama pueda guardar el rechazo en la misma
 * transaccion.
 */
public interface ArcaDelCentro {

	/** La configuracion del centro, si la cargo. */
	Optional<Emisor> emisor(long organizationId);

	Resultado autorizar(long organizationId, Pedido pedido);

	/**
	 * Lo que va impreso del emisor. {@code lista} es falso si faltan datos o el certificado del
	 * ambiente real no esta vigente.
	 */
	record Emisor(
			AmbienteArca ambiente,
			String cuit,
			CondicionIva condicionIva,
			Integer puntoVenta,
			String razonSocial,
			String domicilio,
			boolean lista,
			boolean facturarCobrosAutomaticamente) {
	}

	/**
	 * Un comprobante a consumidor final por servicios. {@code receptorDocTipo} es el codigo de ARCA
	 * (96 DNI, 99 sin identificar, con numero 0). {@code asociado} solo en la nota de credito.
	 */
	record Pedido(
			ClaseDeComprobante clase,
			LocalDate fechaDelServicio,
			BigDecimal importe,
			String moneda,
			int receptorDocTipo,
			long receptorDocNro,
			Asociado asociado) {
	}

	/** La factura que cancela una nota de credito, como ARCA la pide en {@code CbtesAsoc}. */
	record Asociado(String cuit, int puntoVenta, int tipoComprobante, long numero, LocalDate fecha) {
	}

	sealed interface Resultado {

		/** ARCA autorizo: el comprobante ya tiene numero y CAE. */
		record Autorizado(
				AmbienteArca ambiente,
				String cuit,
				int puntoVenta,
				int tipoComprobante,
				long numero,
				LocalDate fecha,
				String cae,
				LocalDate caeVence) implements Resultado {
		}

		/** ARCA rechazo o no respondio; {@code detalle} es apto para mostrar. */
		record Rechazado(String etapa, String detalle) implements Resultado {
		}
	}
}
