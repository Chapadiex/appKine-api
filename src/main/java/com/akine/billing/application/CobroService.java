package com.akine.billing.application;

import com.akine.billing.domain.Cobro;
import com.akine.billing.domain.CobroImputacion;
import com.akine.billing.domain.CobroMedio;
import com.akine.billing.domain.Obligacion;
import com.akine.billing.domain.PermissionCodes;
import com.akine.billing.domain.Responsable;
import com.akine.billing.domain.exception.CobroInvalidoException;
import com.akine.billing.domain.exception.CobroNotAccessibleException;
import com.akine.billing.domain.exception.ConsultorioNoAccesibleException;
import com.akine.billing.domain.exception.ObligacionNoCobrableException;
import com.akine.billing.domain.exception.PersonaNoAccesibleException;
import com.akine.billing.domain.exception.SaldoInsuficienteException;
import com.akine.billing.domain.port.CobroRepositoryPort;
import com.akine.billing.domain.port.ComprobanteNumeradorPort;
import com.akine.billing.domain.port.ObligacionRepositoryPort;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ConsultorioSnapshot;
import com.akine.organization.spi.PermissionGuard;
import com.akine.organization.spi.PermissionQuery;
import com.akine.person.spi.PacienteDirectory;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import com.akine.billing.domain.exception.PrepagoNoAdmitidoException;
import com.akine.billing.domain.exception.PrepagoYaRegistradoException;
import com.akine.billing.domain.exception.TurnoNoAccesibleException;
import com.akine.platform.spi.transaccion.FilaLockPrevia;
import com.akine.scheduling.spi.TurnoDirectory;
import com.akine.scheduling.spi.TurnoSnapshot;
import org.springframework.dao.DataIntegrityViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Registro de cobros (M19, RF-M19-001..007).
 *
 * <h2>El descuento del saldo es un UPDATE condicional, no un lock</h2>
 *
 * <p>{@code UPDATE obligacion SET saldo = saldo - :importe WHERE id = ? AND saldo >= :importe}. Es
 * atomico, <b>no lee antes</b> —que es donde se cuela la ventana entre lectura y escritura— y no
 * puede dejar el saldo en negativo aunque dos cobros lleguen juntos. Cuando afecta cero filas,
 * otro cobro se llevo la plata primero, y eso es un 409 y no un error tecnico.
 *
 * <p>Es distinto del lock pesimista que 05.02 necesito para los turnos, y la diferencia importa:
 * alli habia que impedir el SOLAPAMIENTO de intervalos, que ningun predicado de igualdad puede
 * expresar; aca lo que hay que garantizar es una resta que no baje de cero, y eso el motor lo hace
 * en una sentencia.
 *
 * <h2>El orden de la operacion</h2>
 *
 * <pre>
 *   1. idempotencia               &lt;- ANTES de tocar el numerador
 *   2. validar las obligaciones
 *   3. descontar cada saldo       &lt;- atomico; si una falla, revierte todo
 *   4. asegurar el numerador      &lt;- en su PROPIA transaccion
 *   5. incrementar y leer         &lt;- UNA sentencia; toma el lock hasta el commit
 *   6. guardar el cobro
 * </pre>
 *
 * <p>Desde el paso 5 hasta el commit los demas cobros de la sede esperan este lock, asi que despues
 * de el solo va lo que necesita el numero o el id del cobro: guardarlo, asentar la caja y auditar.
 * Lo que es lectura —la jornada de caja— va antes, y el log va despues del commit
 * (docs/carga.md §10).
 *
 * <p>El paso 1 va primero para que un reintento no consuma un numero de comprobante que despues
 * nadie usa: la numeracion fiscal con huecos es peor que un cobro repetido, porque nadie puede
 * explicarla despues.
 *
 * <h2>El cobro asienta su propio movimiento de caja (AKINE-07.03)</h2>
 *
 * <p>Un cobro es un hecho comercial; un movimiento de caja es un hecho monetario. <b>No son lo
 * mismo y la relacion no es uno a uno</b>: un cobro con efectivo y tarjeta produce dos movimientos
 * y solo uno afecta el arqueo. El asiento va <b>dentro de esta misma transaccion</b>, por
 * {@link CajaDeCobro}: si se hiciera despues, la caja y los cobros divergirian sin que falle nada.
 *
 * <p><b>Consecuencia que cambia el comportamiento de esta operacion:</b> un cobro que incluye
 * efectivo ahora exige una jornada de caja abierta en la sede, y sin ella devuelve <b>409
 * {@code caja-no-abierta}</b>. La plata entra al cajon exista o no la jornada, y si el sistema no
 * sabe a que jornada pertenece, el arqueo de ese dia no cuadra contra nada. Los medios que no son
 * efectivo no lo exigen: esa plata nunca toco el cajon.
 *
 * <h2>Anticipos (F-3)</h2>
 *
 * <p>Un cobro puede dejar parte o todo su total <b>a favor</b> del paciente, declarandolo en
 * {@code anticipo}: la plata entra a la caja ahora, una sola vez, y se imputa despues. Lo que se
 * hace sobre un cobro ya registrado —imputar ese saldo, reintegrarlo, anular el cobro— vive en
 * {@link CobroPosteriorService}.
 */
@Service
public class CobroService {

	private static final Logger log = LoggerFactory.getLogger(CobroService.class);

	private final CobroRepositoryPort cobros;
	private final ObligacionRepositoryPort obligaciones;
	private final ComprobanteNumeradorPort numerador;
	private final ComprobanteIniciador iniciador;
	private final ConsultorioDirectory consultorios;
	private final PermissionGuard permissionGuard;
	private final CajaDeCobro caja;
	private final PacienteDirectory pacientes;
	private final TurnoDirectory turnos;
	private final AuditTrail auditTrail;
	private final TransactionTemplate transaccionDeNegocio;
	private final TransactionTemplate relecturaDelGanador;
	private final ApplicationEventPublisher eventos;

	@SuppressWarnings("checkstyle:ParameterNumber")
	public CobroService(
			CobroRepositoryPort cobros,
			ObligacionRepositoryPort obligaciones,
			ComprobanteNumeradorPort numerador,
			ComprobanteIniciador iniciador,
			ConsultorioDirectory consultorios,
			PermissionGuard permissionGuard,
			CajaDeCobro caja,
			PacienteDirectory pacientes,
			TurnoDirectory turnos,
			AuditTrail auditTrail,
			PlatformTransactionManager transactionManager,
			ApplicationEventPublisher eventos) {

		this.cobros = cobros;
		this.obligaciones = obligaciones;
		this.numerador = numerador;
		this.iniciador = iniciador;
		this.consultorios = consultorios;
		this.permissionGuard = permissionGuard;
		this.caja = caja;
		this.pacientes = pacientes;
		this.turnos = turnos;
		this.auditTrail = auditTrail;
		this.eventos = eventos;
		this.transaccionDeNegocio = FilaLockPrevia.transaccionDeNegocio(
				transactionManager, Isolation.DEFAULT);
		this.relecturaDelGanador = new TransactionTemplate(transactionManager);
		this.relecturaDelGanador.setIsolationLevel(Isolation.READ_COMMITTED.value());
		this.relecturaDelGanador.setReadOnly(true);
	}

	/**
	 * Registra un cobro y lo imputa a las deudas indicadas.
	 *
	 * @throws ConsultorioNoAccesibleException  sede inexistente o de otro tenant (404)
	 * @throws ObligacionNoCobrableException    deuda anulada, pagada o de otra persona (409)
	 * @throws SaldoInsuficienteException       otro cobro se llevo la plata primero (409)
	 * @throws IdempotencyKeyConflictException  misma clave, pedido distinto (409)
	 */
	public CobroView registrar(
			OperatingActor actor, long consultorioId, CobroCommand command) {

		long organizationId = exigirContexto(actor);
		ConsultorioSnapshot sede = exigirSedeDelTenant(organizationId, consultorioId);
		exigirGestion(actor, organizationId, consultorioId);

		// La fila del numerador se asegura ANTES de abrir la transaccion del cobro: anidada, el
		// pedido retenia dos conexiones y diez cobros simultaneos trababan el pool (FilaLockPrevia).
		iniciador.asegurar(organizationId, consultorioId);

		Registro registro;
		try {
			registro = transaccionDeNegocio.execute(estado -> registrarEnTransaccion(
					actor, consultorioId, command, organizationId, sede));
		} catch (IdempotencyKeyConflictException conflicto) {
			throw conflicto;
		} catch (RuntimeException falla) {
			registro = reintentoQuePerdioLaCarrera(organizationId, consultorioId, command)
					.orElseThrow(() -> falla);
		}
		CobroView vista = registro.vista();
		if (!registro.nuevo()) {
			return vista;
		}

		// Despues del commit y no adentro: el log escribe en la consola, y adentro lo hacia con el
		// lock del numerador tomado (docs/carga.md §10). El reintento idempotente no loguea, como antes.
		log.info("Cobro registrado: cobroId={} comprobante={} personaId={} total={} {} imputaciones={} "
						+ "anticipo={}",
				vista.id(), vista.comprobanteNumero(), command.personaId(), command.total(), vista.moneda(),
				command.imputaciones().size(), command.anticipo());
		return vista;
	}

	/** Lo que devuelve la transaccion: el cobro y si es nuevo o el de un reintento idempotente. */
	private record Registro(CobroView vista, boolean nuevo) {
	}

	/**
	 * El doble click: dos pedidos con la MISMA clave que llegan juntos (pre-QA D2, 14/10/2026).
	 *
	 * <p>Los dos pasan el paso 1 sin ver un cobro —ninguno commiteo todavia— y compiten por el
	 * UPDATE condicional del saldo. El perdedor espera el lock de la fila de la obligacion y, cuando
	 * el ganador commitea, encuentra el saldo en cero: {@code saldo-insuficiente}. Si la deuda admitia
	 * los dos importes, choca despues contra {@code uk_cobro_idempotencia}. Ninguno de los dos
	 * desenlaces es el que la clave promete, que es <b>el mismo cobro</b>.
	 *
	 * <p>Por eso, cuando un pedido con clave falla, se vuelve a buscar la clave <b>despues</b> del
	 * rollback y en una transaccion nueva en {@code READ_COMMITTED}: bajo {@code REPEATABLE READ} la
	 * foto podria ser anterior al commit del ganador y no verlo (regla de la integracion del 29/09).
	 * Si el cobro existe y la huella coincide, se devuelve ese; si la huella es otra, es el 409 de
	 * clave reusada; si no existe, la falla original era legitima y sigue su camino.
	 */
	private Optional<Registro> reintentoQuePerdioLaCarrera(
			long organizationId, long consultorioId, CobroCommand command) {
		if (command.idempotencyKey() == null) {
			return Optional.empty();
		}
		return Optional.ofNullable(relecturaDelGanador.execute(estado -> cobros
				.findByIdempotencyKey(organizationId, command.idempotencyKey())
				.map(existente -> {
					if (!command.huella(consultorioId).equals(existente.getRequestHash())) {
						throw new IdempotencyKeyConflictException(command.idempotencyKey());
					}
					return new Registro(CobroView.de(existente), false);
				})
				.orElse(null)));
	}

	private Registro registrarEnTransaccion(
			OperatingActor actor, long consultorioId, CobroCommand command,
			long organizationId, ConsultorioSnapshot sede) {

		// PASO 1. Antes del numerador: un reintento no puede consumir un numero de comprobante.
		Optional<Cobro> yaCobrado = command.idempotencyKey() == null
				? Optional.empty()
				: cobros.findByIdempotencyKey(organizationId, command.idempotencyKey());
		if (yaCobrado.isPresent()) {
			Cobro existente = yaCobrado.get();
			if (!command.huella(consultorioId).equals(existente.getRequestHash())) {
				throw new IdempotencyKeyConflictException(command.idempotencyKey());
			}
			return new Registro(CobroView.de(existente), false);
		}

		// F-3. Un anticipo puro no tiene deudas que validen a la persona ni de donde tomar la moneda:
		// las dos se exigen aca. Con deudas, las dos salen de ellas, como antes.
		if (command.esAnticipoPuro()) {
			if (command.moneda() == null) {
				throw new CobroInvalidoException(
						"Un anticipo sin deudas imputadas tiene que declarar su moneda");
			}
			pacientes.find(organizationId, command.personaId())
					.orElseThrow(() -> new PersonaNoAccesibleException(command.personaId()));
		}

		// E-6. Prepago de recepcion: un anticipo puro atado a un turno vivo de la misma persona.
		if (command.esPrepago()) {
			exigirPrepagoAdmitido(organizationId, consultorioId, command);
		}

		// PASO 2 y 3. Validar y descontar. Si una imputacion falla, la transaccion revierte las
		// anteriores: no puede quedar plata descontada de una deuda por un cobro que no existe.
		List<CobroImputacion> imputaciones = new ArrayList<>();
		String moneda = command.moneda();
		for (CobroCommand.ImputacionPedida pedido : command.imputaciones()) {
			Obligacion obligacion = obligaciones
					.findByIdInScope(organizationId, consultorioId, pedido.obligacionId())
					.orElseThrow(() -> new ObligacionNoCobrableException(
							pedido.obligacionId(), "no existe en esta sede"));

			exigirCobrable(obligacion, command.personaId());
			moneda = exigirMonedaUnica(moneda, obligacion);

			if (cobros.descontarSaldo(organizationId, obligacion.getId(), pedido.importe()) == 0) {
				throw new SaldoInsuficienteException(obligacion.getId(), pedido.importe());
			}
			cobros.actualizarEstadoPorSaldo(organizationId, obligacion.getId());

			imputaciones.add(new CobroImputacion(organizationId, obligacion.getId(), pedido.importe()));
		}

		List<CobroMedio> medios = command.medios().stream()
				.map(medio -> new CobroMedio(organizationId, medio.medio(), medio.importe(), medio.referencia()))
				.toList();

		// La jornada de caja se lee ANTES del numerador: es una lectura de la misma foto (REPEATABLE
		// READ, fijada por la primera lectura de arriba) y no necesita el lock. Ver CajaDeCobro#destino.
		CajaDeCobro.Destino destino = caja.destino(organizationId, sede);

		// PASO 4 y 5. La fila se asegura afuera; el incremento toma el lock y serializa, y devuelve el
		// numero en la misma sentencia. DESDE ACA HASTA EL COMMIT los demas cobros de la sede esperan:
		// solo va lo que necesita el numero o el id del cobro (docs/carga.md §10).
		int comprobante = numerador.siguiente(organizationId, consultorioId);

		Instant cobradoEn = Instant.now();

		// El constructor verifica las dos sumas de RN-M19. Se hace ahi y no aca porque son
		// invariantes del cobro y no del caso de uso: un Cobro que no las cumple no puede existir.
		Cobro nuevo = new Cobro(
				organizationId, consultorioId, command.personaId(),
				command.total(), moneda, comprobante,
				cobradoEn, actor.accountId(),
				command.idempotencyKey(),
				command.idempotencyKey() == null ? null : command.huella(consultorioId),
				medios, imputaciones, command.anticipo());
		if (command.esPrepago()) {
			nuevo.comoPrepagoDeTurno(command.turnoId());
		}
		Cobro cobro = guardar(nuevo, command);

		// PASO 7. Caja (AKINE-07.03). Va DESPUES del save porque necesita el id del cobro como
		// referencia de origen —es lo que hace idempotente el reintento— y DENTRO de esta misma
		// transaccion porque un asiento posterior puede no ocurrir: si falla, el cobro no se
		// confirma. Con efectivo y sin jornada abierta, esto lanza y el cobro entero se rechaza.
		CobroView vista = CobroView.de(cobro);
		caja.registrarIngresos(destino, cobro.getId(), moneda, medios, cobradoEn, actor.accountId());

		// RN-M19-003. En la misma transaccion (regla de 01.01): sin cobro no hay fila, y sin fila
		// no hay cobro. El reintento idempotente sale antes y no audita: no hay hecho nuevo.
		Map<String, String> detalles = new LinkedHashMap<>();
		detalles.put("comprobanteNumero", String.valueOf(comprobante));
		detalles.put("total", command.total().toPlainString());
		detalles.put("moneda", moneda);
		detalles.put("imputaciones", String.valueOf(imputaciones.size()));
		if (command.anticipo() != null && command.anticipo().signum() > 0) {
			detalles.put("anticipo", command.anticipo().toPlainString());
		}
		if (command.esPrepago()) {
			detalles.put("turnoId", String.valueOf(command.turnoId()));
		}
		auditTrail.record(new AuditEntry(
				organizationId, consultorioId, actor.accountId(),
				AuditEvents.COBRO_REGISTRADO, AuditEvents.ENTITY_COBRO, cobro.getId(),
				null, null, detalles, null, AuditEvents.correlationId(), cobradoEn));

		// La facturacion escucha despues del commit: un cobro nunca espera a ARCA.
		eventos.publishEvent(new CobroRegistrado(organizationId, consultorioId, cobro.getId(), actor.accountId()));
		return new Registro(vista, true);
	}

	/**
	 * El comprobante, recuperable sin volver a cobrar.
	 *
	 * <p>Es un requisito literal de la etapa —"comprobante recuperable sin crear nuevo cobro"— y no
	 * un detalle: sin esta lectura, un operador que necesita reimprimir tendria como unica salida
	 * volver a registrar el cobro, que es exactamente el error que la idempotencia trata de evitar.
	 */
	@Transactional(readOnly = true)
	public CobroView ver(OperatingActor actor, long consultorioId, long cobroId) {
		long organizationId = exigirContexto(actor);
		exigirSedeDelTenant(organizationId, consultorioId);
		exigirGestion(actor, organizationId, consultorioId);

		return cobros.findByIdInScope(organizationId, consultorioId, cobroId)
				.map(CobroView::de)
				.orElseThrow(() -> new CobroNotAccessibleException(cobroId));
	}

	/** Los cobros de un paciente en la organizacion, del mas reciente al mas viejo. */
	@Transactional(readOnly = true)
	public List<CobroView> deLaPersona(OperatingActor actor, long consultorioId, long personaId) {
		long organizationId = exigirContexto(actor);
		exigirSedeDelTenant(organizationId, consultorioId);
		exigirGestion(actor, organizationId, consultorioId);

		return cobros.findDeLaPersona(organizationId, personaId).stream()
				.map(CobroView::de)
				.toList();
	}

	// =================================================================================
	// Precondiciones
	// =================================================================================

	/**
	 * Que el turno admita un prepago (AKINE E-6): anticipo puro, turno de la sede, de la misma
	 * persona, todavia una reserva viva y sin otro prepago vigente.
	 *
	 * <p>El chequeo del prepago existente es la respuesta amable del caso comun; la carrera entre
	 * dos operadores la frena {@code uk_cobro_prepago_turno_vigente} (ver {@link #guardar}).
	 */
	private void exigirPrepagoAdmitido(long organizationId, long consultorioId, CobroCommand command) {
		long turnoId = command.turnoId();
		if (!command.esAnticipoPuro() || command.anticipo().compareTo(command.total()) != 0) {
			throw new CobroInvalidoException("Un prepago es un anticipo puro: sin imputaciones y "
					+ "con el anticipo igual al total");
		}
		TurnoSnapshot turno = turnos.find(organizationId, consultorioId, turnoId)
				.orElseThrow(() -> new TurnoNoAccesibleException(turnoId));
		if (turno.personaId() != command.personaId()) {
			throw new PrepagoNoAdmitidoException(turnoId, "es de otra persona");
		}
		if (!turno.vivo() || !("RESERVADO".equals(turno.estado()) || "CONFIRMADO".equals(turno.estado()))) {
			throw new PrepagoNoAdmitidoException(turnoId,
					"ya no es una reserva viva (" + turno.estado().toLowerCase() + ")");
		}
		cobros.prepagoVigenteDelTurno(organizationId, turnoId).ifPresent(existente -> {
			throw new PrepagoYaRegistradoException(turnoId, existente);
		});
	}

	/**
	 * Guarda el cobro. Si dos prepagos del mismo turno corren a la vez, los dos pasan el chequeo y
	 * el segundo INSERT choca contra {@code uk_cobro_prepago_turno_vigente}: se traduce al mismo 409
	 * que el caso comun. Cualquier otra violacion sigue su camino.
	 */
	private Cobro guardar(Cobro nuevo, CobroCommand command) {
		try {
			return cobros.save(nuevo);
		} catch (DataIntegrityViolationException choque) {
			if (command.esPrepago() && String.valueOf(choque.getMostSpecificCause().getMessage())
					.contains("uk_cobro_prepago_turno_vigente")) {
				throw new PrepagoYaRegistradoException(command.turnoId(), null);
			}
			throw choque;
		}
	}

	/**
	 * Que la deuda admita cobro y sea de quien paga.
	 *
	 * <p><b>El control de la persona es el que importa vigilar.</b> Sin el, un cobro podria saldar
	 * la deuda de otro paciente —basta con un id equivocado en el cuerpo— y las dos cuentas
	 * corrientes quedarian mal sin que nada falle: una con plata que no pago y la otra con deuda
	 * que si pago.
	 */
	static void exigirCobrable(Obligacion obligacion, long personaId) {
		if (obligacion.getPersonaId() != personaId) {
			throw new ObligacionNoCobrableException(obligacion.getId(), "es de otra persona");
		}
		if (obligacion.getResponsable() == Responsable.FINANCIADOR) {
			// AKINE F-4. La persona de la fila es el paciente atendido, asi que el control de
			// arriba no la frena: sin este, un cobro del paciente saldaba la parte de la obra
			// social y esa deuda desaparecia de la bandeja de presentaciones. La deuda de un
			// financiador se cobra conciliando un lote (M21), nunca en el mostrador.
			throw new ObligacionNoCobrableException(obligacion.getId(),
					"es deuda del financiador: se reclama en una presentacion");
		}
		if (!obligacion.admiteCobro()) {
			throw new ObligacionNoCobrableException(obligacion.getId(),
					"esta " + obligacion.getEstado().name().toLowerCase());
		}
	}

	/**
	 * Todas las deudas de un cobro tienen que estar en la misma moneda.
	 *
	 * <p>Un cobro con un solo total no puede pagar deudas en monedas distintas sin una cotizacion,
	 * y una cotizacion es una decision de negocio que nadie tomo. Rechazarlo es preferible a
	 * sumar pesos con dolares.
	 */
	static String exigirMonedaUnica(String monedaHastaAhora, Obligacion obligacion) {
		if (monedaHastaAhora == null) {
			return obligacion.getMoneda();
		}
		if (!monedaHastaAhora.equals(obligacion.getMoneda())) {
			throw new ObligacionNoCobrableException(obligacion.getId(),
					"esta en " + obligacion.getMoneda() + " y el cobro es en " + monedaHastaAhora);
		}
		return monedaHastaAhora;
	}

	// =================================================================================
	// Autorizacion
	// =================================================================================

	/** Falta de contexto es <b>403 y nunca 401</b>: un 401 deja al frontend en bucle de login. */
	private static long exigirContexto(OperatingActor actor) {
		if (actor == null || actor.contextOrganizationId() == null) {
			throw new AccessDeniedException("El cobro requiere un contexto de trabajo activo");
		}
		return actor.contextOrganizationId();
	}

	/**
	 * La sede, acotada al tenant. <b>Devuelve el snapshot</b> porque el asiento de caja necesita su
	 * zona IANA para calcular la fecha de negocio: buscarla de nuevo seria una segunda consulta por
	 * un dato que ya esta en la mano.
	 */
	private ConsultorioSnapshot exigirSedeDelTenant(long organizationId, long consultorioId) {
		return consultorios.find(organizationId, consultorioId)
				.orElseThrow(() -> new ConsultorioNoAccesibleException(consultorioId));
	}

	private void exigirGestion(OperatingActor actor, long organizationId, long consultorioId) {
		permissionGuard.requirePermission(new PermissionQuery(
				actor.accountId(),
				PermissionCodes.COBRO_REGISTER,
				organizationId,
				consultorioId,
				null,
				Instant.now()));
	}

}
