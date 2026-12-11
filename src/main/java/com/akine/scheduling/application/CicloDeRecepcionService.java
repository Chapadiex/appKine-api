package com.akine.scheduling.application;

import java.util.Objects;
import java.util.Map;
import com.akine.scheduling.domain.RecepcionEvento;
import com.akine.platform.spi.identity.AccountIdentityDirectory;
import com.akine.platform.spi.identity.AccountIdentity;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ConsultorioSnapshot;
import com.akine.organization.spi.PermissionDecision;
import com.akine.person.spi.CoberturaAplicable;
import com.akine.person.spi.CoberturasAplicablesDirectory;
import com.akine.person.spi.ElegibilidadAdministrativaDirectory;
import com.akine.person.spi.VeredictoDeElegibilidad;
import com.akine.scheduling.domain.EstadoRecepcion;
import com.akine.scheduling.domain.ModalidadRecepcion;
import com.akine.scheduling.domain.PermissionCodes;
import com.akine.scheduling.domain.Recepcion;
import com.akine.scheduling.domain.TipoEventoRecepcion;
import com.akine.scheduling.domain.Turno;
import com.akine.scheduling.domain.exception.ConsultorioNoAccesibleException;
import com.akine.scheduling.domain.exception.RecepcionNotAccessibleException;
import com.akine.scheduling.domain.exception.CobroPrevioPendienteException;
import com.akine.scheduling.domain.exception.TransicionDeRecepcionNoPermitidaException;
import com.akine.scheduling.domain.exception.TransicionDeTurnoNoPermitidaException;
import com.akine.scheduling.domain.exception.TurnoNotAccessibleException;
import com.akine.scheduling.domain.port.SchedulingRepositoryPorts.BloqueoDeTurnoPort;
import com.akine.scheduling.domain.port.SchedulingRepositoryPorts.RecepcionEventoRepositoryPort;
import com.akine.scheduling.domain.port.SchedulingRepositoryPorts.TurnoRepositoryPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

/**
 * La maquina de estados de la Recepcion (M13, AKINE E-4, DP-16).
 *
 * <p>Llegada, validacion administrativa, camino Particular, espera, llamado y anulacion. El diseno
 * completo esta en {@code docs/diseno/AKINE-E-4-recepcion.md}; aca van las tres reglas que no se
 * pueden perder de vista:
 *
 * <ol>
 *   <li><b>Ninguna transicion prueba que la prestacion ocurrio</b> (DP-05). La Sesion se abre desde
 *       el turno, con o sin recepcion; al abrirse avisa por {@link #alIniciarAtencion}, que
 *       registra la llegada si faltaba y cierra la recepcion en {@code PASO_A_ATENCION}.</li>
 *   <li><b>La elegibilidad no prueba ni impide la atencion.</b> Lo que no cumple termina en
 *       {@code OBSERVADA}, nunca en un 4xx: que falte la orden es el caso mas frecuente del
 *       mostrador, no una excepcion.</li>
 *   <li><b>La hora la pone el servidor</b> en todas las transiciones (RN-M13-001).</li>
 * </ol>
 *
 * <p>Todas las mutaciones exigen {@code turno:manage} en la sede y las lecturas {@code turno:read}:
 * la matriz §32 no tiene fila de recepcion y la mas cercana —gestionar turnos— tiene exactamente
 * los actores de M13 (administrativo y profesional).
 */
@Service
public class CicloDeRecepcionService {

	private static final Logger log = LoggerFactory.getLogger(CicloDeRecepcionService.class);

	/** Motivos de observacion que calcula el servidor. Viajan al principio del texto. */
	static final String OFERTA_SIN_PRACTICA = "OFERTA_SIN_PRACTICA";
	static final String SIN_COBERTURA_APLICABLE = "SIN_COBERTURA_APLICABLE";
	static final String COBERTURA_NO_APLICABLE = "COBERTURA_NO_APLICABLE";
	static final String DOCUMENTACION_INCOMPLETA = "DOCUMENTACION_INCOMPLETA";
	/** Motivo del evento de espera cuando la oferta exige prepago y no hay anticipo (E-6). */
	static final String PREPAGO_PENDIENTE = "PREPAGO_PENDIENTE";
	/** Motivo del evento de espera cuando se paso sin el cobro obligatorio, por excepcion. */
	static final String SIN_COBRO_AUTORIZADO = "SIN_COBRO_AUTORIZADO";
	/** Motivo de la llegada implicita que se resuelve como Particular: no hay cobertura que aplique. */
	static final String MOTIVO_PARTICULAR_AL_INICIAR = "Llegada registrada al iniciar la atencion: "
			+ "el turno no tenia cobertura y la persona no tiene ninguna que aplique";
	/**
	 * Quien puede pasar a alguien sin el cobro obligatorio: el que administra la sede. La matriz
	 * no tiene fila propia; criterio provisorio, a confirmar.
	 */
	static final String PERMISO_DE_EXCEPCION = "consultorio:manage";

	private final TurnoRepositoryPort turnos;
	private final AccountIdentityDirectory identidades;
	private final BloqueoDeTurnoPort bloqueos;
	private final RegistroDeRecepcion registro;
	private final RecepcionEventoRepositoryPort eventos;
	private final ConsultorioDirectory consultorios;
	private final SoporteEnAgenda soporte;
	private final CoberturasAplicablesDirectory coberturas;
	private final ElegibilidadAdministrativaDirectory elegibilidad;
	private final PrepagoDeRecepcion prepago;

	@SuppressWarnings("checkstyle:ParameterNumber")
	public CicloDeRecepcionService(
			TurnoRepositoryPort turnos,
			BloqueoDeTurnoPort bloqueos,
			RegistroDeRecepcion registro,
			RecepcionEventoRepositoryPort eventos,
			ConsultorioDirectory consultorios,
			SoporteEnAgenda soporte,
			CoberturasAplicablesDirectory coberturas,
			ElegibilidadAdministrativaDirectory elegibilidad,
			PrepagoDeRecepcion prepago,
			AccountIdentityDirectory identidades) {

		this.identidades = identidades;
		this.turnos = turnos;
		this.bloqueos = bloqueos;
		this.registro = registro;
		this.eventos = eventos;
		this.consultorios = consultorios;
		this.soporte = soporte;
		this.coberturas = coberturas;
		this.elegibilidad = elegibilidad;
		this.prepago = prepago;
	}

	/** Lo que devuelve el check-in: la recepcion, si se creo ahora, y el turno tal como quedo. */
	public record ResultadoDeLlegada(RecepcionView recepcion, boolean creada, TurnoView turno) {
	}

	// =================================================================================
	// Llegada — RF-M13-002
	// =================================================================================

	/**
	 * Registra que la persona llego al turno. <b>Idempotente</b>: con una recepcion vigente la
	 * devuelve sin mover la hora ni registrar un evento.
	 *
	 * <p><b>Concurrencia.</b> {@code READ_COMMITTED} y el turno tomado con {@code FOR UPDATE}: dos
	 * check-in simultaneos se serializan sobre la fila del turno y el segundo encuentra la
	 * recepcion del primero —200, no un 409 por duplicado—. Y cuando crea la recepcion fuerza la
	 * version del turno, para que una cancelacion concurrente que leyo el turno antes pierda su
	 * {@code UPDATE ... WHERE version = ?} en vez de dejar un turno cancelado con alguien en la
	 * sala. Ver el §8 del diseno.
	 *
	 * @throws TurnoNotAccessibleException           el turno no existe en esa sede (404)
	 * @throws TransicionDeTurnoNoPermitidaException el turno esta cancelado o ausente (409)
	 */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public ResultadoDeLlegada registrarLlegada(OperatingActor actor, long consultorioId, long turnoId) {
		long organizationId = exigirContexto(actor);
		exigirSede(organizationId, consultorioId);
		PermissionDecision gestion = exigirGestion(actor, organizationId, consultorioId);

		Turno turno = bloqueos.bloquear(organizationId, consultorioId, turnoId)
				.orElseThrow(() -> new TurnoNotAccessibleException(turnoId));
		soporte.exigirPropio(gestion, actor, organizationId, turno.getProfesionalMembershipId());

		Optional<Recepcion> vigente = registro.vigente(organizationId, turnoId);
		// PASO_A_ATENCION tambien: la persona ya llego —la atencion lo registro— y marcarla de nuevo
		// en el mostrador no es una llegada nueva.
		if (vigente.isPresent() && vigente.get().getEstado().sigueEnCurso()) {
			return new ResultadoDeLlegada(
					vista(organizationId, consultorioId, turno, vigente.get()), false, TurnoView.de(turno));
		}
		// U-21: la persona ya vino y se fue. La llegada consta y la recepcion es terminal; abrir
		// otra sobre el mismo turno chocaria contra uk_recepcion_turno_vigente, y "volvio" no es
		// una llegada nueva a esta reserva. La Sesion se puede abrir igual (DP-05).
		if (vigente.isPresent() && vigente.get().getEstado() == EstadoRecepcion.RETIRADO) {
			throw new TransicionDeRecepcionNoPermitidaException(turnoId,
					"la persona se retiro sin ser atendida y esa recepcion es terminal");
		}
		// Una vigente CERRADA solo existe sobre un turno cancelado, y eso lo rechaza esto mismo.
		turno.exigirAdmiteLlegada();

		Instant ahora = Instant.now();
		bloqueos.forzarVersion(turno);
		Recepcion creada = registro.registrar(
				Recepcion.llegada(turno, ahora, actor.accountId()),
				TipoEventoRecepcion.LLEGADA, null, null, actor.accountId(), ahora);

		log.info("Llegada registrada: turnoId={} recepcionId={} consultorioId={}",
				turnoId, creada.getId(), consultorioId);
		return new ResultadoDeLlegada(
				vista(organizationId, consultorioId, turno, creada), true, TurnoView.de(turno));
	}

	// =================================================================================
	// Validacion administrativa — RF-M13-003 y RF-M13-004
	// =================================================================================

	/**
	 * Valida cobertura y documentacion: VALIDADA si hay cobertura aplicable y elegible, OBSERVADA
	 * con el detalle en cualquier otro caso. Ver el §3 del diseno.
	 *
	 * <p><b>No consume nada</b> (RN-M17-001) ni persiste fuera de la recepcion. El dia que se
	 * evalua es el del turno en la zona de la sede: la cobertura tiene que aplicar el dia de la
	 * prestacion.
	 *
	 * @param coberturaId cobertura que elige el operador; {@code null} usa la primera aplicable
	 *                    (la principal va primero)
	 */
	@Transactional
	public RecepcionView validar(
			OperatingActor actor, long consultorioId, long turnoId, Long coberturaId,
			long expectedVersion) {

		long organizationId = exigirContexto(actor);
		ConsultorioSnapshot sede = exigirSede(organizationId, consultorioId);
		PermissionDecision gestion = exigirGestion(actor, organizationId, consultorioId);
		Turno turno = exigirTurno(organizationId, consultorioId, turnoId);
		soporte.exigirPropio(gestion, actor, organizationId, turno.getProfesionalMembershipId());
		Recepcion recepcion = exigirRevisable(organizationId, turnoId);
		exigirVersion(recepcion, expectedVersion);

		Instant ahora = Instant.now();
		EstadoRecepcion anterior = recepcion.getEstado();
		// Sin eleccion del operador vale la del turno (AKINE-05.02); sin ninguna, la primera que aplique.
		Long elegida = coberturaId != null ? coberturaId : turno.getCoberturaId();
		String motivo = aplicarValidacion(organizationId, sede, turno, recepcion, elegida,
				false, actor.accountId(), ahora);

		Recepcion validada = registro.registrar(recepcion, TipoEventoRecepcion.VALIDACION,
				anterior, motivo, actor.accountId(), ahora);
		log.info("Recepcion validada: turnoId={} estado={}", turnoId, validada.getEstado());
		return vista(organizationId, consultorioId, turno, validada);
	}

	/**
	 * Aplica la transicion de validacion y devuelve el motivo que va al evento.
	 *
	 * @param sinCoberturaEsParticular la llegada implicita de un turno reservado sin cobertura:
	 *                                 si la persona no tiene ninguna que aplique, se atiende como
	 *                                 Particular en vez de quedar observada
	 */
	private String aplicarValidacion(
			long organizationId, ConsultorioSnapshot sede, Turno turno, Recepcion recepcion,
			Long coberturaElegida, boolean sinCoberturaEsParticular, long cuentaId, Instant ahora) {

		long consultorioId = sede.id();
		Optional<Long> practica = Optional.ofNullable(turno.getPracticaId());
		if (practica.isEmpty()) {
			String observacion = OFERTA_SIN_PRACTICA + ": el turno no tiene practica, "
					+ "asi que no hay convenio contra el cual validar la cobertura.";
			recepcion.observar(observacion, null, null, null, cuentaId, ahora);
			return observacion;
		}
		long practicaId = practica.get();
		LocalDate dia = turno.getInicio().atZone(ZoneId.of(sede.timezone())).toLocalDate();

		List<CoberturaAplicable> aplicables = coberturas.aplicables(
				organizationId, consultorioId, turno.getPersonaId(), practicaId, turno.getOfertaId(),
				dia);
		if (aplicables.isEmpty()) {
			if (sinCoberturaEsParticular) {
				recepcion.atenderComoParticular(MOTIVO_PARTICULAR_AL_INICIAR, cuentaId, ahora);
				return MOTIVO_PARTICULAR_AL_INICIAR;
			}
			String observacion = SIN_COBERTURA_APLICABLE + ": la persona no tiene ninguna "
					+ "cobertura que aplique a esta practica el " + dia + ".";
			recepcion.observar(observacion, practicaId, null, null, cuentaId, ahora);
			return observacion;
		}

		Optional<CoberturaAplicable> elegida = coberturaElegida == null
				? Optional.of(aplicables.get(0))
				: aplicables.stream().filter(c -> c.coberturaId() == coberturaElegida).findFirst();
		if (elegida.isEmpty()) {
			String observacion = COBERTURA_NO_APLICABLE + ": la cobertura " + coberturaElegida
					+ " no aplica a esta practica el " + dia + ".";
			recepcion.observar(observacion, practicaId, coberturaElegida, null, cuentaId, ahora);
			return observacion;
		}

		long coberturaId = elegida.get().coberturaId();
		VeredictoDeElegibilidad veredicto = elegibilidad.evaluar(
				organizationId, consultorioId, turno.getPersonaId(), coberturaId, practicaId, dia);
		if (veredicto.elegible()) {
			recepcion.validarConCobertura(practicaId, coberturaId, veredicto.convenioId(), cuentaId, ahora);
			return null;
		}
		String observacion = DOCUMENTACION_INCOMPLETA + ": "
				+ (veredicto.faltantes().isEmpty()
						? String.valueOf(veredicto.motivo())
						: String.join(" | ", veredicto.faltantes()));
		recepcion.observar(observacion, practicaId, coberturaId, veredicto.convenioId(), cuentaId, ahora);
		return observacion;
	}

	// =================================================================================
	// Particular — RF-M13-005, RN-M13-004
	// =================================================================================

	/**
	 * Decision explicita del operador de atender como Particular, con motivo. No toca la
	 * cobertura maestra del paciente (RN-M13-004) y no bloquea la atencion.
	 */
	@Transactional
	public RecepcionView atenderComoParticular(
			OperatingActor actor, long consultorioId, long turnoId, String motivo,
			long expectedVersion) {

		return transicionar(actor, consultorioId, turnoId, expectedVersion,
				TipoEventoRecepcion.PARTICULAR, (prepagoActual) -> motivo,
				(recepcion, ahora) -> recepcion.atenderComoParticular(motivo, actor.accountId(), ahora));
	}

	// =================================================================================
	// Espera, llamado y anulacion
	// =================================================================================

	/**
	 * Pasa a espera. <b>Un prepago pendiente no lo impide</b> (AKINE E-6, DP-06): la politica de
	 * prepago de la oferta alerta, nunca condiciona la atencion. Lo que hace es dejarlo escrito en
	 * el evento de la transicion —motivo {@code PREPAGO_PENDIENTE}—, para que conste que la persona
	 * paso a la sala sin el anticipo que el centro exige.
	 */
	@Transactional
	public RecepcionView pasarAEspera(
			OperatingActor actor, long consultorioId, long turnoId, long expectedVersion) {
		return pasarAEspera(actor, consultorioId, turnoId, expectedVersion, null);
	}

	/**
	 * Pasa a espera. Lo que hace un cobro previo pendiente depende del centro (RQ-REC-04):
	 * con {@code AVISO} no lo impide y queda escrito en el evento ({@code PREPAGO_PENDIENTE});
	 * con {@code OBLIGATORIO} es 409 {@code cobro-previo-pendiente}, salvo que venga
	 * {@code motivoSinCobro} y el actor tenga {@code consultorio:manage}: pasa igual y la
	 * excepcion queda en el evento ({@code SIN_COBRO_AUTORIZADO}).
	 *
	 * <p>Abrir la Sesion no depende de la sala de espera (DP-05): el bloqueo es del mostrador.
	 *
	 * @throws CobroPrevioPendienteException el centro exige el cobro y no se pidio excepcion (409)
	 */
	@Transactional
	public RecepcionView pasarAEspera(
			OperatingActor actor, long consultorioId, long turnoId, long expectedVersion,
			String motivoSinCobro) {

		return transicionar(actor, consultorioId, turnoId, expectedVersion,
				TipoEventoRecepcion.ESPERA,
				prepagoActual -> motivoDeEspera(actor, consultorioId, turnoId, prepagoActual, motivoSinCobro),
				(recepcion, ahora) -> recepcion.pasarAEspera(ahora));
	}

	private String motivoDeEspera(
			OperatingActor actor, long consultorioId, long turnoId, PrepagoView prepagoActual,
			String motivoSinCobro) {

		if (!prepagoActual.pendiente()) {
			return null;
		}
		if (!prepagoActual.obligatorio()) {
			return PREPAGO_PENDIENTE + ": el centro cobra antes de atender y no se registro ningun "
					+ "anticipo para este turno";
		}
		if (motivoSinCobro == null || motivoSinCobro.isBlank()) {
			throw new CobroPrevioPendienteException(
					turnoId, prepagoActual.importeSugerido(), prepagoActual.moneda());
		}
		soporte.exigir(actor, PERMISO_DE_EXCEPCION, exigirContexto(actor), consultorioId);
		return SIN_COBRO_AUTORIZADO + ": " + motivoSinCobro.strip();
	}

	/** Llamar no abre la Sesion: son dos actos de dos personas (DP-05). */
	@Transactional
	public RecepcionView llamar(
			OperatingActor actor, long consultorioId, long turnoId, long expectedVersion) {

		return transicionar(actor, consultorioId, turnoId, expectedVersion,
				TipoEventoRecepcion.LLAMADO, prepagoActual -> null,
				(recepcion, ahora) -> recepcion.llamar(actor.accountId(), ahora));
	}

	/**
	 * Anula un check-in hecho por error. <b>No es idempotente</b>: sin recepcion abierta es 409,
	 * porque entre dos clicks el turno pudo cambiar y un 200 en silencio le haria creer al
	 * operador que revirtio algo.
	 *
	 * @param expectedVersion {@code null} solo desde el endpoint deprecado de 05.04, que no la pedia
	 */
	@Transactional
	public RecepcionView anular(
			OperatingActor actor, long consultorioId, long turnoId, String motivo,
			Long expectedVersion) {

		return transicionar(actor, consultorioId, turnoId, expectedVersion,
				TipoEventoRecepcion.ANULACION, prepagoActual -> motivo,
				(recepcion, ahora) -> recepcion.anular(motivo, actor.accountId(), ahora));
	}

	/**
	 * La persona se retiro sin ser atendida (U-21, DP-43): desde {@code LLEGO} o {@code EN_ESPERA},
	 * con motivo obligatorio. <b>No toca el turno</b> (Recepcion ≠ Turno ≠ Sesion): sigue
	 * {@code RESERVADO} o {@code CONFIRMADO}, y desde ahora no se puede marcar ausente ni
	 * reprogramar, porque la llegada consta. Queda en el historial y en la auditoria
	 * ({@code RECEPCION_RETIRO}), como toda transicion.
	 */
	@Transactional
	public RecepcionView retirar(
			OperatingActor actor, long consultorioId, long turnoId, String motivo,
			long expectedVersion) {

		return transicionar(actor, consultorioId, turnoId, expectedVersion,
				TipoEventoRecepcion.RETIRO, prepagoActual -> motivo,
				(recepcion, ahora) -> recepcion.retirar(motivo, actor.accountId(), ahora));
	}

	/**
	 * El {@code DELETE /turnos/{id}/llegada} de 05.04, deprecado: anula la recepcion abierta sin
	 * control de version —aquel endpoint no la pedia— y devuelve el turno, que no cambia.
	 */
	@Transactional
	public TurnoView deshacerLlegadaDeprecada(OperatingActor actor, long consultorioId, long turnoId) {
		anular(actor, consultorioId, turnoId,
				"Check-in deshecho desde el endpoint deprecado de 05.04", null);
		return TurnoView.de(exigirTurno(exigirContexto(actor), consultorioId, turnoId));
	}

	// =================================================================================
	// Inicio de la atencion — la Sesion registra la llegada (contrato 0.240.0)
	// =================================================================================

	/**
	 * La persona paso a la atencion del turno: lo llama {@code SesionService.iniciar}, por
	 * {@code scheduling.spi.RecepcionAlIniciarAtencion}, dentro de su transaccion.
	 *
	 * <ul>
	 *   <li><b>Sin recepcion</b> (o con la unica anulada): registra la llegada implicita
	 *       ({@code AL_INICIAR_ATENCION}, a la hora del inicio) y resuelve la cobertura como lo
	 *       haria "Validar": con la del turno, o sin ella la primera que aplique. Vigente y elegible
	 *       queda {@code COBERTURA}; vencida, no aplicable o con documentacion incompleta queda sin
	 *       modalidad y con la observacion, <b>pendiente de validar</b> en el mostrador. Un turno
	 *       reservado sin cobertura, para alguien sin ninguna que aplique, queda Particular.</li>
	 *   <li><b>Con recepcion abierta</b> —{@code LLEGO}, {@code VALIDADA}, {@code OBSERVADA},
	 *       {@code EN_ESPERA} o {@code LLAMADA}—: pasa a {@code PASO_A_ATENCION} tal como esta.</li>
	 *   <li><b>Terminada</b> ({@code PASO_A_ATENCION}, {@code RETIRADO}, {@code CERRADA}) o turno
	 *       que no admite llegada (ausente): no toca nada. Por eso es idempotente.</li>
	 * </ul>
	 *
	 * <p>No exige permisos: los exigio quien inicia ({@code sesion:register}). Toma el turno
	 * {@code FOR UPDATE}, como el check-in, asi que una llegada en el mostrador simultanea se
	 * serializa contra esto y no choca contra {@code uk_recepcion_turno_vigente}.
	 *
	 * @return el cobro previo del turno tal como quedo, o vacio si el turno no existe en la sede
	 */
	@Transactional
	public Optional<PrepagoView> alIniciarAtencion(
			long organizationId, long consultorioId, long turnoId, long cuentaId) {

		Optional<Turno> bloqueado = bloqueos.bloquear(organizationId, consultorioId, turnoId);
		if (bloqueado.isEmpty()) {
			return Optional.empty();
		}
		Turno turno = bloqueado.get();
		Instant ahora = Instant.now();
		Optional<Recepcion> vigente = registro.vigente(organizationId, turnoId);

		Recepcion recepcion = vigente.orElse(null);
		if (recepcion == null && turno.getEstado().admiteLlegada()) {
			recepcion = llegadaImplicita(organizationId, consultorioId, turno, cuentaId, ahora);
		}
		if (recepcion != null && recepcion.estaAbierta()) {
			EstadoRecepcion anterior = recepcion.getEstado();
			recepcion.pasarAAtencion(cuentaId, ahora);
			recepcion = registro.registrar(recepcion, TipoEventoRecepcion.INICIO_DE_ATENCION,
					anterior, null, cuentaId, ahora);
			log.info("Recepcion paso a la atencion: turnoId={} recepcionId={} desde={}",
					turnoId, recepcion.getId(), anterior);
		}
		return Optional.of(prepagoDe(organizationId, consultorioId, turno, recepcion));
	}

	/** Con o sin recepcion: un turno ausente sin recepcion tambien tiene su cobro previo. */
	private PrepagoView prepagoDe(long organizationId, long consultorioId, Turno turno, Recepcion recepcion) {
		return prepago.de(organizationId, consultorioId, List.of(turno),
				recepcion == null ? Map.of() : Map.of(turno.getId(), recepcion)).get(turno.getId());
	}

	/** El cobro previo del turno, sin escribir nada: los avisos de un inicio idempotente. */
	@Transactional(readOnly = true)
	public Optional<PrepagoView> prepagoAlAtender(long organizationId, long consultorioId, long turnoId) {
		return turnos.findByIdInScope(organizationId, consultorioId, turnoId)
				.map(turno -> prepagoDe(organizationId, consultorioId, turno,
						registro.vigente(organizationId, turnoId).orElse(null)));
	}

	private Recepcion llegadaImplicita(
			long organizationId, long consultorioId, Turno turno, long cuentaId, Instant ahora) {

		bloqueos.forzarVersion(turno);
		Recepcion creada = registro.registrar(
				Recepcion.llegadaAlIniciarAtencion(turno, ahora, cuentaId),
				TipoEventoRecepcion.LLEGADA_AL_INICIAR, null, null, cuentaId, ahora);
		EstadoRecepcion anterior = creada.getEstado();
		String motivo = aplicarValidacion(organizationId, exigirSede(organizationId, consultorioId),
				turno, creada, turno.getCoberturaId(), turno.getCoberturaId() == null, cuentaId, ahora);
		TipoEventoRecepcion tipo = creada.getModalidad() == ModalidadRecepcion.PARTICULAR
				? TipoEventoRecepcion.PARTICULAR
				: TipoEventoRecepcion.VALIDACION;
		Recepcion validada = registro.registrar(creada, tipo, anterior, motivo, cuentaId, ahora);
		log.info("Llegada implicita al iniciar la atencion: turnoId={} recepcionId={} estado={}",
				turno.getId(), validada.getId(), validada.getEstado());
		return validada;
	}

	// =================================================================================
	// Lectura
	// =================================================================================

	/** La recepcion vigente del turno, abierta o cerrada. */
	@Transactional(readOnly = true)
	public RecepcionView ver(OperatingActor actor, long consultorioId, long turnoId) {
		long organizationId = exigirContexto(actor);
		exigirSede(organizationId, consultorioId);
		exigirLectura(actor, organizationId, consultorioId);
		Turno turno = exigirTurno(organizationId, consultorioId, turnoId);
		return registro.vigente(organizationId, turnoId)
				.map(recepcion -> vista(organizationId, consultorioId, turno, recepcion))
				.orElseThrow(() -> new RecepcionNotAccessibleException(turnoId));
	}

	/**
	 * Todas las transiciones de todas las recepciones del turno, anuladas incluidas. Se exige el
	 * turno ANTES de leer: un historial vacio con 200 para un turno ajeno confirmaria que el id no
	 * existe aca.
	 */
	@Transactional(readOnly = true)
	public List<EventoDeRecepcionView> historial(OperatingActor actor, long consultorioId, long turnoId) {
		long organizationId = exigirContexto(actor);
		exigirSede(organizationId, consultorioId);
		exigirLectura(actor, organizationId, consultorioId);
		exigirTurno(organizationId, consultorioId, turnoId);
		List<RecepcionEvento> historial = eventos.historial(organizationId, turnoId);
		Map<Long, AccountIdentity> actores = identidades.identidadesDe(historial.stream()
				.map(RecepcionEvento::getActorCuentaId)
				.filter(Objects::nonNull)
				.distinct()
				.toList());
		return historial.stream()
				.map(evento -> {
					AccountIdentity quien = evento.getActorCuentaId() == null
							? null
							: actores.get(evento.getActorCuentaId());
					return EventoDeRecepcionView.de(evento, quien == null ? null : quien.nombreCompleto());
				})
				.toList();
	}

	// =================================================================================
	// Plantilla de transicion
	// =================================================================================

	@FunctionalInterface
	private interface Transicion {
		void aplicar(Recepcion recepcion, Instant ahora);
	}

	/** El motivo del evento, que puede depender del prepago ANTES de la transicion (E-6). */
	@FunctionalInterface
	private interface MotivoDelEvento {
		String de(PrepagoView prepagoAntes);
	}

	private RecepcionView transicionar(
			OperatingActor actor, long consultorioId, long turnoId, Long expectedVersion,
			TipoEventoRecepcion tipo, MotivoDelEvento motivoDe, Transicion transicion) {

		long organizationId = exigirContexto(actor);
		exigirSede(organizationId, consultorioId);
		PermissionDecision gestion = exigirGestion(actor, organizationId, consultorioId);
		Turno turno = exigirTurno(organizationId, consultorioId, turnoId);
		soporte.exigirPropio(gestion, actor, organizationId, turno.getProfesionalMembershipId());
		// Revisable y no solo abierta: la entidad rechaza en PASO_A_ATENCION todo salvo resolver la
		// cobertura que quedo pendiente.
		Recepcion recepcion = exigirRevisable(organizationId, turnoId);
		if (expectedVersion != null) {
			exigirVersion(recepcion, expectedVersion);
		}

		Instant ahora = Instant.now();
		EstadoRecepcion anterior = recepcion.getEstado();
		String motivo = motivoDe.de(prepago.de(organizationId, consultorioId, turno, recepcion));
		transicion.aplicar(recepcion, ahora);
		Recepcion guardada = registro.registrar(recepcion, tipo, anterior,
				motivo == null || motivo.isBlank() ? null : motivo.strip(), actor.accountId(), ahora);

		log.info("Recepcion {}: turnoId={} {} -> {}", tipo, turnoId, anterior, guardada.getEstado());
		return vista(organizationId, consultorioId, turno, guardada);
	}

	/** La recepcion con su prepago calculado al leer (E-6). */
	private RecepcionView vista(long organizationId, long consultorioId, Turno turno, Recepcion recepcion) {
		return RecepcionView.de(recepcion, prepago.de(organizationId, consultorioId, turno, recepcion));
	}

	// =================================================================================
	// Precondiciones
	// =================================================================================

	private Turno exigirTurno(long organizationId, long consultorioId, long turnoId) {
		return turnos.findByIdInScope(organizationId, consultorioId, turnoId)
				.orElseThrow(() -> new TurnoNotAccessibleException(turnoId));
	}

	/**
	 * Abierta, o que paso a la atencion sin resolver la cobertura: lo que el mostrador todavia puede
	 * validar o resolver como Particular.
	 */
	private Recepcion exigirRevisable(long organizationId, long turnoId) {
		return registro.vigente(organizationId, turnoId)
				.filter(recepcion -> recepcion.estaAbierta() || recepcion.pendienteDeValidar())
				.orElseThrow(() -> new TransicionDeRecepcionNoPermitidaException(turnoId,
						"no hay ninguna recepcion abierta: primero hay que registrar la llegada"));
	}

	/** Se compara ANTES de mutar: el {@code @Version} solo veria la carrera, no la version vieja. */
	private static void exigirVersion(Recepcion recepcion, long expectedVersion) {
		if (recepcion.getVersion() != expectedVersion) {
			throw new OptimisticLockingFailureException(
					"La recepcion del turno " + recepcion.getTurnoId() + " cambio desde que se leyo: "
							+ "version " + expectedVersion + " contra " + recepcion.getVersion());
		}
	}

	/** Falta de contexto es <b>403 y nunca 401</b>: un 401 deja al frontend en bucle de login. */
	private static long exigirContexto(OperatingActor actor) {
		if (actor == null || actor.contextOrganizationId() == null) {
			throw new AccessDeniedException("La recepcion requiere un contexto de trabajo activo");
		}
		return actor.contextOrganizationId();
	}

	private ConsultorioSnapshot exigirSede(long organizationId, long consultorioId) {
		return consultorios.find(organizationId, consultorioId)
				.orElseThrow(() -> new ConsultorioNoAccesibleException(consultorioId));
	}

	private PermissionDecision exigirGestion(OperatingActor actor, long organizationId, long consultorioId) {
		return soporte.exigir(actor, PermissionCodes.TURNO_MANAGE, organizationId, consultorioId);
	}

	private void exigirLectura(OperatingActor actor, long organizationId, long consultorioId) {
		soporte.exigir(actor, PermissionCodes.TURNO_READ, organizationId, consultorioId);
	}
}
