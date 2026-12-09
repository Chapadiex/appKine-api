package com.akine.scheduling.api;

import com.akine.platform.spi.problem.ProblemType;
import com.akine.scheduling.domain.exception.CantidadConfirmadaDesactualizadaException;
import com.akine.scheduling.domain.exception.CobroPrevioPendienteException;
import com.akine.scheduling.domain.exception.ConsultorioNoAccesibleException;
import com.akine.scheduling.domain.exception.ContextoClinicoInvalidoException;
import com.akine.scheduling.domain.exception.EntradaDeEsperaCerradaException;
import com.akine.scheduling.domain.exception.EntradaDeEsperaNotAccessibleException;
import com.akine.scheduling.domain.exception.EspacioNoElegibleException;
import com.akine.scheduling.domain.exception.PlanSinSesionesException;
import com.akine.scheduling.domain.exception.OcurrenciaSinLugarException;
import com.akine.scheduling.domain.exception.SedeDadaDeBajaException;
import com.akine.scheduling.domain.exception.SedeSinAgendaException;
import com.akine.scheduling.domain.exception.SerieNotAccessibleException;
import com.akine.scheduling.domain.exception.OfertaNoAgendableException;
import com.akine.scheduling.application.IdempotencyKeyConflictException;
import com.akine.scheduling.domain.exception.OfertaNotAccessibleException;
import com.akine.scheduling.domain.exception.CoberturaNoAccesibleException;
import com.akine.scheduling.domain.exception.PersonaNotAccessibleException;
import com.akine.scheduling.domain.exception.PersonaSinPerfilPacienteException;
import com.akine.scheduling.domain.exception.ProfesionalNotAccessibleException;
import com.akine.scheduling.domain.exception.RecepcionNotAccessibleException;
import com.akine.scheduling.domain.exception.RecursoOcupadoException;
import com.akine.scheduling.domain.exception.TransicionDeRecepcionNoPermitidaException;
import com.akine.scheduling.domain.exception.SlotCompletoException;
import com.akine.scheduling.domain.exception.SobreturnoTopeAlcanzadoException;
import com.akine.scheduling.domain.exception.SlotNoDisponibleException;
import com.akine.scheduling.domain.exception.TransicionDeTurnoNoPermitidaException;
import com.akine.scheduling.domain.exception.TurnoConAtencionCerradaException;
import com.akine.scheduling.domain.exception.TurnoConAtencionException;
import com.akine.scheduling.domain.exception.TurnoNotAccessibleException;
import com.akine.scheduling.domain.exception.VentanaDeAgendaDemasiadoAmpliaException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.URI;

/**
 * Traduce las excepciones de {@code scheduling} a Problem Details (RFC 7807, ADR-0005).
 *
 * <p><b>Cada modulo mapea las suyas en su propio advice</b> y nunca en
 * {@code GlobalExceptionHandler}: hacerlo alli obligaria a {@code platform.api} a importar
 * {@code scheduling.domain}, que cierra un ciclo entre modulos. Es la regla que 01.01 dejo fijada.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SchedulingProblemHandler {

	private static final Logger log = LoggerFactory.getLogger(SchedulingProblemHandler.class);

	private static final URI NOT_FOUND = ProblemType.NOT_FOUND.uri();
	private static final URI CONFLICT = ProblemType.CONFLICT.uri();
	private static final URI OFERTA_NO_AGENDABLE = ProblemType.OFERTA_NO_AGENDABLE.uri();
	private static final URI CONSULTORIO_INACTIVE = ProblemType.CONSULTORIO_INACTIVE.uri();
	private static final URI CONSULTORIO_SIN_AGENDA = ProblemType.CONSULTORIO_SIN_AGENDA.uri();
	private static final URI VENTANA_DEMASIADO_AMPLIA = ProblemType.VENTANA_DEMASIADO_AMPLIA.uri();
	private static final URI SLOT_NO_DISPONIBLE = ProblemType.SLOT_NO_DISPONIBLE.uri();
	private static final URI SLOT_COMPLETO = ProblemType.SLOT_COMPLETO.uri();
	private static final URI RECURSO_OCUPADO = ProblemType.RECURSO_OCUPADO.uri();
	private static final URI PERSONA_SIN_PERFIL_PACIENTE = ProblemType.PERSONA_SIN_PERFIL_PACIENTE.uri();
	private static final URI IDEMPOTENCY_KEY_CONFLICT = ProblemType.IDEMPOTENCY_KEY_CONFLICT.uri();
	private static final URI TURNO_TRANSICION_NO_PERMITIDA = ProblemType.TURNO_TRANSICION_NO_PERMITIDA.uri();
	private static final URI TURNO_CON_ATENCION = ProblemType.TURNO_CON_ATENCION.uri();
	private static final URI TURNO_CON_ATENCION_CERRADA = ProblemType.TURNO_CON_ATENCION_CERRADA.uri();
	private static final URI RECEPCION_TRANSICION_NO_PERMITIDA =
			ProblemType.RECEPCION_TRANSICION_NO_PERMITIDA.uri();
	private static final URI PLAN_SIN_SESIONES = ProblemType.PLAN_SIN_SESIONES.uri();
	private static final URI CONTEXTO_CLINICO_INVALIDO = ProblemType.CONTEXTO_CLINICO_INVALIDO.uri();
	private static final URI ESPACIO_NO_ELEGIBLE = ProblemType.ESPACIO_NO_ELEGIBLE.uri();
	private static final URI LISTA_DE_ESPERA_CERRADA = ProblemType.LISTA_DE_ESPERA_CERRADA.uri();

	// =================================================================================
	// No accesibles — 404
	// =================================================================================

	/**
	 * <b>404 y nunca 403</b>, aunque la sede exista y sea de otro tenant. Un 403 confirmaria su
	 * existencia, y bastaria probar ids consecutivos para enumerar las sedes de la competencia.
	 * ADR-0018.
	 */
	@ExceptionHandler(ConsultorioNoAccesibleException.class)
	public ProblemDetail handleConsultorioNoAccesible(ConsultorioNoAccesibleException exception) {
		log.debug("Consultorio no accesible desde la agenda: consultorioId={}",
				exception.getConsultorioId());
		return noEncontrado("El consultorio no existe.");
	}

	@ExceptionHandler(OfertaNotAccessibleException.class)
	public ProblemDetail handleOfertaNoAccesible(OfertaNotAccessibleException exception) {
		log.debug("Oferta no accesible desde la agenda: ofertaId={}", exception.getOfertaId());
		return noEncontrado("La oferta no existe en esta sede.");
	}

	// =================================================================================
	// Conflicto — 409
	// =================================================================================

	/**
	 * <b>409 y no 404 a proposito.</b> La oferta existe y quien pregunta la esta viendo en la
	 * lista; contestar 404 mandaria a la pantalla a decir "no encontrada" sobre algo que el usuario
	 * tiene delante de los ojos.
	 *
	 * <p>El motivo viaja en el {@code detail} porque decide que puede ofrecer la pantalla: si la
	 * oferta esta de baja, reactivarla; si es la vigencia, mover la fecha.
	 */
	@ExceptionHandler(OfertaNoAgendableException.class)
	public ProblemDetail handleOfertaNoAgendable(OfertaNoAgendableException exception) {
		log.debug("Oferta no agendable: ofertaId={}", exception.getOfertaId());
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT, exception.getMessage());
		problem.setType(OFERTA_NO_AGENDABLE);
		problem.setTitle("La oferta no puede agendar turnos");
		return problem;
	}

	/** La sede se dio de baja: el mismo 409 que {@code resource} da para hechos nuevos en ella. */
	@ExceptionHandler(SedeDadaDeBajaException.class)
	public ProblemDetail handleSedeDadaDeBaja(SedeDadaDeBajaException exception) {
		log.debug("Escritura de agenda en sede dada de baja: consultorioId={}",
				exception.getConsultorioId());
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT, exception.getMessage());
		problem.setType(CONSULTORIO_INACTIVE);
		problem.setTitle("La sede esta dada de baja");
		return problem;
	}

	/**
	 * La sede esta activa pero todavia no abrio su agenda (V140). Distinto de la baja: esta va a
	 * abrir, y la pantalla tiene que poder decir "termina de configurar la sede".
	 */
	@ExceptionHandler(SedeSinAgendaException.class)
	public ProblemDetail handleSedeSinAgenda(SedeSinAgendaException exception) {
		log.debug("Escritura de agenda en sede sin agenda habilitada: consultorioId={}",
				exception.getConsultorioId());
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT, exception.getMessage());
		problem.setType(CONSULTORIO_SIN_AGENDA);
		problem.setTitle("La sede no esta habilitada para agenda");
		return problem;
	}

	// =================================================================================
	// Peticion invalida — 400
	// =================================================================================

	/**
	 * Lleva {@code maxDays} como propiedad extra, igual que en M05.
	 *
	 * <p>Sin ese numero la pantalla solo puede mostrar el error; con el, puede recortar la ventana
	 * sola y reintentar. Es la diferencia entre un mensaje y una accion.
	 */
	@ExceptionHandler(VentanaDeAgendaDemasiadoAmpliaException.class)
	public ProblemDetail handleVentanaDemasiadoAmplia(
			VentanaDeAgendaDemasiadoAmpliaException exception) {

		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.BAD_REQUEST, exception.getMessage());
		problem.setType(VENTANA_DEMASIADO_AMPLIA);
		problem.setTitle("La ventana consultada es demasiado amplia");
		problem.setProperty("maxDays", exception.getMaximoDias());
		return problem;
	}
	// =================================================================================
	// Turnos — 404 y 409
	// =================================================================================

	@ExceptionHandler(TurnoNotAccessibleException.class)
	public ProblemDetail handleTurnoNoAccesible(TurnoNotAccessibleException exception) {
		log.debug("Turno no accesible: turnoId={}", exception.getTurnoId());
		return noEncontrado("El turno no existe.");
	}

	@ExceptionHandler(CoberturaNoAccesibleException.class)
	public ProblemDetail handleCoberturaNoAccesible(CoberturaNoAccesibleException exception) {
		log.debug("Cobertura elegida no accesible: coberturaId={}", exception.getCoberturaId());
		return noEncontrado("La cobertura no existe para esta persona o no esta vigente ese dia.");
	}

	@ExceptionHandler(PersonaNotAccessibleException.class)
	public ProblemDetail handlePersonaNoAccesible(PersonaNotAccessibleException exception) {
		log.debug("Persona no accesible desde la agenda: personaId={}", exception.getPersonaId());
		return noEncontrado("La persona no existe.");
	}

	/**
	 * 403 {@code forbidden}, el mismo tipo que cualquier permiso denegado, con {@code alcance = "PROPIO"}:
	 * el lector solo ve su propia agenda (historial de agenda).
	 */
	@ExceptionHandler(com.akine.scheduling.application.AgendaAjenaException.class)
	public ProblemDetail handleAgendaAjena(com.akine.scheduling.application.AgendaAjenaException exception) {
		log.info("Acceso denegado a una agenda ajena con alcance propio");
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				org.springframework.http.HttpStatus.FORBIDDEN, exception.getMessage());
		problem.setTitle("Acceso denegado");
		problem.setType(ProblemType.FORBIDDEN.uri());
		problem.setProperty("alcance", "PROPIO");
		return problem;
	}

	@ExceptionHandler(ProfesionalNotAccessibleException.class)
	public ProblemDetail handleProfesionalNoAccesible(ProfesionalNotAccessibleException exception) {
		log.debug("Profesional no accesible desde la agenda: profesionalId={}", exception.getProfesionalId());
		return noEncontrado("El profesional no existe.");
	}

	/**
	 * <b>Un tipo propio y no un {@code conflict} generico.</b> "El hueco ya no existe" manda a la
	 * pantalla a recargar la agenda; "no hay cupo" manda a ofrecer el turno siguiente. Con un tipo
	 * unico el cliente tendria que adivinar leyendo prosa en castellano.
	 */
	@ExceptionHandler(SlotNoDisponibleException.class)
	public ProblemDetail handleSlotNoDisponible(SlotNoDisponibleException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT, exception.getMessage());
		problem.setType(SLOT_NO_DISPONIBLE);
		problem.setTitle("El horario elegido ya no esta disponible");
		problem.setProperty("motivo", exception.getMotivo());
		// Disponibilidad central (0.158.0): un cierre con su franja y su sede, y el detail que lo dice.
		if (exception.getConflicto() != null) {
			problem.setDetail(exception.getMotivo());
			exception.getConflicto().propiedades().forEach(problem::setProperty);
		}
		return problem;
	}

	@ExceptionHandler(SlotCompletoException.class)
	public ProblemDetail handleSlotCompleto(SlotCompletoException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT, exception.getMessage());
		problem.setType(SLOT_COMPLETO);
		problem.setTitle("El turno ya no tiene cupo");
		problem.setProperty("cupoTotal", exception.getCupoTotal());
		return problem;
	}

	@ExceptionHandler(SobreturnoTopeAlcanzadoException.class)
	public ProblemDetail handleSobreturnoTope(SobreturnoTopeAlcanzadoException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT, exception.getMessage());
		problem.setType(ProblemType.SOBRETURNO_TOPE_ALCANZADO.uri());
		problem.setTitle("El horario no admite mas sobreturnos");
		problem.setProperty("tope", exception.getTope());
		return problem;
	}

	@ExceptionHandler(RecursoOcupadoException.class)
	public ProblemDetail handleRecursoOcupado(RecursoOcupadoException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT, exception.getMessage());
		problem.setType(RECURSO_OCUPADO);
		problem.setTitle("El recurso ya esta ocupado en ese horario");
		problem.setProperty("recurso", exception.getRecurso());
		// Con que choca, si es un turno: "ya tiene un turno entre las 10:00 y las 10:45" (TURNO.md §36).
		if (exception.getConflictoInicio() != null) {
			if (exception.getTurnoEnConflictoId() != null) {
				problem.setProperty("turnoEnConflictoId", exception.getTurnoEnConflictoId());
			}
			problem.setProperty("conflictoInicio", exception.getConflictoInicio().toString());
			problem.setProperty("conflictoFin", exception.getConflictoFin().toString());
		}
		// Agenda de clases y avisos (0.156.0): una clase, quiza de otra sede. Mismo type, mas datos.
		if (exception.getConflictoTipo() != null) {
			problem.setProperty("conflictoTipo", exception.getConflictoTipo());
		}
		if (exception.getClaseEnConflictoId() != null) {
			problem.setProperty("claseEnConflictoId", exception.getClaseEnConflictoId());
		}
		if (exception.getConflictoConsultorioId() != null) {
			problem.setProperty("conflictoConsultorioId", exception.getConflictoConsultorioId());
		}
		// Disponibilidad central (0.158.0): nombre de la sede, si es la misma, y el detail con la franja.
		if (exception.getConflicto() != null) {
			exception.getConflicto().propiedades().forEach(problem::setProperty);
		}
		return problem;
	}

	/**
	 * Transicion imposible: el turno ya cerro su ciclo, o su ventana temporal no la admite.
	 *
	 * <p>Lleva {@code motivo} como propiedad extra, y no es decoracion: "ya esta cancelado" y "ya
	 * empezo" llevan al mismo tipo pero a mensajes distintos, y sin el la pantalla tendria que
	 * leer prosa en castellano para saber cual mostrar.
	 */
	@ExceptionHandler(TransicionDeTurnoNoPermitidaException.class)
	public ProblemDetail handleTransicionNoPermitida(TransicionDeTurnoNoPermitidaException exception) {
		log.debug("Transicion de turno rechazada: turnoId={} motivo={}",
				exception.getTurnoId(), exception.getMotivo());
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT, exception.getMessage());
		problem.setType(TURNO_TRANSICION_NO_PERMITIDA);
		problem.setTitle("El turno no admite esa operacion");
		problem.setProperty("motivo", exception.getMotivo());
		return problem;
	}

	/**
	 * <b>Un tipo propio y no el de transicion invalida.</b> Los dos son 409, pero este manda a la
	 * pantalla a otra parte: no hay que refrescar el turno, hay una atencion que resolver primero.
	 */
	@ExceptionHandler(TurnoConAtencionException.class)
	public ProblemDetail handleTurnoConAtencion(TurnoConAtencionException exception) {
		log.debug("Turno con atencion registrada: turnoId={}", exception.getTurnoId());
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT, exception.getMessage());
		problem.setType(TURNO_CON_ATENCION);
		problem.setTitle("El turno ya tiene una atencion registrada");
		return problem;
	}

	/** La atencion del turno ya se cerro: la practica no se cambia. */
	@ExceptionHandler(TurnoConAtencionCerradaException.class)
	public ProblemDetail handleTurnoConAtencionCerrada(TurnoConAtencionCerradaException exception) {
		log.debug("Cambio de practica con atencion cerrada: turnoId={}", exception.getTurnoId());
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
		problem.setType(TURNO_CON_ATENCION_CERRADA);
		problem.setTitle("La practica del turno ya no se puede cambiar");
		return problem;
	}

	/**
	 * La cantidad confirmada de una operacion de serie ya no es la real. <b>{@code conflict} y no
	 * {@code concurrent-modification}</b> (DP-21): no hay una version vieja que recargar, hay una
	 * previsualizacion que repetir y una decision que volver a tomar.
	 *
	 * <p>Lleva {@code afectados} y {@code confirmados} para que la pantalla pueda decir "ahora son 3,
	 * no 2" sin leer prosa.
	 */
	@ExceptionHandler(CantidadConfirmadaDesactualizadaException.class)
	public ProblemDetail handleCantidadConfirmadaDesactualizada(
			CantidadConfirmadaDesactualizadaException exception) {
		log.debug("Confirmacion de serie desactualizada: serieId={} afectados={} confirmados={}",
				exception.getSerieId(), exception.getAfectados(), exception.getConfirmados());
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
				"La serie cambio desde la previsualizacion: el alcance ahora afecta "
						+ exception.getAfectados() + " turnos y se confirmaron "
						+ exception.getConfirmados() + ". Vuelva a previsualizar antes de confirmar.");
		problem.setType(CONFLICT);
		problem.setTitle("La serie cambio desde la previsualizacion");
		problem.setProperty("afectados", exception.getAfectados());
		problem.setProperty("confirmados", exception.getConfirmados());
		return problem;
	}

	// =================================================================================
	// Recepcion — M13, AKINE E-4
	// =================================================================================

	@ExceptionHandler(RecepcionNotAccessibleException.class)
	public ProblemDetail handleRecepcionNoAccesible(RecepcionNotAccessibleException exception) {
		log.debug("Turno sin recepcion: turnoId={}", exception.getTurnoId());
		return noEncontrado("El turno no tiene recepcion: nadie registro la llegada.");
	}

	@ExceptionHandler(TransicionDeRecepcionNoPermitidaException.class)
	public ProblemDetail handleTransicionDeRecepcion(TransicionDeRecepcionNoPermitidaException exception) {
		log.debug("Transicion de recepcion no permitida: turnoId={} motivo={}",
				exception.getTurnoId(), exception.getMotivo());
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT, exception.getMessage());
		problem.setType(RECEPCION_TRANSICION_NO_PERMITIDA);
		problem.setTitle("La recepcion no admite esa operacion");
		problem.setProperty("motivo", exception.getMotivo());
		return problem;
	}

	@ExceptionHandler(CobroPrevioPendienteException.class)
	public ProblemDetail handleCobroPrevioPendiente(CobroPrevioPendienteException exception) {
		log.debug("Cobro previo pendiente: turnoId={}", exception.getTurnoId());
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT, exception.getMessage());
		problem.setType(ProblemType.COBRO_PREVIO_PENDIENTE.uri());
		problem.setTitle("Falta cobrar antes de pasar a la sala de espera");
		if (exception.getImporteSugerido() != null) {
			problem.setProperty("importeSugerido", exception.getImporteSugerido());
			problem.setProperty("moneda", exception.getMoneda());
		}
		return problem;
	}

	@ExceptionHandler(PersonaSinPerfilPacienteException.class)
	public ProblemDetail handlePersonaSinPerfil(PersonaSinPerfilPacienteException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT, exception.getMessage());
		problem.setType(PERSONA_SIN_PERFIL_PACIENTE);
		problem.setTitle("La persona no es paciente");
		return problem;
	}

	/**
	 * Reuso de una clave de idempotencia con un pedido distinto.
	 *
	 * <p>Reusa el tipo transversal {@code idempotency-key-conflict} que ya existia desde 01.01: es
	 * la misma situacion de protocolo y publicar un segundo tipo para ella obligaria al cliente a
	 * manejar dos codigos para un mismo caso.
	 */
	@ExceptionHandler(IdempotencyKeyConflictException.class)
	public ProblemDetail handleIdempotencyConflict(IdempotencyKeyConflictException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT, exception.getMessage());
		problem.setType(IDEMPOTENCY_KEY_CONFLICT);
		problem.setTitle("La clave de idempotencia se reuso con otro pedido");
		return problem;
	}

	// =================================================================================
	// Flujo unico de turnos
	// =================================================================================

	/** Lleva los dos numeros: "el plan tiene unicamente 3 sesiones pendientes" (TURNO - Tecnico §70). */
	@ExceptionHandler(PlanSinSesionesException.class)
	public ProblemDetail handlePlanSinSesiones(PlanSinSesionesException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
		problem.setType(PLAN_SIN_SESIONES);
		problem.setTitle("El plan no tiene sesiones disponibles");
		problem.setProperty("pendientes", exception.getPendientes());
		problem.setProperty("pedidas", exception.getPedidas());
		return problem;
	}

	@ExceptionHandler(ContextoClinicoInvalidoException.class)
	public ProblemDetail handleContextoClinicoInvalido(ContextoClinicoInvalidoException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
		problem.setType(CONTEXTO_CLINICO_INVALIDO);
		problem.setTitle("El caso o el plan no sirven para este turno");
		return problem;
	}

	@ExceptionHandler(EspacioNoElegibleException.class)
	public ProblemDetail handleEspacioNoElegible(EspacioNoElegibleException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
		problem.setType(ESPACIO_NO_ELEGIBLE);
		problem.setTitle("Ese box no se puede usar");
		problem.setProperty("espacioId", exception.getEspacioId());
		return problem;
	}

	@ExceptionHandler(EntradaDeEsperaNotAccessibleException.class)
	public ProblemDetail handleEntradaDeEsperaNoAccesible(EntradaDeEsperaNotAccessibleException exception) {
		return noEncontrado("La entrada de la lista de espera no existe.");
	}

	@ExceptionHandler(EntradaDeEsperaCerradaException.class)
	public ProblemDetail handleEntradaDeEsperaCerrada(EntradaDeEsperaCerradaException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
		problem.setType(LISTA_DE_ESPERA_CERRADA);
		problem.setTitle("La entrada ya se resolvio");
		return problem;
	}

	// =================================================================================
	// Series de turnos — AKINE E-3
	// =================================================================================

	@ExceptionHandler(SerieNotAccessibleException.class)
	public ProblemDetail handleSerieNoAccesible(SerieNotAccessibleException exception) {
		log.debug("Serie de turnos no accesible: serieId={}", exception.getSerieId());
		return noEncontrado("La serie de turnos no existe.");
	}

	/**
	 * Una ocurrencia sin lugar: el problema de la CAUSA, con {@code ocurrenciaInicio} agregado.
	 *
	 * <p>No se publica un tipo nuevo: para la pantalla la accion es la misma que en una reserva
	 * suelta —recargar, ofrecer otro horario, elegir otro profesional—, con una fecha mas para
	 * mostrar. Reusar los handlers de arriba garantiza que el cuerpo sea identico al de la reserva.
	 */
	@ExceptionHandler(OcurrenciaSinLugarException.class)
	public ProblemDetail handleOcurrenciaSinLugar(OcurrenciaSinLugarException exception) {
		ProblemDetail problem = switch (exception.getCausa()) {
			case SlotNoDisponibleException causa -> handleSlotNoDisponible(causa);
			case SlotCompletoException causa -> handleSlotCompleto(causa);
			case RecursoOcupadoException causa -> handleRecursoOcupado(causa);
			case OfertaNoAgendableException causa -> handleOfertaNoAgendable(causa);
			default -> throw new IllegalStateException(
					"Causa no prevista para una ocurrencia sin lugar", exception.getCausa());
		};
		// La ocurrencia en hora de la sede y la causa con el mismo texto que en una reserva suelta.
		problem.setDetail(exception.detalleCon(problem.getDetail()));
		problem.setProperty("ocurrenciaInicio", exception.getOcurrenciaInicio().toString());
		return problem;
	}

	private static ProblemDetail noEncontrado(String detalle) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, detalle);
		problem.setType(NOT_FOUND);
		problem.setTitle("Recurso no encontrado");
		return problem;
	}
}
