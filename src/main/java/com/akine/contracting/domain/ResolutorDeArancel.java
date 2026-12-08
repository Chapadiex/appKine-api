package com.akine.contracting.domain;

import com.akine.contracting.spi.ArancelCongelado;
import com.akine.contracting.spi.ArancelVigente;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Lo que queda del motor de aranceles de convenio (RF-M16-006) desde V83.
 *
 * <p>El arancel de una practica sale de {@code practica_arancel} y lo que paga la obra social de las
 * reglas de cobertura ({@code ResolutorDeCobertura}). El convenio ya no tiene aranceles propios:
 * solo aporta requisitos (orden, autorizacion, credencial) y el tope de sesiones del mes. De aca
 * quedan dos cosas: cual convenio se aplica ese dia y como se congela lo resuelto.
 */
public final class ResolutorDeArancel {

	private ResolutorDeArancel() {
		// Utilidad de resolucion.
	}

	/**
	 * El convenio que se aplica ese dia. Como mucho hay uno por alcance: dos convenios del mismo
	 * alcance no se pueden solapar (RN-M16-002). La lista llega ordenada por
	 * {@code vigenciaDesde DESC, id DESC}, asi que ante una escritura hecha a mano gana el mas
	 * reciente.
	 */
	public static Optional<Convenio> convenioAplicable(
			List<Convenio> convenios, LocalDate fecha) {

		return convenios.stream().filter(c -> c.aplicaEl(fecha)).findFirst();
	}

	/**
	 * Convierte la resolucion en la COPIA que el consumidor guarda (RN-M16-004).
	 *
	 * <p>Congelar y leer vivo son operaciones distintas y confundirlas es el defecto que M18 no puede
	 * cometer. Ver {@link ArancelCongelado}.
	 */
	public static ArancelCongelado congelar(
			ArancelVigente vigente, Instant capturadoEl) {

		return new ArancelCongelado(
				vigente.convenioId(),
				vigente.convenioCodigo(),
				vigente.convenioNombre(),
				vigente.modalidad(),
				vigente.financiadorId(),
				vigente.planId(),
				vigente.practicaId(),
				vigente.arancelId(),
				vigente.importeTotal(),
				vigente.importeFinanciador(),
				vigente.coseguro(),
				vigente.moneda(),
				vigente.requiereOrden(),
				vigente.requiereAutorizacion(),
				vigente.requiereCredencial(),
				vigente.resueltoPara(),
				capturadoEl,
				vigente.reglaId());
	}
}
