package com.akine.contracting.spi;

import com.akine.contracting.spi.CoberturaResuelta.Origen;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/**
 * La unica copia de la regla "cuanto paga la obra social y cuanto el paciente" (V65).
 *
 * <pre>
 *   1. reglas VIGENTES a la fecha que coinciden (un campo vacio coincide con todo)
 *   2. si alguna es NO_CUBRE, gana la exclusion: no hay cobertura
 *   3. si no, gana la mas especifica: plan 4 + practica 2 + sede 1
 *   4. si no coincide ninguna, se cobra como particular
 *   5. coseguro = arancel − lo que paga la obra social, nunca negativo
 * </pre>
 *
 * <p>Es pura: no lee nada. La pantalla Coberturas, la vista previa del formulario y el registro de
 * la prestacion pasan por aca, y por eso no pueden dar resultados distintos para los mismos datos.
 *
 * <p>Importes con 2 decimales y redondeo half-up. El unico redondeo es el del porcentaje.
 */
public final class ResolutorDeCobertura {

	private static final int DECIMALES = 2;
	private static final BigDecimal CIEN = BigDecimal.valueOf(100);
	private static final BigDecimal CERO = BigDecimal.ZERO.setScale(DECIMALES);

	private ResolutorDeCobertura() {
	}

	/** Atencion sin obra social: paga todo el paciente. */
	public static CoberturaResuelta particular(BigDecimal arancel) {
		return sinCobertura(arancel, Origen.PARTICULAR, null);
	}

	/**
	 * @param reglas      las reglas de UN financiador; se ignoran las no vigentes y las que no coinciden
	 * @param planId      plan del paciente
	 * @param consultorioId sede de la atencion
	 * @param fecha       dia de la atencion, en la zona de la sede
	 */
	@SuppressWarnings("java:S107")
	public static CoberturaResuelta resolver(
			Collection<ReglaDeCobertura> reglas,
			Long planId,
			long servicioId,
			long practicaId,
			Long consultorioId,
			LocalDate fecha,
			BigDecimal arancel) {

		List<ReglaDeCobertura> candidatas = reglas.stream()
				.filter(regla -> regla.vigenteEl(fecha))
				.filter(regla -> regla.coincideCon(planId, servicioId, practicaId, consultorioId))
				.toList();
		if (candidatas.isEmpty()) {
			return sinCobertura(arancel, Origen.SIN_REGLA, null);
		}

		// Entre varias exclusiones se informa la mas especifica; el desempate por id es solo para
		// que el mismo hecho elija siempre la misma.
		Comparator<ReglaDeCobertura> masEspecifica = Comparator
				.comparingInt(ReglaDeCobertura::puntaje)
				.thenComparingLong(ReglaDeCobertura::id);

		var exclusion = candidatas.stream()
				.filter(regla -> regla.tipo() == TipoDeCobertura.NO_CUBRE)
				.max(masEspecifica);
		if (exclusion.isPresent()) {
			return sinCobertura(arancel, Origen.EXCLUSION, exclusion.get());
		}

		ReglaDeCobertura gana = candidatas.stream().max(masEspecifica).orElseThrow();
		return conRegla(gana, arancel);
	}

	/** El resultado de aplicar ESA regla, sin elegir: lo usa la vista previa del formulario. */
	public static CoberturaResuelta conRegla(ReglaDeCobertura regla, BigDecimal arancel) {
		if (regla.tipo() == TipoDeCobertura.NO_CUBRE) {
			return sinCobertura(arancel, Origen.EXCLUSION, regla);
		}
		BigDecimal total = escalar(arancel);
		BigDecimal paga = pagaFinanciador(regla.tipo(), regla.valor(), total);
		return new CoberturaResuelta(
				total, paga, Coseguro.de(total, paga), porcentaje(paga, total),
				regla.puntaje() == 0 ? Origen.REGLA_GENERAL : Origen.EXCEPCION, regla);
	}

	/** Lo que paga la obra social segun el tipo. El monto fijo tiene tope en el arancel. */
	public static BigDecimal pagaFinanciador(TipoDeCobertura tipo, BigDecimal valor, BigDecimal arancel) {
		BigDecimal total = escalar(arancel);
		return switch (tipo) {
			case TOTAL -> total;
			case PORCENTAJE -> total.multiply(valor).divide(CIEN, DECIMALES, RoundingMode.HALF_UP);
			case MONTO -> escalar(valor).min(total);
			case NO_CUBRE -> CERO;
		};
	}

	/** Si el monto fijo de la regla supera el arancel: se avisa, no se bloquea. */
	public static boolean superaElArancel(TipoDeCobertura tipo, BigDecimal valor, BigDecimal arancel) {
		return tipo == TipoDeCobertura.MONTO && valor != null && valor.compareTo(arancel) > 0;
	}

	private static CoberturaResuelta sinCobertura(BigDecimal arancel, Origen origen, ReglaDeCobertura regla) {
		BigDecimal total = escalar(arancel);
		return new CoberturaResuelta(total, CERO, total, CERO, origen, regla);
	}

	private static BigDecimal porcentaje(BigDecimal paga, BigDecimal arancel) {
		if (arancel.signum() == 0) {
			return CERO;
		}
		return paga.multiply(CIEN).divide(arancel, DECIMALES, RoundingMode.HALF_UP);
	}

	private static BigDecimal escalar(BigDecimal importe) {
		return importe.setScale(DECIMALES, RoundingMode.HALF_UP);
	}
}
