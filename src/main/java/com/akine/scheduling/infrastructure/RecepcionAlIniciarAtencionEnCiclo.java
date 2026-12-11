package com.akine.scheduling.infrastructure;

import com.akine.scheduling.application.CicloDeRecepcionService;
import com.akine.scheduling.application.PrepagoView;
import com.akine.scheduling.spi.RecepcionAlIniciarAtencion;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * La recepcion se entera de que el profesional inicio la atencion (contrato 0.240.0). La logica
 * vive en {@link CicloDeRecepcionService#alIniciarAtencion}; aca solo se traduce el cobro previo a
 * avisos para el profesional.
 *
 * <p>El aviso sale con el mismo criterio con el que la recepcion bloquea o avisa al pasar a la sala
 * ({@link PrepagoView#pendiente()}): el centro cobra antes de atender (modo AVISO u OBLIGATORIO) y
 * no hay anticipo. Con el cobro previo apagado no hay aviso, aunque haya coseguro informativo.
 * <b>Nunca bloquea</b>: una atencion no se niega por un cobro.
 */
@Component
class RecepcionAlIniciarAtencionEnCiclo implements RecepcionAlIniciarAtencion {

	private final CicloDeRecepcionService ciclo;

	RecepcionAlIniciarAtencionEnCiclo(CicloDeRecepcionService ciclo) {
		this.ciclo = ciclo;
	}

	@Override
	public List<AvisoDeAtencion> alIniciar(
			long organizationId, long consultorioId, long turnoId, long actorCuentaId) {
		return avisosDe(ciclo.alIniciarAtencion(organizationId, consultorioId, turnoId, actorCuentaId));
	}

	@Override
	public List<AvisoDeAtencion> avisos(long organizationId, long consultorioId, long turnoId) {
		return avisosDe(ciclo.prepagoAlAtender(organizationId, consultorioId, turnoId));
	}

	static List<AvisoDeAtencion> avisosDe(Optional<PrepagoView> prepago) {
		return prepago.filter(PrepagoView::pendiente)
				.map(p -> List.of(new AvisoDeAtencion(FALTA_COBRAR_PREPAGO, mensaje(p),
						p.importeSugerido(), p.moneda(), p.concepto())))
				.orElse(List.of());
	}

	private static String mensaje(PrepagoView prepago) {
		String que = PrepagoView.COSEGURO.equals(prepago.concepto()) ? "el coseguro" : "la atencion";
		String cuanto = prepago.importeSugerido() == null
				? ""
				: " (" + prepago.importeSugerido().toPlainString()
						+ (prepago.moneda() == null ? "" : " " + prepago.moneda()) + ")";
		return "Falta cobrar " + que + cuanto + ": el centro cobra antes de atender. "
				+ "La atencion sigue; el cobro se registra en recepcion.";
	}
}
