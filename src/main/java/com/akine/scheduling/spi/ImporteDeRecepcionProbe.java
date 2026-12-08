package com.akine.scheduling.spi;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

/**
 * Cuanto le toca pagar al paciente por una atencion con cobertura, preguntado desde la recepcion
 * (RQ-REC-02). Lo responde {@code billing} con la misma regla que usa el devengo del cierre, asi lo
 * que se cobra al llegar coincide con la deuda que nace al cerrar la sesion.
 *
 * <p>La interfaz vive aca por la misma razon que {@link PrepagoDeTurnoProbe}: {@code billing} ya
 * depende de {@code scheduling} y la inversa cerraria un ciclo.
 *
 * <p>Es una foto y no autoriza nada: el arancel o el tope mensual pueden cambiar entre la llegada
 * y el cierre, y la diferencia queda como saldo a favor o como deuda del paciente.
 */
public interface ImporteDeRecepcionProbe {

	/**
	 * Lo que pagaria el paciente si la atencion cerrara con esa cobertura. Vacio si no se puede
	 * cotizar (oferta o sede no resolubles): la recepcion sigue sin importe sugerido.
	 *
	 * @param coberturaId la cobertura validada en la recepcion
	 * @param momento     el inicio del turno; el dia se toma en la zona de la sede
	 */
	Optional<ImporteDeRecepcion> conCobertura(
			long organizationId, long consultorioId, long personaId, long ofertaId,
			Long coberturaId, Instant momento);

	/**
	 * Lo que pagaria el paciente como particular un turno de esa practica: su arancel (V83). Vacio
	 * si la practica no tiene arancel cargado ese dia.
	 *
	 * @param momento el inicio del turno; el dia se toma en la zona de la sede
	 */
	Optional<ImporteDeRecepcion> particular(
			long organizationId, long consultorioId, long practicaId, Instant momento);

	/**
	 * @param importe   lo que paga el paciente; cero si la cobertura lo cubre entero; {@code null}
	 *                  si termina como particular y la oferta no tiene precio ese dia
	 * @param particular {@code true} si la regla termina cobrando el precio particular (tope
	 *                  mensual alcanzado, sin convenio): el importe ya no es un coseguro
	 * @param importeTotal     lo que vale la atencion: lo que paga la cobertura mas lo que paga el
	 *                         paciente; {@code null} si no se puede saber
	 * @param importeCobertura lo que paga la obra social o prepaga; {@code null} si termina como
	 *                         particular
	 */
	record ImporteDeRecepcion(
			BigDecimal importe, String moneda, boolean particular,
			BigDecimal importeTotal, BigDecimal importeCobertura) {

		public ImporteDeRecepcion(BigDecimal importe, String moneda, boolean particular) {
			this(importe, moneda, particular, null, null);
		}
	}
}
