package com.akine.scheduling.application;

import java.math.BigDecimal;

/**
 * El estado del cobro previo de la recepcion de un turno (AKINE E-6; por centro desde RQ-REC-04).
 *
 * <p>Se calcula al leer —el modo del centro, la cotizacion y el anticipo de billing—, nunca se
 * persiste en la recepcion: una segunda copia del dato divergiria en cuanto alguien anule el
 * anticipo.
 *
 * @param estado          {@link #NO_EXIGIDO}, {@link #PENDIENTE} o {@link #REGISTRADO}
 * @param importeSugerido lo que le toca pagar al paciente, cuando esta pendiente o, con el cobro
 *                        previo apagado, como dato informativo de una recepcion abierta: el precio
 *                        particular, o el coseguro si la recepcion se valido con cobertura. Es una
 *                        sugerencia: el importe lo decide quien cobra
 * @param moneda          la del importe sugerido o la del anticipo registrado
 * @param cobroId         el anticipo, cuando hay uno vigente
 * @param importe         lo que se cobro como anticipo
 * @param saldoAFavor     lo que el anticipo todavia no imputo ni reintegro
 * @param concepto        {@link #PARTICULAR} o {@link #COSEGURO}, junto con el importe sugerido
 * @param obligatorio     el centro exige el cobro y todavia falta: pasar a la sala de espera pide
 *                        una excepcion con motivo
 * @param importeTotal    lo que vale la atencion (cobertura + paciente), para mostrar la cuenta
 * @param importeCobertura lo que paga la obra social o prepaga; tambien cuando paga todo
 */
public record PrepagoView(
		String estado,
		BigDecimal importeSugerido,
		String moneda,
		Long cobroId,
		BigDecimal importe,
		BigDecimal saldoAFavor,
		String concepto,
		boolean obligatorio,
		BigDecimal importeTotal,
		BigDecimal importeCobertura) {

	/** El centro no cobra antes de atender, no hay nada que cobrar, o la recepcion esta cerrada. */
	public static final String NO_EXIGIDO = "NO_EXIGIDO";
	/** Hay algo para cobrar y todavia no hay anticipo. */
	public static final String PENDIENTE = "PENDIENTE";
	/** Hay un anticipo vigente tomado en esta recepcion. */
	public static final String REGISTRADO = "REGISTRADO";

	public static final String PARTICULAR = "PARTICULAR";
	public static final String COSEGURO = "COSEGURO";

	public PrepagoView(String estado, BigDecimal importeSugerido, String moneda, Long cobroId,
			BigDecimal importe, BigDecimal saldoAFavor, String concepto, boolean obligatorio) {
		this(estado, importeSugerido, moneda, cobroId, importe, saldoAFavor, concepto, obligatorio,
				null, null);
	}

	public PrepagoView(String estado, BigDecimal importeSugerido, String moneda, Long cobroId,
			BigDecimal importe, BigDecimal saldoAFavor) {
		this(estado, importeSugerido, moneda, cobroId, importe, saldoAFavor, null, false);
	}

	static PrepagoView noExigido() {
		return new PrepagoView(NO_EXIGIDO, null, null, null, null, null, null, false);
	}

	public boolean pendiente() {
		return PENDIENTE.equals(estado);
	}
}
