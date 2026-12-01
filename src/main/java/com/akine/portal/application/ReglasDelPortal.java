package com.akine.portal.application;

import com.akine.clinical.spi.ContextoClinicoDeAgenda.CasoAgendable;
import com.akine.clinical.spi.ContextoClinicoDeAgenda.PlanAgendable;
import com.akine.platform.spi.problem.ProblemType;
import com.akine.portal.domain.PortalPolitica;
import com.akine.portal.domain.exception.ReglaDelPortalException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Las reglas del portal, puras: sin base, sin reloj propio. Todo sobre {@link Instant}, asi que la
 * zona de la sede no cambia nada de lo que se decide; solo cambia como se muestra.
 */
public final class ReglasDelPortal {

	private ReglasDelPortal() {
	}

	/** El caso y el plan a los que va una reserva: exactamente uno, o ninguno. */
	public record CasoParaReservar(long casoId, long planId) {
	}

	public static Instant primerInicioReservable(Instant ahora, PortalPolitica p) {
		return ahora.plus(Duration.ofHours(p.getAnticipacionMinimaHoras()));
	}

	public static Instant ultimoInicioReservable(Instant ahora, PortalPolitica p) {
		return ahora.plus(Duration.ofDays(p.getDiasHaciaAdelante()));
	}

	/** @throws ReglaDelPortalException 409 {@code portal-fuera-de-ventana} */
	public static void exigirVentana(Instant inicio, Instant ahora, PortalPolitica p) {
		if (inicio.isBefore(primerInicioReservable(ahora, p))) {
			throw ReglaDelPortalException.conflicto(ProblemType.PORTAL_FUERA_DE_VENTANA, "Muy cerca",
					"Los turnos se reservan con al menos " + p.getAnticipacionMinimaHoras() + " horas de anticipacion.");
		}
		if (inicio.isAfter(ultimoInicioReservable(ahora, p))) {
			throw ReglaDelPortalException.conflicto(ProblemType.PORTAL_FUERA_DE_VENTANA, "Muy lejos",
					"Se puede reservar hasta " + p.getDiasHaciaAdelante() + " dias hacia adelante.");
		}
	}

	/** Hasta cuando se puede cancelar un turno que empieza en {@code inicio}. */
	public static Instant cancelableHasta(Instant inicio, PortalPolitica p) {
		return inicio.minus(Duration.ofHours(p.getCancelacionHastaHoras()));
	}

	public static boolean cancelable(Instant inicio, Instant ahora, PortalPolitica p) {
		return ahora.isBefore(cancelableHasta(inicio, p));
	}

	/**
	 * El unico caso activo cuyo plan activo incluye esa oferta. Con cero o con mas de uno, vacio:
	 * adivinar a cual de dos tratamientos va una sesion seria gastar sesiones de otro plan.
	 */
	public static Optional<CasoParaReservar> casoCompatible(List<CasoAgendable> casos, long ofertaId) {
		List<CasoParaReservar> compatibles = casos.stream()
				.filter(CasoAgendable::activo)
				.flatMap(c -> c.planes().stream()
						.filter(PlanAgendable::activo)
						.filter(plan -> plan.item(ofertaId).isPresent())
						.map(plan -> new CasoParaReservar(c.casoId(), plan.planId())))
				.toList();
		return compatibles.size() == 1 ? Optional.of(compatibles.getFirst()) : Optional.empty();
	}
}
