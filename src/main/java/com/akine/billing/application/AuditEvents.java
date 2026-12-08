package com.akine.billing.application;

import org.slf4j.MDC;

/**
 * Los tipos de evento que {@code billing} escribe en la auditoria.
 *
 * <p>Cada modulo declara los suyos: un catalogo compartido en {@code platform} obligaria a todos los
 * modulos a depender de el. Misma decision que {@code clinical.application.AuditEvents}.
 *
 * <p>Se auditan las <b>mutaciones de caja</b> —apertura, cierre y compensacion—, que es lo que la
 * etapa declara sensible: son los tres puntos donde una persona decide algo sobre dinero real. El
 * movimiento que nace de un cobro no lleva evento propio porque el cobro ya es el hecho auditable, y
 * duplicarlo haria que la auditoria contara dos veces la misma operacion.
 */
final class AuditEvents {

	static final String CAJA_ABIERTA = "CAJA_ABIERTA";
	static final String CAJA_CERRADA = "CAJA_CERRADA";
	static final String CAJA_MOVIMIENTO_MANUAL = "CAJA_MOVIMIENTO_MANUAL";
	static final String CAJA_MOVIMIENTO_REVERTIDO = "CAJA_MOVIMIENTO_REVERTIDO";

	/**
	 * Los siete hechos de M21 que cambian lo que el centro le reclama a un financiador.
	 *
	 * <p><b>Agregar y quitar items de un borrador no se audita</b>: el borrador todavia no es un
	 * hecho —no tiene numero, nadie lo vio, no existio para el financiador— y auditar cada clic del
	 * armado enterraria los siete eventos que si importan bajo cientos que no dicen nada.
	 */
	static final String PRESENTACION_CREADA = "PRESENTACION_CREADA";
	static final String PRESENTACION_CONFIRMADA = "PRESENTACION_CONFIRMADA";
	static final String PRESENTACION_FACTURADA = "PRESENTACION_FACTURADA";
	static final String PRESENTACION_ITEM_DEBITADO = "PRESENTACION_ITEM_DEBITADO";
	static final String PRESENTACION_PAGO_REGISTRADO = "PRESENTACION_PAGO_REGISTRADO";
	/** V59: retencion o descuento de la obra social sobre una liquidacion. */
	static final String PRESENTACION_AJUSTE_REGISTRADO = "PRESENTACION_AJUSTE_REGISTRADO";
	/** V59: el resto de una deuda del financiador cobrada en parte se dio de baja con motivo. */
	static final String OBLIGACION_SALDO_DADO_DE_BAJA = "OBLIGACION_SALDO_DADO_DE_BAJA";
	static final String PRESENTACION_CONCILIADA = "PRESENTACION_CONCILIADA";
	static final String PRESENTACION_ANULADA = "PRESENTACION_ANULADA";

	/**
	 * Egresos y pagos a profesionales (M22).
	 *
	 * <p>Se auditan las cinco mutaciones y <b>no la consulta</b>: no es acceso clinico —donde toda
	 * lectura se audita por DP-03— y el volumen de un listado la volveria ruido que tapa lo que
	 * importa.
	 */
	static final String EGRESO_REGISTRADO = "EGRESO_REGISTRADO";
	static final String EGRESO_CONFIRMADO = "EGRESO_CONFIRMADO";
	static final String EGRESO_ANULADO = "EGRESO_ANULADO";
	static final String EGRESO_PAGADO = "EGRESO_PAGADO";
	static final String EGRESO_PAGO_ANULADO = "EGRESO_PAGO_ANULADO";

	/**
	 * La liquidacion de honorarios por clase (AKINE-08.09b): confirmarla crea el egreso, y anular
	 * el egreso la libera. Las dos mueven lo que se le debe a un profesional.
	 */
	static final String LIQUIDACION_HONORARIOS_CONFIRMADA = "LIQUIDACION_HONORARIOS_CONFIRMADA";
	static final String LIQUIDACION_HONORARIOS_LIBERADA = "LIQUIDACION_HONORARIOS_LIBERADA";

	/**
	 * Lo que se hace sobre un cobro ya registrado (M19, F-3). Las tres mueven plata o deuda despues
	 * de emitido el comprobante, que es justo lo que RN-M19-003 pide que no pase en silencio.
	 */
	static final String COBRO_SALDO_IMPUTADO = "COBRO_SALDO_IMPUTADO";
	static final String COBRO_ANULADO = "COBRO_ANULADO";
	static final String COBRO_REINTEGRADO = "COBRO_REINTEGRADO";

	/**
	 * El cobro en si (M19, RN-M19-003). Hasta G-12 solo se auditaba lo que se hacia DESPUES de
	 * registrarlo, y el hecho que lo origina —plata que entra— no dejaba fila.
	 */
	static final String COBRO_REGISTRADO = "COBRO_REGISTRADO";

	/**
	 * La deuda (M18). Devengar es lo que hace el cierre de la sesion; anular exige motivo
	 * (RF-M18-006) y es justo lo que una auditoria busca: un cargo que desaparece.
	 */
	static final String OBLIGACION_DEVENGADA = "OBLIGACION_DEVENGADA";
	static final String OBLIGACION_ANULADA = "OBLIGACION_ANULADA";

	/**
	 * La factura electronica de un cobro y su nota de credito (ARCA, fase 2). Se audita cada
	 * respuesta de ARCA, tambien el rechazo: es lo que explica por que un cobro no tiene factura.
	 */
	static final String COMPROBANTE_FISCAL_AUTORIZADO = "COMPROBANTE_FISCAL_AUTORIZADO";
	static final String COMPROBANTE_FISCAL_REENVIADO = "COMPROBANTE_FISCAL_REENVIADO";
	static final String COMPROBANTE_FISCAL_RECHAZADO = "COMPROBANTE_FISCAL_RECHAZADO";
	static final String COMPROBANTE_FISCAL_CANCELADO = "COMPROBANTE_FISCAL_CANCELADO";

	static final String ENTITY_COBRO = "Cobro";
	static final String ENTITY_COMPROBANTE_FISCAL = "ComprobanteFiscal";
	static final String ENTITY_OBLIGACION = "Obligacion";
	static final String ENTITY_JORNADA_CAJA = "JornadaCaja";
	static final String ENTITY_MOVIMIENTO_CAJA = "MovimientoCaja";
	static final String ENTITY_PRESENTACION = "Presentacion";
	static final String ENTITY_EGRESO = "Egreso";
	static final String ENTITY_PAGO_EGRESO = "PagoEgreso";
	static final String ENTITY_LIQUIDACION_HONORARIOS = "LiquidacionHonorario";

	private static final String MDC_TRACE_ID = "traceId";

	private AuditEvents() {
	}

	static String correlationId() {
		return MDC.get(MDC_TRACE_ID);
	}
}
