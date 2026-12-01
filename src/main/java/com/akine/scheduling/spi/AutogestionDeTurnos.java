package com.akine.scheduling.spi;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Los turnos del propio paciente, para el portal (diseno del portal §5.6).
 *
 * <p><b>No es un segundo camino de escritura</b>: reservar y cancelar pasan por los mismos metodos
 * que usa recepcion —lock de la sede, revalidacion, plan, evento, auditoria y aviso—, sin el chequeo
 * de {@code turno:manage}, que el portal reemplaza con su propia autorizacion. Lo que el portal no
 * puede hacer: sobreturnos, series ni traslados.
 */
public interface AutogestionDeTurnos {

	/** Los turnos de la persona con inicio en {@code [desde, hasta)}, en todas las sedes, cancelados incluidos. */
	List<TurnoDelPaciente> turnosDe(long organizationId, long personaId, Instant desde, Instant hasta);

	/** Huecos libres de una oferta, dias {@code [desde, hasta)} de la sede. Hasta 60. */
	List<HorarioLibre> horariosLibres(long organizationId, long consultorioId, long ofertaId,
			Long profesionalId, LocalDate desde, LocalDate hasta);

	/**
	 * Reserva con origen {@code PORTAL}. Nunca sobreturno: sin lugar es 409 {@code slot-no-disponible}.
	 * Cuenta el tope de turnos del portal bajo el lock de la sede.
	 *
	 * @throws TopeDeTurnosDelPortalException si ya tiene {@code maxTurnosFuturos} reservados desde el portal
	 */
	TurnoDelPaciente reservar(ReservaDelPaciente reserva);

	/**
	 * El turno que ya creo esa clave para esa persona, si lo hay. El portal lo mira antes de
	 * cualquier regla: un reintento de red devuelve el mismo turno aunque el horario ya no este libre
	 * o ya no este dentro de la ventana.
	 */
	java.util.Optional<TurnoDelPaciente> yaReservado(long organizationId, long personaId, String idempotencyKey);

	/**
	 * Cancela un turno propio, atribuido al paciente.
	 *
	 * @throws RuntimeException {@code TurnoNotAccessibleException} (404) si no existe o no es de esa persona
	 */
	TurnoDelPaciente cancelar(long organizationId, long personaId, long turnoId, long accountId);

	/** El tope de turnos futuros del portal se alcanzo. Lo traduce el portal a 409. */
	final class TopeDeTurnosDelPortalException extends RuntimeException {
		public TopeDeTurnosDelPortalException(int tope) {
			super("Ya tenes " + tope + " turnos reservados desde el portal");
		}
	}
}
