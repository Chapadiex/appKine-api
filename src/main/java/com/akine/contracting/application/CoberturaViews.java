package com.akine.contracting.application;

import com.akine.contracting.spi.TipoDeCobertura;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Lo que {@link CoberturasService} entrega a la capa {@code api} (pantalla Coberturas, V65). */
public final class CoberturaViews {

	private CoberturaViews() {
	}

	/** @param conExcepcion si el plan tiene hoy una regla propia vigente */
	public record PlanView(long id, String nombre, boolean conExcepcion) {
	}

	public record FinanciadorView(
			long id, String nombre, String tipo, List<PlanView> planes, int reglas) {
	}

	/** Datos para cargar una regla. {@code null} en plan, practica o sede = todos. */
	public record ReglaCommand(
			Long planId,
			Long servicioId,
			Long practicaId,
			Long consultorioId,
			TipoDeCobertura tipo,
			BigDecimal valor,
			LocalDate vigenciaDesde,
			LocalDate vigenciaHasta,
			Integer limiteSesionesMensual) {

		/** Sin tope de sesiones por mes. */
		@SuppressWarnings("java:S107")
		public ReglaCommand(
				Long planId, Long servicioId, Long practicaId, Long consultorioId,
				TipoDeCobertura tipo, BigDecimal valor, LocalDate vigenciaDesde,
				LocalDate vigenciaHasta) {
			this(planId, servicioId, practicaId, consultorioId, tipo, valor, vigenciaDesde,
					vigenciaHasta, null);
		}
	}

	/** @param vigente si la regla se aplica hoy; las no vigentes no participan del calculo */
	public record ReglaView(
			long id,
			long financiadorId,
			Long planId,
			String planNombre,
			Long servicioId,
			String servicioNombre,
			Long practicaId,
			String practicaNombre,
			Long consultorioId,
			String consultorioNombre,
			TipoDeCobertura tipo,
			BigDecimal valor,
			LocalDate vigenciaDesde,
			LocalDate vigenciaHasta,
			boolean vigente,
			long version,
			Integer limiteSesionesMensual) {

		/** Sin tope de sesiones por mes. */
		@SuppressWarnings("java:S107")
		public ReglaView(
				long id, long financiadorId, Long planId, String planNombre, Long servicioId,
				String servicioNombre, Long practicaId, String practicaNombre, Long consultorioId,
				String consultorioNombre, TipoDeCobertura tipo, BigDecimal valor,
				LocalDate vigenciaDesde, LocalDate vigenciaHasta, boolean vigente, long version) {
			this(id, financiadorId, planId, planNombre, servicioId, servicioNombre, practicaId,
					practicaNombre, consultorioId, consultorioNombre, tipo, valor, vigenciaDesde,
					vigenciaHasta, vigente, version, null);
		}
	}

	/**
	 * Una practica con su arancel y lo que resulta de aplicar las reglas.
	 *
	 * @param propia        si la practica es del centro (se le puede cambiar el nombre) o global
	 * @param origen        {@code CoberturaResuelta.Origen}
	 * @param reglaAplicada etiqueta legible: "Regla general", "Excepción plan 210", "Particular"…
	 * @param regla         la regla aplicada, o {@code null}
	 */
	public record PracticaView(
			long practicaId,
			String codigo,
			String nombre,
			boolean propia,
			Long servicioId,
			String servicioNombre,
			BigDecimal arancel,
			String moneda,
			long arancelVersion,
			BigDecimal porcentajeFinanciador,
			BigDecimal pagaFinanciador,
			BigDecimal coseguro,
			String origen,
			String reglaAplicada,
			ReglaView regla) {
	}

	/**
	 * La vista previa "Así queda" de una regla sin guardar.
	 *
	 * @param practicaNombre la practica del ejemplo, o {@code null} si no hay ninguna con arancel
	 *                       con arancel (entonces los importes tambien son {@code null})
	 * @param superaElArancel el monto fijo supera el arancel del ejemplo: la obra social paga hasta el arancel
	 */
	public record SimulacionView(
			String frase,
			Long practicaId,
			String practicaNombre,
			BigDecimal arancel,
			BigDecimal pagaFinanciador,
			BigDecimal coseguro,
			boolean superaElArancel) {
	}
}
