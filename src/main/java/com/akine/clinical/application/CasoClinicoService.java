package com.akine.clinical.application;

import com.akine.clinical.domain.CasoClinico;
import com.akine.clinical.domain.CasoEvento;
import com.akine.clinical.domain.CasoProfesional;
import com.akine.clinical.domain.EstadoCaso;
import com.akine.clinical.domain.HistoriaClinica;
import com.akine.clinical.domain.PermissionCodes;
import com.akine.clinical.domain.RolEnCaso;
import com.akine.clinical.domain.TipoEventoCaso;
import com.akine.clinical.domain.exception.CasoClinicoNotAccessibleException;
import com.akine.clinical.domain.exception.CasoClinicoPosibleDuplicadoException;
import com.akine.clinical.domain.exception.HistoriaClinicaNotAccessibleException;
import com.akine.clinical.domain.exception.OfertaNoVigenteException;
import com.akine.clinical.domain.port.CasoRepositoryPorts.CasoClinicoRepositoryPort;
import com.akine.clinical.domain.port.CasoRepositoryPorts.CasoEventoRepositoryPort;
import com.akine.clinical.domain.port.CasoRepositoryPorts.CasoNumeradorPort;
import com.akine.clinical.domain.port.CasoRepositoryPorts.CasoProfesionalRepositoryPort;
import com.akine.clinical.domain.port.ClinicalRepositoryPorts.HistoriaClinicaRepositoryPort;
import com.akine.clinical.spi.LadoDelCaso;
import com.akine.clinical.spi.RelacionAsistencialProbe;
import com.akine.clinical.spi.ZonaCorporal;
import com.akine.offering.spi.OfertaDirectory;
import com.akine.offering.spi.OfertaSnapshot;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.PermissionGuard;
import com.akine.organization.spi.ZonaDeSede;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import com.akine.platform.spi.transaccion.FilaLockPrevia;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * El Caso Clinico: apertura, edicion, cierre, reapertura y equipo (M10, RF-M10-001..006).
 *
 * <h2>Historia Clinica != Caso != Sesion</h2>
 *
 * <p>Es la regla maestra 1 y este servicio es donde se hace cumplir. El caso cuelga de la
 * historia, que sigue existiendo sin casos; agrupa sesiones, que son de {@code encounter} y que
 * este servicio no toca; y <b>no guarda contador de sesiones</b>, porque un contador cacheado se
 * desincroniza y un numerador no puede.
 *
 * <h2>El correlativo, y el deadlock que no se paga una quinta vez</h2>
 *
 * <p>El numero del caso sale de {@code caso_numerador} con {@code UPDATE ultimo_numero + 1},
 * nunca de un {@code MAX + 1}: dos administrativos abriendo un caso para el mismo paciente al
 * mismo tiempo desde dos sedes se llevarian el mismo numero. La fila del numerador se asegura en
 * una <b>transaccion aparte</b> —{@link CasoNumeradorIniciador}— porque crearla dentro de la que
 * despues la bloquea produce deadlock, y atrapar la excepcion no salva.
 *
 * <p>Y el alta corre en {@code READ_COMMITTED} y no en el {@code REPEATABLE READ} por defecto:
 * InnoDB fija la foto en la primera lectura consistente, que ocurre <b>antes</b> del lock, asi que
 * bajo {@code REPEATABLE READ} el {@code SELECT} posterior al incremento podria leer el valor
 * viejo. Es la regla que 05.02 dejo fijada para toda mutacion que serializa.
 *
 * <h2>Duplicado razonable, no duplicado prohibido</h2>
 *
 * <p>RN-M10-002 admite <b>varios casos activos</b>: una rodilla y un hombro son dos casos
 * legitimos el mismo dia, y por eso no hay ningun unique que lo impida. Un alta que coincide en
 * oferta con un caso activo se detiene con 409 y la lista de candidatos, y se confirma reenviando
 * — el mismo mecanismo del alta de Persona (RN-M07-001), que los usuarios ya conocen. La ventana
 * de carrera existe y <b>no se pretende cerrarla</b>: el resultado correcto no es rechazar, es que
 * los dos entren y alguien los unifique despues.
 *
 * <h2>Todo acceso se audita, incluida la lectura</h2>
 *
 * <p>DP-03 no distingue entre leer y escribir en una historia clinica, y la ficha de un caso lleva
 * diagnostico presuntivo, que es contenido clinico. Las tres lecturas de este servicio dejan
 * evento. Lo que <b>no</b> queda en la auditoria es ese contenido: {@code audit_event} se consulta
 * con {@code auditoria:read}, que no es un permiso clinico, y copiarlo ahi convertiria la
 * auditoria en una via de lectura clinica sin permiso clinico.
 */
@Service
public class CasoClinicoService {

	private static final Logger log = LoggerFactory.getLogger(CasoClinicoService.class);

	private final HistoriaClinicaRepositoryPort historias;
	private final CasoClinicoRepositoryPort casos;
	private final CasoProfesionalRepositoryPort equipos;
	private final CasoEventoRepositoryPort eventos;
	private final CasoNumeradorPort numerador;
	private final CasoNumeradorIniciador numeradorIniciador;
	private final OfertaDirectory ofertas;
	private final PermissionGuard permissionGuard;
	private final RelacionAsistencialProbe relaciones;
	private final AuditTrail auditTrail;
	private final ClinicalSupportAccessAuditor supportAccessAuditor;
	private final TransactionTemplate transaccionReadCommitted;
	private final ConsultorioDirectory consultorios;
	private final Clock clock;
	private final NombresDeProfesionales nombres;

	@Autowired
	@SuppressWarnings("checkstyle:ParameterNumber")
	public CasoClinicoService(
			HistoriaClinicaRepositoryPort historias,
			CasoClinicoRepositoryPort casos,
			CasoProfesionalRepositoryPort equipos,
			CasoEventoRepositoryPort eventos,
			CasoNumeradorPort numerador,
			CasoNumeradorIniciador numeradorIniciador,
			OfertaDirectory ofertas,
			PermissionGuard permissionGuard,
			RelacionAsistencialProbe relaciones,
			AuditTrail auditTrail,
			ClinicalSupportAccessAuditor supportAccessAuditor,
			PlatformTransactionManager transactionManager,
			ConsultorioDirectory consultorios,
			NombresDeProfesionales nombres) {

		this(historias, casos, equipos, eventos, numerador, numeradorIniciador, ofertas,
				permissionGuard, relaciones, auditTrail, supportAccessAuditor, transactionManager,
				consultorios, nombres, Clock.systemUTC());
	}

	/** Con reloj propio: "hoy" es el de la sede, y un test necesita fijar la hora. */
	@SuppressWarnings("checkstyle:ParameterNumber")
	CasoClinicoService(
			HistoriaClinicaRepositoryPort historias,
			CasoClinicoRepositoryPort casos,
			CasoProfesionalRepositoryPort equipos,
			CasoEventoRepositoryPort eventos,
			CasoNumeradorPort numerador,
			CasoNumeradorIniciador numeradorIniciador,
			OfertaDirectory ofertas,
			PermissionGuard permissionGuard,
			RelacionAsistencialProbe relaciones,
			AuditTrail auditTrail,
			ClinicalSupportAccessAuditor supportAccessAuditor,
			PlatformTransactionManager transactionManager,
			ConsultorioDirectory consultorios,
			NombresDeProfesionales nombres,
			Clock clock) {

		this.consultorios = consultorios;
		this.nombres = nombres;
		this.clock = clock;
		this.historias = historias;
		this.casos = casos;
		this.equipos = equipos;
		this.eventos = eventos;
		this.numerador = numerador;
		this.numeradorIniciador = numeradorIniciador;
		this.ofertas = ofertas;
		this.permissionGuard = permissionGuard;
		this.relaciones = relaciones;
		this.auditTrail = auditTrail;
		this.supportAccessAuditor = supportAccessAuditor;
		this.transaccionReadCommitted = FilaLockPrevia.transaccionDeNegocio(
				transactionManager, Isolation.READ_COMMITTED);
	}

	// =================================================================================
	// RF-M10-001 — abrir
	// =================================================================================

	/**
	 * Abre un caso en esa historia, con su correlativo y su equipo inicial.
	 *
	 * <h2>El orden importa y no es negociable</h2>
	 *
	 * <pre>
	 *   1. historia y autorizacion clinica
	 *   2. oferta vigente           &lt;- RN-M10-006
	 *   3. deteccion de duplicado   &lt;- ANTES de pedir un numero
	 *   4. asegurar el numerador    &lt;- en su PROPIA transaccion
	 *   5. incrementar y leer       &lt;- toma el lock de fila y serializa
	 *   6. escribir caso, equipo y evento
	 * </pre>
	 *
	 * <p><b>El paso 3 va antes del 5</b>, que es la regla 4 del Paquete B: si no, cada alta
	 * rechazada por duplicado consume un correlativo que despues nadie usa, y la numeracion del
	 * paciente queda con huecos que parecen casos borrados.
	 *
	 * @throws CasoClinicoPosibleDuplicadoException si ya hay un caso activo de esa oferta y el
	 *                                              llamador no lo confirmo (409, con candidatos)
	 * @throws OfertaNoVigenteException             si la oferta no existe en la sede o vencio (409)
	 */
	public CasoClinicoView abrir(
			OperatingActor actor, CasoClinicoAltaCommand command, String justificacion) {

		long organizationId = organizacionDe(actor);

		// ANTES de abrir la transaccion del alta (FilaLockPrevia).
		asegurarNumeradorDeCasos(organizationId, command.historiaClinicaId());

		return transaccionReadCommitted.execute(estado -> abrirEnTransaccion(
				actor, command, justificacion, organizationId));
	}

	private CasoClinicoView abrirEnTransaccion(
			OperatingActor actor, CasoClinicoAltaCommand command, String justificacion,
			long organizationId) {

		HistoriaClinica historia = exigirHistoria(organizationId, command.historiaClinicaId());

		AccesoClinico acceso = AutorizacionClinica.exigir(permissionGuard, relaciones, supportAccessAuditor, actor,
				PermissionCodes.HC_WRITE, historia.getPersonaId(), justificacion,
				"Abrir caso clinico");

		long consultorioId = actor.consultorioId();
		exigirOfertaVigente(organizationId, consultorioId, command.ofertaId());

		if (!command.confirmaPosibleDuplicado()) {
			List<Long> candidatos = casos
					.buscarActivosPorOferta(organizationId, historia.getId(), command.ofertaId())
					.stream()
					.map(CasoClinico::getId)
					.toList();
			if (!candidatos.isEmpty()) {
				log.debug("Alta de caso detenida por posible duplicado: candidatos={}",
						candidatos.size());
				throw new CasoClinicoPosibleDuplicadoException(candidatos);
			}
		}

		// PASOS 4 y 5. La fila se asegura AFUERA; el incremento toma el lock y serializa.
		numerador.incrementar(organizationId, historia.getId());
		int numero = numerador.leerUltimo(organizationId, historia.getId());

		Instant ahora = Instant.now();
		CasoClinico nuevo = new CasoClinico(
				organizationId,
				historia.getId(),
				numero,
				command.ofertaId(),
				consultorioId,
				command.diagnosticoPresuntivo(),
				command.objetivoTerapeutico(),
				ahora,
				actor.accountId());
		if (command.zona() != null || command.lateralidad() != null) {
			nuevo.ubicar(command.zona(), command.lateralidad());
		}
		CasoClinico caso = casos.save(nuevo);

		List<CasoProfesional> equipo = incorporar(caso, command.equipo(), ahora);
		asentar(caso, TipoEventoCaso.APERTURA, null, EstadoCaso.ACTIVO, null,
				"Caso abierto con " + equipo.size() + " profesional(es)", ahora, actor);

		auditar(AuditEvents.CASO_CLINICO_OPENED, caso.getId(), actor, acceso, null, "ACTIVO",
				Map.of("historiaClinicaId", String.valueOf(historia.getId()),
						"numeroCaso", String.valueOf(numero),
						"ofertaId", String.valueOf(command.ofertaId()),
						"confirmoPosibleDuplicado",
						String.valueOf(command.confirmaPosibleDuplicado())),
				ahora);
		registrarSoporte(acceso, actor, caso, "Abrir caso clinico", ahora);

		log.info("Caso clinico abierto: casoId={} historiaClinicaId={} numeroCaso={}",
				caso.getId(), historia.getId(), numero);
		return vista(caso, equipo.stream().map(CasoProfesionalView::de).toList());
	}

	// =================================================================================
	// RF-M10-004 — editar
	// =================================================================================

	/**
	 * Cambia el diagnostico presuntivo y el objetivo terapeutico (RF-M10-004).
	 *
	 * <p><b>{@code expectedVersion} no es un chequeo de rutina.</b> Dos profesionales del equipo
	 * editando el objetivo del mismo caso son el caso normal; sin la version, el segundo pisa al
	 * primero en silencio.
	 *
	 * <p>Un caso cerrado responde <b>409</b>, no 403: quien opera tiene el permiso y lo que no
	 * admite cambios es el estado. Lo que corresponde es reabrirlo con motivo, que queda en el
	 * historial (RF-M10-006).
	 */
	@Transactional
	public CasoClinicoView editar(
			OperatingActor actor,
			long casoClinicoId,
			String diagnosticoPresuntivo,
			String objetivoTerapeutico,
			long expectedVersion,
			String justificacion) {
		return editar(actor, casoClinicoId, diagnosticoPresuntivo, objetivoTerapeutico, null, null,
				expectedVersion, justificacion);
	}

	/**
	 * Edita diagnostico, objetivo y, si {@code zona} viene, zona y lado juntos (V93). Sin zona,
	 * zona y lado quedan como estaban: un cliente anterior a 0.239.0 no los borra.
	 */
	@Transactional
	@SuppressWarnings("checkstyle:ParameterNumber")
	public CasoClinicoView editar(
			OperatingActor actor,
			long casoClinicoId,
			String diagnosticoPresuntivo,
			String objetivoTerapeutico,
			ZonaCorporal zona,
			LadoDelCaso lateralidad,
			long expectedVersion,
			String justificacion) {

		long organizationId = organizacionDe(actor);
		CasoClinico caso = exigirCaso(organizationId, casoClinicoId);
		AccesoClinico acceso = autorizarSobre(actor, caso, PermissionCodes.HC_WRITE, justificacion,
				"Editar caso clinico");

		caso.exigirActivo();
		exigirVersion(caso, expectedVersion);

		Instant ahora = Instant.now();
		caso.editar(diagnosticoPresuntivo, objetivoTerapeutico);
		ZonaCorporal zonaAnterior = caso.getZona();
		LadoDelCaso ladoAnterior = caso.getLateralidad();
		boolean reubicado = zona != null && caso.ubicar(zona, lateralidad);
		CasoClinico guardado = casos.save(caso);

		String detalle = reubicado
				? "Se edito el contenido clinico del caso. Zona: " + ubicacion(zonaAnterior,
						ladoAnterior) + " -> " + ubicacion(zona, lateralidad)
				: "Se edito el contenido clinico del caso";
		asentar(guardado, TipoEventoCaso.EDICION, EstadoCaso.ACTIVO, EstadoCaso.ACTIVO, null,
				detalle, ahora, actor);

		auditar(AuditEvents.CASO_CLINICO_UPDATED, guardado.getId(), actor, acceso, "ACTIVO",
				"ACTIVO", Map.of("historiaClinicaId",
						String.valueOf(guardado.getHistoriaClinicaId())), ahora);
		registrarSoporte(acceso, actor, guardado, "Editar caso clinico", ahora);

		return vista(guardado, equipoVigenteDe(guardado));
	}

	// =================================================================================
	// RF-M10-006 — cerrar y reabrir
	// =================================================================================

	/**
	 * Cierra el caso con motivo declarado (RF-M10-006).
	 *
	 * <p><b>Cerrar no es borrar.</b> El caso se sigue leyendo entero, con todo su historial: no hay
	 * baja logica de caso y no la va a haber, porque {@code active} al lado de {@code estado} daria
	 * dos formas de que un caso "no este".
	 *
	 * <p><b>Cerrar dos veces no es un conflicto</b>: es el mismo pedido, se responde con el caso
	 * tal como quedo y el motivo original queda intacto. Pisarlo con el nuevo perderia el que
	 * explica el cierre — mismo criterio que la baja de una entrada clinica. Y por eso la
	 * idempotencia se evalua <b>antes</b> de exigir la version: reintentar un cierre que ya ocurrio
	 * no puede fallar por una version que avanzo justamente por ese cierre.
	 */
	@Transactional
	public CasoClinicoView cerrar(
			OperatingActor actor,
			long casoClinicoId,
			String motivo,
			long expectedVersion,
			String justificacion) {

		long organizationId = organizacionDe(actor);
		CasoClinico caso = exigirCaso(organizationId, casoClinicoId);
		AccesoClinico acceso = autorizarSobre(actor, caso, PermissionCodes.HC_WRITE, justificacion,
				"Cerrar caso clinico");

		Instant ahora = Instant.now();
		if (!caso.estaActivo()) {
			log.debug("Caso clinico ya cerrado: casoId={}", casoClinicoId);
			return vista(caso, equipoVigenteDe(caso));
		}
		exigirVersion(caso, expectedVersion);

		caso.cerrar(motivo, ahora, actor.accountId());
		CasoClinico guardado = casos.save(caso);

		asentar(guardado, TipoEventoCaso.CIERRE, EstadoCaso.ACTIVO, EstadoCaso.CERRADO,
				guardado.getMotivoCierre(), null, ahora, actor);

		auditar(AuditEvents.CASO_CLINICO_CLOSED, guardado.getId(), actor, acceso, "ACTIVO",
				"CERRADO", Map.of("historiaClinicaId",
						String.valueOf(guardado.getHistoriaClinicaId())), ahora);
		registrarSoporte(acceso, actor, guardado, "Cerrar caso clinico", ahora);

		log.info("Caso clinico cerrado: casoId={}", guardado.getId());
		return vista(guardado, equipoVigenteDe(guardado));
	}

	/**
	 * Reabre un caso cerrado, con motivo (RF-M10-006).
	 *
	 * <p>El estado vuelve a {@code ACTIVO} y no aparece ningun estado nuevo: RF-M10-006 pide
	 * reabrir, no un tercer valor. Lo que hace que la reapertura sea revisable despues es el
	 * evento, no una columna.
	 *
	 * <p><b>No reinicia la numeracion de sesiones del caso.</b> La sesion siguiente es la 9, no la
	 * 1: renumerar seria reescribir historia clinica (challenge, quinta condicion).
	 */
	@Transactional
	public CasoClinicoView reabrir(
			OperatingActor actor,
			long casoClinicoId,
			String motivo,
			long expectedVersion,
			String justificacion) {

		long organizationId = organizacionDe(actor);
		CasoClinico caso = exigirCaso(organizationId, casoClinicoId);
		AccesoClinico acceso = autorizarSobre(actor, caso, PermissionCodes.HC_WRITE, justificacion,
				"Reabrir caso clinico");

		Instant ahora = Instant.now();
		if (caso.estaActivo()) {
			log.debug("Caso clinico ya activo: casoId={}", casoClinicoId);
			return vista(caso, equipoVigenteDe(caso));
		}
		exigirVersion(caso, expectedVersion);

		caso.reabrir(motivo, ahora);
		CasoClinico guardado = casos.save(caso);

		asentar(guardado, TipoEventoCaso.REAPERTURA, EstadoCaso.CERRADO, EstadoCaso.ACTIVO,
				motivo, null, ahora, actor);

		auditar(AuditEvents.CASO_CLINICO_REOPENED, guardado.getId(), actor, acceso, "CERRADO",
				"ACTIVO", Map.of("historiaClinicaId",
						String.valueOf(guardado.getHistoriaClinicaId())), ahora);
		registrarSoporte(acceso, actor, guardado, "Reabrir caso clinico", ahora);

		log.info("Caso clinico reabierto: casoId={}", guardado.getId());
		return vista(guardado, equipoVigenteDe(guardado));
	}

	// =================================================================================
	// RF-M10-005 — equipo
	// =================================================================================

	/**
	 * Reemplaza el equipo tratante por el que se declara (RF-M10-005).
	 *
	 * <h2>Lo que sale NO se borra</h2>
	 *
	 * <p>A quien deja de estar en la lista se le pone {@code hasta}; su fila queda. Un profesional
	 * desvinculado sigue figurando en el caso que trato, <b>porque lo trato</b>, y borrarlo de la
	 * lista reescribiria historia (regla maestra 10). A quien vuelve se le abre una participacion
	 * nueva: la anterior termino y sigue siendo cierta.
	 *
	 * <h2>El control optimista aca es distinto del resto del servicio</h2>
	 *
	 * <p>Esta operacion <b>no toca ni una columna de {@code caso_clinico}</b>: escribe en
	 * {@code caso_profesional}. Un {@code @Version} sobre el padre no protege una escritura que
	 * solo toca tablas hijas —la leccion de 02.07, pagada con un 409 que no aparecia nunca— asi
	 * que la version del caso se avanza con un {@code UPDATE ... WHERE version = :esperada} propio
	 * ({@code CasoClinicoRepositoryPort#avanzarVersion}), <b>antes</b> de tocar el equipo: cero
	 * filas es conflicto, y la fila del caso queda bloqueada hasta el commit, asi que dos cambios
	 * concurrentes se serializan sobre el caso en vez de pelearse por las filas de
	 * {@code caso_profesional}.
	 *
	 * <p>Hasta el 12/10/2026 se usaba {@code OPTIMISTIC_FORCE_INCREMENT} sobre la lectura.
	 * {@code CasoClinicoConcurrenteIT} lo midio contra MySQL: la version de la fila si avanzaba,
	 * pero (a) la respuesta anunciaba la version <b>leida</b>, porque el incremento ocurre al
	 * commitear, y encadenar dos cambios daba 409; y (b) dos cambios concurrentes con la misma
	 * version terminaban en <b>deadlock</b> sobre {@code caso_profesional} en vez de un conflicto
	 * de version. Mismo arreglo que {@code TratamientoService} (fix de C-7).
	 *
	 * <p>Y la reciproca se respeta: esta operacion no ensucia el caso por ningun otro camino, asi
	 * que la version avanza <b>una</b> vez y la respuesta devuelve {@code leida + 1}.
	 */
	@Transactional
	public CasoClinicoView cambiarEquipo(
			OperatingActor actor,
			long casoClinicoId,
			List<IntegranteDelEquipo> integrantes,
			long expectedVersion,
			String justificacion) {

		long organizationId = organizacionDe(actor);
		CasoClinico caso = casos
				.findByIdAndOrganizationId(casoClinicoId, organizationId)
				.orElseThrow(() -> new CasoClinicoNotAccessibleException(casoClinicoId));
		AccesoClinico acceso = autorizarSobre(actor, caso, PermissionCodes.HC_WRITE, justificacion,
				"Cambiar el equipo de un caso clinico");

		caso.exigirActivo();
		exigirVersion(caso, expectedVersion);
		if (casos.avanzarVersion(organizationId, caso.getId(), expectedVersion) == 0) {
			throw new OptimisticLockingFailureException(
					"El caso clinico " + caso.getId() + " cambio desde que se leyo: volve a "
							+ "abrirlo antes de guardar");
		}

		Instant ahora = Instant.now();
		Map<Long, RolEnCaso> pedidos = new LinkedHashMap<>();
		for (IntegranteDelEquipo integrante : integrantes == null ? List.<IntegranteDelEquipo>of()
				: integrantes) {
			pedidos.put(integrante.profesionalMembershipId(), integrante.rol());
		}

		List<CasoProfesional> vigentes = equipos.buscarDeCaso(organizationId, caso.getId(), true);
		Set<Long> yaEstaban = new LinkedHashSet<>();
		int salieron = 0;
		for (CasoProfesional participacion : vigentes) {
			Long membershipId = participacion.getProfesionalMembershipId();
			if (pedidos.containsKey(membershipId)) {
				yaEstaban.add(membershipId);
				participacion.cambiarRol(pedidos.get(membershipId));
			} else {
				participacion.desvincular(ahora);
				salieron++;
			}
		}
		equipos.saveAll(vigentes);

		List<IntegranteDelEquipo> nuevos = pedidos.entrySet().stream()
				.filter(entrada -> !yaEstaban.contains(entrada.getKey()))
				.map(entrada -> new IntegranteDelEquipo(entrada.getKey(), entrada.getValue()))
				.toList();
		incorporar(caso, nuevos, ahora);

		asentar(caso, TipoEventoCaso.CAMBIO_DE_EQUIPO, caso.getEstado(),
				caso.getEstado(), null,
				"Entraron " + nuevos.size() + ", salieron " + salieron, ahora, actor);

		auditar(AuditEvents.CASO_EQUIPO_CHANGED, caso.getId(), actor, acceso, null, null,
				Map.of("historiaClinicaId", String.valueOf(caso.getHistoriaClinicaId()),
						"entraron", String.valueOf(nuevos.size()),
						"salieron", String.valueOf(salieron)),
				ahora);
		registrarSoporte(acceso, actor, caso, "Cambiar el equipo de un caso clinico", ahora);

		// La version de la entidad sigue en la leida: el UPDATE condicionado no la toca.
		return vista(caso, equipoVigenteDe(caso)).conVersion(expectedVersion + 1);
	}

	// =================================================================================
	// Lecturas — las tres dejan evento de auditoria
	// =================================================================================

	/** Un caso con su equipo vigente. Es lectura clinica y se audita como tal. */
	@Transactional
	public CasoClinicoView ver(OperatingActor actor, long casoClinicoId, String justificacion) {
		long organizationId = organizacionDe(actor);
		CasoClinico caso = exigirCaso(organizationId, casoClinicoId);
		AccesoClinico acceso = autorizarSobre(actor, caso, PermissionCodes.HC_READ, justificacion,
				"Ver caso clinico");

		Instant ahora = Instant.now();
		auditarLectura(actor, acceso, caso, "CASO", ahora);
		registrarSoporte(acceso, actor, caso, "Ver caso clinico", ahora);

		return vista(caso, equipoVigenteDe(caso));
	}

	/**
	 * Los casos de una historia, mas recientes primero.
	 *
	 * @param soloActivos {@code true} deja afuera los cerrados; {@code false} los incluye, que es
	 *                    lo que hace consultable el historico del paciente. Un caso cerrado no es
	 *                    un caso borrado
	 */
	@Transactional
	public List<CasoClinicoView> listar(
			OperatingActor actor,
			long historiaClinicaId,
			boolean soloActivos,
			String justificacion) {

		long organizationId = organizacionDe(actor);
		HistoriaClinica historia = exigirHistoria(organizationId, historiaClinicaId);

		AccesoClinico acceso = AutorizacionClinica.exigir(permissionGuard, relaciones, supportAccessAuditor, actor,
				PermissionCodes.HC_READ, historia.getPersonaId(), justificacion,
				"Listar casos clinicos");

		return listarCon(actor, acceso, historia, soloActivos);
	}

	/**
	 * Los casos de una persona, buscando su historia <b>despues</b> de autorizar.
	 *
	 * <p>Es la puerta del asistente, que llega con el id de la persona y no con el de la historia.
	 * El orden importa: si la historia se buscara primero, quien no tiene {@code hc:read} recibiria
	 * "no existe" para una persona sin historia y un rechazo para una con historia, y esa diferencia
	 * dice que paciente tiene registro clinico. Autorizando antes, el rechazo es igual para las dos.
	 *
	 * @return vacio si la persona no tiene historia clinica vigente en la organizacion
	 * @throws AccessDeniedException sin contexto o sin {@code hc:read}, exista o no la historia
	 */
	@Transactional
	public Optional<List<CasoClinicoView>> listarDePersona(
			OperatingActor actor,
			long personaId,
			boolean soloActivos,
			String justificacion) {

		long organizationId = organizacionDe(actor);
		AccesoClinico acceso = AutorizacionClinica.exigir(permissionGuard, relaciones, supportAccessAuditor, actor,
				PermissionCodes.HC_READ, personaId, justificacion,
				"Listar casos clinicos");
		return historias.buscarVigentePorPersona(organizationId, personaId)
				.map(historia -> listarCon(actor, acceso, historia, soloActivos));
	}

	private List<CasoClinicoView> listarCon(
			OperatingActor actor, AccesoClinico acceso, HistoriaClinica historia, boolean soloActivos) {
		long organizationId = historia.getOrganizationId();
		Instant ahora = Instant.now();
		auditTrail.record(entrada(AuditEvents.CASO_CLINICO_ACCESSED,
				AuditEvents.ENTITY_HISTORIA_CLINICA, historia.getId(), actor, acceso, null, null,
				Map.of("personaId", String.valueOf(historia.getPersonaId()),
						"alcance", "CASOS",
						"soloActivos", String.valueOf(soloActivos)),
				ahora));

		return casos.buscarDeHistoria(organizationId, historia.getId(), soloActivos).stream()
				.map(caso -> vista(caso, equipoVigenteDe(caso)))
				.toList();
	}

	/**
	 * El historial de estados de un caso, del mas viejo al mas nuevo (RF-M10-006).
	 *
	 * <p>Es su propia operacion y su propio evento de auditoria, por lo mismo que el historico de
	 * versiones de una entrada: muestra lo que le paso al caso y por que, y colapsarlo dentro de la
	 * lectura normal esconderia un acceso que despues alguien quiere revisar.
	 */
	@Transactional
	public List<CasoEventoView> eventos(
			OperatingActor actor, long casoClinicoId, String justificacion) {

		long organizationId = organizacionDe(actor);
		CasoClinico caso = exigirCaso(organizationId, casoClinicoId);
		AccesoClinico acceso = autorizarSobre(actor, caso, PermissionCodes.HC_READ, justificacion,
				"Ver el historial de un caso clinico");

		Instant ahora = Instant.now();
		auditarLectura(actor, acceso, caso, "CASO_EVENTOS", ahora);
		registrarSoporte(acceso, actor, caso, "Ver el historial de un caso clinico", ahora);

		return eventos.buscarDeCaso(organizationId, caso.getId()).stream()
				.map(CasoEventoView::de)
				.toList();
	}

	// =================================================================================
	// Internos
	// =================================================================================

	/**
	 * La organizacion del contexto, exigiendo que haya contexto.
	 *
	 * <p>Misma primera condicion que {@link AutorizacionClinica}, repetida por el mismo motivo que
	 * en {@code EntradaClinicaService}: las operaciones sobre un caso llegan con el id del caso y
	 * no con el de la persona, asi que hay que resolver de quien es la historia antes de poder
	 * preguntar por relacion asistencial, y esa resolucion ya necesita el tenant.
	 */
	private static String ubicacion(ZonaCorporal zona, LadoDelCaso lado) {
		if (zona == null) {
			return "sin zona";
		}
		return lado == null ? zona.name() : zona.name() + " " + lado.name();
	}

	private long organizacionDe(OperatingActor actor) {
		if (actor.contextOrganizationId() == null || actor.consultorioId() == null) {
			log.info("Operacion sobre casos clinicos sin contexto validado: accountId={}",
					actor.accountId());
			throw new AccessDeniedException("La operacion requiere un contexto de trabajo activo");
		}
		return actor.contextOrganizationId();
	}

	/**
	 * La fila de {@code caso_numerador} de esa historia, en su propia transaccion y fuera de la del
	 * alta. Solo si la historia es del tenant: si no lo es, la transaccion responde el 404 de siempre.
	 */
	private void asegurarNumeradorDeCasos(long organizationId, long historiaClinicaId) {
		if (historias.findByIdAndOrganizationId(historiaClinicaId, organizationId).isPresent()) {
			numeradorIniciador.asegurarCasos(organizationId, historiaClinicaId);
		}
	}

	private HistoriaClinica exigirHistoria(long organizationId, long historiaClinicaId) {
		return historias.findByIdAndOrganizationId(historiaClinicaId, organizationId)
				.filter(HistoriaClinica::isVigente)
				.orElseThrow(() -> new HistoriaClinicaNotAccessibleException(historiaClinicaId));
	}

	private CasoClinico exigirCaso(long organizationId, long casoClinicoId) {
		return casos.findByIdAndOrganizationId(casoClinicoId, organizationId)
				.orElseThrow(() -> new CasoClinicoNotAccessibleException(casoClinicoId));
	}

	/**
	 * La autorizacion clinica de una operacion que llego con el id del caso.
	 *
	 * <p>Resuelve caso -&gt; historia -&gt; persona antes de evaluar, que es lo que permite que el
	 * caso viva en ruta plana. Si la historia del caso no resuelve, el caso <b>no es accesible</b>:
	 * es una fila que apunta a una historia que no existe o esta dada de baja, y responder 404
	 * sobre el caso es mas honesto que hablar de una historia que el cliente no nombro.
	 */
	private AccesoClinico autorizarSobre(
			OperatingActor actor,
			CasoClinico caso,
			String permissionCode,
			String justificacion,
			String operacion) {

		HistoriaClinica historia = historias
				.findByIdAndOrganizationId(caso.getHistoriaClinicaId(), caso.getOrganizationId())
				.filter(HistoriaClinica::isVigente)
				.orElseThrow(() -> new CasoClinicoNotAccessibleException(caso.getId()));

		return AutorizacionClinica.exigir(permissionGuard, relaciones, supportAccessAuditor, actor, permissionCode,
				historia.getPersonaId(), justificacion, operacion);
	}

	/**
	 * La oferta que motiva el caso tiene que existir en la sede y estar vigente hoy (RN-M10-006).
	 *
	 * <p>"Hoy" es el de la sede del contexto, no el del servidor: con UTC, entre las 21 y las 24 de
	 * Cordoba una oferta que vence ese dia se rechazaba como vencida.
	 */
	private void exigirOfertaVigente(long organizationId, long consultorioId, long ofertaId) {
		OfertaSnapshot oferta = ofertas.find(organizationId, consultorioId, ofertaId)
				.orElseThrow(() -> new OfertaNoVigenteException(ofertaId));
		if (!oferta.vigenteEl(ZonaDeSede.hoy(consultorios, organizationId, consultorioId, clock))) {
			throw new OfertaNoVigenteException(ofertaId);
		}
	}

	/** Abre una participacion por cada integrante declarado. Devuelve las filas escritas. */
	private List<CasoProfesional> incorporar(
			CasoClinico caso, List<IntegranteDelEquipo> integrantes, Instant ahora) {

		return equipos.saveAll(integrantes.stream()
				.map(integrante -> new CasoProfesional(
						caso.getOrganizationId(),
						caso.getId(),
						integrante.profesionalMembershipId(),
						integrante.rol(),
						ahora))
				.toList());
	}

	/**
	 * La vista del caso con los nombres resueltos al leer (0.107.0, pedido de appKine-web #83): el
	 * de la oferta, contra la sede de la OFERTA y no la del actor, y el de cada integrante, por su
	 * membership en la organizacion. Tres consultas por caso, nunca una por integrante. Lo que no
	 * resuelve viaja ausente y la pantalla muestra el id.
	 */
	private CasoClinicoView vista(CasoClinico caso, List<CasoProfesionalView> equipo) {
		Map<Long, String> nombresDelEquipo = nombres.de(caso.getOrganizationId(),
				equipo.stream().map(CasoProfesionalView::profesionalMembershipId).toList());
		String ofertaNombre = ofertas
				.find(caso.getOrganizationId(), caso.getOfertaConsultorioId(), caso.getOfertaId())
				.map(OfertaSnapshot::nombreComercial)
				.orElse(null);
		return CasoClinicoView.de(caso,
				equipo.stream()
						.map(p -> p.conNombre(nombresDelEquipo.get(p.profesionalMembershipId())))
						.toList(),
				ofertaNombre);
	}

	private List<CasoProfesionalView> equipoVigenteDe(CasoClinico caso) {
		return equipos.buscarDeCaso(caso.getOrganizationId(), caso.getId(), true).stream()
				.map(CasoProfesionalView::de)
				.toList();
	}

	/**
	 * Escribe la transicion en el historial del caso, <b>dentro</b> de la misma transaccion.
	 *
	 * <p>No es post-commit y no puede serlo: un evento escrito despues del commit puede perderse y
	 * dejar la transicion sin rastro, que es exactamente el agujero que este historial existe para
	 * tapar. Mismo criterio que {@code turno_evento} en 05.03.
	 *
	 * <p>{@code detalle} nunca lleva diagnostico ni objetivo. Este historial lo lee el profesional
	 * que abre la ficha; el contenido clinico se lee del caso, con su propio acceso auditado.
	 */
	@SuppressWarnings("checkstyle:ParameterNumber")
	private void asentar(
			CasoClinico caso,
			TipoEventoCaso tipo,
			EstadoCaso anterior,
			EstadoCaso nuevo,
			String motivo,
			String detalle,
			Instant ahora,
			OperatingActor actor) {

		eventos.save(new CasoEvento(
				caso.getOrganizationId(),
				caso.getId(),
				tipo,
				anterior,
				nuevo,
				motivo,
				detalle,
				ahora,
				actor.accountId()));
	}

	/**
	 * El control optimista, en un solo lugar.
	 *
	 * <p>Se lanza el mismo tipo que JPA usaria para que el handler global lo mapee igual y el
	 * cliente vea un solo comportamiento; la diferencia es que aca se detecta antes de escribir,
	 * con un mensaje que nombra la situacion.
	 */
	private static void exigirVersion(CasoClinico caso, long expectedVersion) {
		if (caso.getVersion() != expectedVersion) {
			throw new OptimisticLockingFailureException(
					"El caso clinico " + caso.getId() + " cambio desde que se leyo: volve a "
							+ "abrirlo antes de guardar");
		}
	}

	private void auditarLectura(
			OperatingActor actor,
			AccesoClinico acceso,
			CasoClinico caso,
			String alcance,
			Instant ahora) {

		auditTrail.record(entrada(AuditEvents.CASO_CLINICO_ACCESSED,
				AuditEvents.ENTITY_CASO_CLINICO, caso.getId(), actor, acceso, null, null,
				Map.of("historiaClinicaId", String.valueOf(caso.getHistoriaClinicaId()),
						"alcance", alcance),
				ahora));
	}

	@SuppressWarnings("checkstyle:ParameterNumber")
	private void auditar(
			String eventType,
			Long entityId,
			OperatingActor actor,
			AccesoClinico acceso,
			String previo,
			String nuevo,
			Map<String, String> detalles,
			Instant ahora) {

		auditTrail.record(entrada(eventType, AuditEvents.ENTITY_CASO_CLINICO, entityId, actor,
				acceso, previo, nuevo, detalles, ahora));
	}

	@SuppressWarnings("checkstyle:ParameterNumber")
	private static AuditEntry entrada(
			String eventType,
			String entityType,
			Long entityId,
			OperatingActor actor,
			AccesoClinico acceso,
			String previo,
			String nuevo,
			Map<String, String> detalles,
			Instant ahora) {

		Map<String, String> conVia = new LinkedHashMap<>(detalles);
		conVia.put("viaDeAcceso", acceso.via());

		return new AuditEntry(
				actor.contextOrganizationId(),
				actor.consultorioId(),
				actor.accountId(),
				eventType,
				entityType,
				entityId,
				previo,
				nuevo,
				conVia,
				acceso.justificacion(),
				AuditEvents.correlationId(),
				ahora);
	}

	private void registrarSoporte(
			AccesoClinico acceso,
			OperatingActor actor,
			CasoClinico caso,
			String operacion,
			Instant ahora) {

		if (!acceso.viaSupportAccess()) {
			return;
		}
		supportAccessAuditor.record(new AuditEntry(
				caso.getOrganizationId(),
				actor.consultorioId(),
				actor.accountId(),
				"SUPPORT_ACCESS_USED",
				AuditEvents.ENTITY_CASO_CLINICO,
				caso.getId(),
				null,
				null,
				Map.of("operacion", operacion),
				acceso.justificacion(),
				AuditEvents.correlationId(),
				ahora));
	}
}
