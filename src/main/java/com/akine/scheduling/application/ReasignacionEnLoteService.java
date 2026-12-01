package com.akine.scheduling.application;

import com.akine.platform.spi.problem.ProblemType;
import com.akine.scheduling.domain.Turno;
import com.akine.scheduling.domain.exception.ConsultorioNoAccesibleException;
import com.akine.scheduling.domain.exception.OfertaNoAgendableException;
import com.akine.scheduling.domain.exception.RecursoOcupadoException;
import com.akine.scheduling.domain.exception.SlotCompletoException;
import com.akine.scheduling.domain.exception.SlotNoDisponibleException;
import com.akine.scheduling.domain.port.SchedulingRepositoryPorts.TurnoRepositoryPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Pasa varios turnos a otro profesional <b>a la misma hora</b>: la salida de una ausencia que no es
 * cancelar (RQ-CAL-01).
 *
 * <h2>Es una reprogramacion, turno por turno</h2>
 *
 * <p>Cada turno se mueve con {@link CicloDeTurnoService#reprogramar}, a traves del proxy y en su propia
 * transaccion: el mismo lock de sede, la misma revalidacion del destino (habilitado para la oferta,
 * atiende a esa hora, con cupo, sin otro turno ni clase), el mismo evento, auditoria y aviso
 * {@code TURNO_REPROGRAMADO} que mover un turno suelto. No hay una segunda copia de esas reglas.
 *
 * <h2>Candidatos en orden</h2>
 *
 * <p>El pedido trae uno o mas profesionales de destino. Para cada turno se prueba en ese orden y queda
 * con el primero que tiene lugar. Con uno solo es "pasarlos todos a Gomez"; con varios, "repartirlos
 * entre los que esten libres". El profesional que el turno ya tiene se saltea.
 *
 * <p>Un turno sin lugar con ningun candidato vuelve {@code SIN_LUGAR} y <b>no se toca</b>: sigue con su
 * profesional, fuera de disponibilidad, para que alguien decida (cancelarlo o moverlo de hora). Un
 * rechazo no deshace los demas. Esta clase no es {@code @Transactional}, por el mismo motivo que
 * {@link CancelacionEnLoteService}.
 */
@Service
public class ReasignacionEnLoteService {

	public static final int MAXIMO_DE_ITEMS = CancelacionEnLoteService.MAXIMO_DE_ITEMS;

	/** Tope de candidatos: los profesionales de una sede que prestan un servicio, no un padron. */
	public static final int MAXIMO_DE_CANDIDATOS = 20;

	public static final String REASIGNADO = "REASIGNADO";
	public static final String SIN_LUGAR = "SIN_LUGAR";
	public static final String RECHAZADO = "RECHAZADO";

	private static final Logger log = LoggerFactory.getLogger(ReasignacionEnLoteService.class);

	private final CicloDeTurnoService ciclo;
	private final TurnoRepositoryPort turnos;
	private final AvisosDeTurno avisos;

	public ReasignacionEnLoteService(CicloDeTurnoService ciclo, TurnoRepositoryPort turnos, AvisosDeTurno avisos) {
		this.ciclo = ciclo;
		this.turnos = turnos;
		this.avisos = avisos;
	}

	/** Un turno a pasar, con la version que el cliente leyo. */
	public record Item(long turnoId, long expectedVersion) {
	}

	/**
	 * Lo que paso con un item.
	 *
	 * @param resultado               {@code REASIGNADO}, {@code SIN_LUGAR} o {@code RECHAZADO}
	 * @param profesionalAnteriorId   quien lo tenia; solo en {@code REASIGNADO}
	 * @param problemType             en {@code SIN_LUGAR}, el del ultimo candidato probado; en
	 *                                {@code RECHAZADO}, el que habria recibido la reprogramacion suelta
	 * @param turno                   el turno despues del intento; ausente si no existe o no es accesible
	 * @param aviso                   que paso con el aviso al paciente; solo en {@code REASIGNADO}
	 */
	public record ResultadoDeItem(
			long turnoId, String resultado, Long profesionalAnteriorId, String problemType, String detalle,
			TurnoView turno, AvisoAlPaciente aviso) {

		public boolean ok() {
			return REASIGNADO.equals(resultado);
		}
	}

	public List<ResultadoDeItem> reasignar(
			OperatingActor actor, long consultorioId, List<Item> items, List<Long> candidatos, String motivo) {

		if (actor == null || actor.contextOrganizationId() == null) {
			throw new AccessDeniedException("La reasignacion de turnos requiere un contexto de trabajo activo");
		}
		if (items == null || items.isEmpty()) {
			throw new IllegalArgumentException("El lote no tiene turnos");
		}
		if (items.size() > MAXIMO_DE_ITEMS) {
			throw new IllegalArgumentException("El lote no puede superar los " + MAXIMO_DE_ITEMS + " turnos");
		}
		if (candidatos == null || candidatos.isEmpty()) {
			throw new IllegalArgumentException("Hay que indicar al menos un profesional de destino");
		}
		if (candidatos.size() > MAXIMO_DE_CANDIDATOS) {
			throw new IllegalArgumentException(
					"No se pueden indicar mas de " + MAXIMO_DE_CANDIDATOS + " profesionales de destino");
		}
		if (motivo == null || motivo.isBlank()) {
			throw new IllegalArgumentException("El motivo es obligatorio (DP-04)");
		}
		List<Long> destinos = List.copyOf(new LinkedHashSet<>(candidatos));

		Set<Long> vistos = new LinkedHashSet<>();
		List<ResultadoDeItem> resultados = new ArrayList<>();
		for (Item item : items) {
			if (vistos.add(item.turnoId())) {
				resultados.add(reasignarUno(actor, consultorioId, item, destinos, motivo));
			}
		}
		log.info("Reasignacion en lote: consultorioId={} items={} reasignados={}", consultorioId,
				resultados.size(), resultados.stream().filter(ResultadoDeItem::ok).count());
		return resultados;
	}

	private ResultadoDeItem reasignarUno(
			OperatingActor actor, long consultorioId, Item item, List<Long> destinos, String motivo) {

		long organizationId = actor.contextOrganizationId();
		Optional<Turno> leido = turnos.findByIdInScope(organizationId, consultorioId, item.turnoId());
		if (leido.isEmpty()) {
			return rechazado(item, ProblemType.NOT_FOUND, "El turno no existe en esta sede", null);
		}
		Turno turno = leido.get();
		Long anterior = turno.getProfesionalMembershipId();
		TurnoView antes = TurnoView.de(turno);

		RuntimeException sinLugar = null;
		for (Long destino : destinos) {
			if (destino.equals(anterior)) {
				continue;
			}
			try {
				TurnoView movido = ciclo.reprogramar(actor, consultorioId, item.turnoId(),
						new ReprogramacionCommand(antes.inicio(), destino, motivo, item.expectedVersion()));
				return new ResultadoDeItem(item.turnoId(), REASIGNADO, anterior, null, null, movido,
						avisos.destinoDe(organizationId, movido.personaId()));
			} catch (ConsultorioNoAccesibleException sedeAjena) {
				// Sede ajena: es del lote entero, no de un item. 404, igual que la reprogramacion suelta.
				throw sedeAjena;
			} catch (SlotNoDisponibleException | SlotCompletoException | RecursoOcupadoException
					| OfertaNoAgendableException ocupado) {
				// Este candidato no puede a esa hora: se prueba el siguiente.
				sinLugar = ocupado;
			} catch (AccessDeniedException sinPermiso) {
				// Con alcance propio no se le puede pasar un turno a otro profesional.
				return rechazado(item, ProblemType.FORBIDDEN, "Sin permiso para pasar este turno", antes);
			} catch (RuntimeException rechazo) {
				// Version vieja, turno con atencion o con recepcion, ciclo cerrado: no depende del candidato.
				return new ResultadoDeItem(item.turnoId(), RECHAZADO, null,
						CancelacionEnLoteService.problemTypeDe(rechazo), rechazo.getMessage(), antes, null);
			}
		}
		if (sinLugar == null) {
			return rechazado(item, ProblemType.VALIDATION_ERROR,
					"El turno ya es del unico profesional de destino", antes);
		}
		return new ResultadoDeItem(item.turnoId(), SIN_LUGAR, null, problemTypeDeSinLugar(sinLugar),
				sinLugar.getMessage(), antes, null);
	}

	private static ResultadoDeItem rechazado(Item item, ProblemType tipo, String detalle, TurnoView turno) {
		return new ResultadoDeItem(item.turnoId(), RECHAZADO, null, tipo.uri().toString(), detalle, turno, null);
	}

	private static String problemTypeDeSinLugar(RuntimeException ocupado) {
		ProblemType tipo = switch (ocupado) {
			case SlotCompletoException completo -> ProblemType.SLOT_COMPLETO;
			case RecursoOcupadoException recurso -> ProblemType.RECURSO_OCUPADO;
			default -> ProblemType.SLOT_NO_DISPONIBLE;
		};
		return tipo.uri().toString();
	}
}
