package com.akine.contracting.spi;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * El arancel que se aplica a una practica en una fecha, con la explicacion de por que.
 *
 * <p><b>Es una lectura VIVA, y por eso no sirve para guardar.</b> Refleja el convenio y el arancel
 * tal como estan hoy: si mañana se corrige el importe de esta misma ventana, este record devuelve
 * el importe nuevo. Sirve para DECIDIR y para mostrar —¿cuanto sale esta practica bajo esta
 * cobertura?— y nunca para persistir. Lo que se guarda es {@link ArancelCongelado}.
 *
 * <p>Es la misma separacion, y por el mismo motivo, que {@code PlanCoberturaSnapshot} contra
 * {@code ReferenciaDeCobertura} en 03.03, y que {@code PrecioDeOferta} contra el snapshot de
 * {@code obligacion} en 07.01.
 *
 * <h2>Por que trae la explicacion y no solo el numero</h2>
 *
 * <p>RF-M16-006 pide "determinar condiciones validas para una fecha" y la etapa exige que el
 * resultado sea <b>explicable</b>. Un endpoint que devuelve 1500 y nada mas deja al administrador
 * sin poder responder la unica pregunta que importa cuando el numero no es el esperado: ¿de que
 * convenio salio? Por eso viajan el convenio, su codigo y las dos vigencias que intervinieron —la
 * del convenio y la del arancel—, que juntas son la derivacion completa.
 *
 * <h2>Importes (V39)</h2>
 *
 * <p>{@code importeFinanciador} (B) es lo que el arancel guarda. {@code importeTotal} y
 * {@code coseguro} salen de la resolucion sin precio: son los historicos del arancel, o
 * {@code null}. Quien conoce el precio de la oferta los calcula con {@link #conPrecio}, que aplica
 * {@link Coseguro#de}.
 *
 * @param convenioVigenciaHasta ultimo dia del convenio, INCLUSIVE. {@code null} = sin fin previsto
 * @param arancelVigenciaHasta  ultimo dia de ESTE importe, INCLUSIVE. {@code null} = sin fin
 * @param ofertaId              B-3: {@code null} si salio el arancel general de la practica; el id
 *                              de la oferta si salio el especifico de esa oferta (RF-M16-008)
 */
public record ArancelVigente(
		Long convenioId,
		String convenioCodigo,
		String convenioNombre,
		String modalidad,
		long financiadorId,
		long planId,
		long practicaId,
		Long arancelId,
		BigDecimal importeTotal,
		BigDecimal importeFinanciador,
		BigDecimal coseguro,
		String moneda,
		boolean requiereOrden,
		boolean requiereAutorizacion,
		boolean requiereCredencial,
		Integer limiteSesionesMensual,
		LocalDate convenioVigenciaDesde,
		LocalDate convenioVigenciaHasta,
		LocalDate arancelVigenciaDesde,
		LocalDate arancelVigenciaHasta,
		LocalDate resueltoPara,
		Long ofertaId,
		Long reglaId) {

	/** B-3: un arancel de convenio, sin regla de cobertura. */
	@SuppressWarnings("java:S107")
	public ArancelVigente(
			Long convenioId, String convenioCodigo, String convenioNombre, String modalidad,
			long financiadorId, long planId, long practicaId, Long arancelId,
			BigDecimal importeTotal, BigDecimal importeFinanciador, BigDecimal coseguro,
			String moneda, boolean requiereOrden, boolean requiereAutorizacion,
			boolean requiereCredencial, Integer limiteSesionesMensual,
			LocalDate convenioVigenciaDesde, LocalDate convenioVigenciaHasta,
			LocalDate arancelVigenciaDesde, LocalDate arancelVigenciaHasta,
			LocalDate resueltoPara, Long ofertaId) {

		this(convenioId, convenioCodigo, convenioNombre, modalidad, financiadorId, planId,
				practicaId, arancelId, importeTotal, importeFinanciador, coseguro, moneda,
				requiereOrden, requiereAutorizacion, requiereCredencial, limiteSesionesMensual,
				convenioVigenciaDesde, convenioVigenciaHasta, arancelVigenciaDesde,
				arancelVigenciaHasta, resueltoPara, ofertaId, null);
	}

	/**
	 * V66: salio de una regla de cobertura. {@code importeTotal} es el arancel de la practica y el
	 * coseguro ya esta calculado; las vigencias "del arancel" son las de la regla.
	 */
	public boolean porRegla() {
		return reglaId != null;
	}

	/**
	 * La forma anterior a B-3: un arancel GENERAL de la practica, sin oferta.
	 *
	 * <p>{@code ofertaId} (B-3, RF-M16-008) es parte de la explicacion: {@code null} dice que salio
	 * el arancel general de la practica; con valor, que salio el especifico de esa oferta, que manda
	 * sobre el general cuando se resuelve con oferta.
	 */
	@SuppressWarnings("java:S107")
	public ArancelVigente(
			long convenioId, String convenioCodigo, String convenioNombre, String modalidad,
			long financiadorId, long planId, long practicaId, long arancelId,
			BigDecimal importeTotal, BigDecimal importeFinanciador, BigDecimal coseguro,
			String moneda, boolean requiereOrden, boolean requiereAutorizacion,
			boolean requiereCredencial, Integer limiteSesionesMensual,
			LocalDate convenioVigenciaDesde, LocalDate convenioVigenciaHasta,
			LocalDate arancelVigenciaDesde, LocalDate arancelVigenciaHasta,
			LocalDate resueltoPara) {

		this(convenioId, convenioCodigo, convenioNombre, modalidad, financiadorId, planId,
				practicaId, arancelId, importeTotal, importeFinanciador, coseguro, moneda,
				requiereOrden, requiereAutorizacion, requiereCredencial, limiteSesionesMensual,
				convenioVigenciaDesde, convenioVigenciaHasta, arancelVigenciaDesde,
				arancelVigenciaHasta, resueltoPara, null);
	}

	/**
	 * El mismo arancel con el coseguro y el total calculados contra el precio de la oferta (A).
	 * Sin precio, el total y el coseguro quedan en {@code null}: no se puede saber cuanto paga el
	 * paciente.
	 */
	public ArancelVigente conPrecio(BigDecimal precioDeLaOferta) {
		if (porRegla()) {
			// El arancel de la practica ya es A: el precio de la oferta no interviene.
			return this;
		}
		BigDecimal cos = precioDeLaOferta == null ? null
				: Coseguro.de(precioDeLaOferta, importeFinanciador);
		BigDecimal total = cos == null ? null : importeFinanciador.add(cos);
		return new ArancelVigente(convenioId, convenioCodigo, convenioNombre, modalidad,
				financiadorId, planId, practicaId, arancelId, total, importeFinanciador, cos, moneda,
				requiereOrden, requiereAutorizacion, requiereCredencial, limiteSesionesMensual,
				convenioVigenciaDesde, convenioVigenciaHasta, arancelVigenciaDesde,
				arancelVigenciaHasta, resueltoPara, ofertaId);
	}
}
