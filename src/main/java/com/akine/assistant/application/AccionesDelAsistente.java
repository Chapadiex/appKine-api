package com.akine.assistant.application;

import com.akine.assistant.application.RespuestaDelAsistente.AccionParaConfirmar;
import com.akine.assistant.application.RespuestaDelAsistente.Resultado;
import com.akine.assistant.domain.AccionPropuesta;
import com.akine.assistant.domain.AsistenteAjustes;
import com.akine.assistant.domain.PermissionCodes;
import com.akine.assistant.domain.exception.AccionInvalidaException;
import com.akine.assistant.domain.exception.AccionNoEncontradaException;
import com.akine.assistant.domain.exception.AccionNoVigenteException;
import com.akine.assistant.domain.exception.AccionesDeshabilitadasException;
import com.akine.assistant.domain.port.AccionesPropuestas;
import com.akine.assistant.spi.AccionDelAsistente;
import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.assistant.spi.PedidoDeAccion;
import com.akine.assistant.spi.PropuestaDeAccion;
import com.akine.assistant.spi.ResultadoDeAccion;
import com.akine.assistant.spi.Tarjeta;
import com.akine.assistant.spi.TipoDeAccion;
import com.akine.organization.spi.FuncionIa;
import com.akine.organization.spi.FuncionesIaDelCentro;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionQuery;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Las acciones del asistente: proponer lo que el agente entendio (la herramienta
 * {@code proponer_accion}), y confirmar o descartar lo propuesto (docs/diseno/AKINE-asistente-acciones.md,
 * AKINE-asistente-agente.md §5.3).
 *
 * <p><b>Nada se graba al proponer.</b> La propuesta guarda solo ids y vence; la confirmacion la toma
 * con un UPDATE condicionado, asi que dos confirmaciones a la vez ejecutan una sola, y recien ahi
 * llama al modulo dueño, que revalida todo con los permisos de quien confirma.
 *
 * <p><b>Sin transaccion</b>, igual que {@link AsistenteService} y por un motivo mas: el cobro, el
 * lote de asistencia y el cierre de sesion exigen no tener ninguna activa.
 */
@Service
public class AccionesDelAsistente {

	private static final Logger log = LoggerFactory.getLogger(AccionesDelAsistente.class);

	static final String SESION_REGISTER = "sesion:register";
	/** Permiso del servicio que ejecuta cada acción y cómo se dice lo que no se puede. */
	private static final Map<TipoDeAccion, String[]> PERMISO_DE = Map.of(
			TipoDeAccion.PAGO, new String[] { "cobro:register", "registrar cobros" },
			TipoDeAccion.ATENCION, new String[] { SESION_REGISTER, "registrar atenciones" },
			TipoDeAccion.LLEGADA, new String[] { "turno:manage", "registrar llegadas" },
			TipoDeAccion.ASISTENCIA_CLASE, new String[] { "asistencia:manage", "registrar asistencia" },
			TipoDeAccion.PACIENTE_ALTA, new String[] { "paciente:manage", "dar de alta pacientes" },
			TipoDeAccion.PACIENTE_EDICION, new String[] { "paciente:manage", "modificar datos de pacientes" },
			TipoDeAccion.TURNO, new String[] { "turno:manage", "dar turnos" });

	/**
	 * Las que confirmadas dos veces no graban dos veces: el cobro lleva la clave de la accion, la
	 * asistencia es idempotente por el hecho (clase, persona), la llegada tambien y el turno lleva la
	 * clave de la accion como el cobro. Solo estas se
	 * vuelven a tomar si un pedido murio con la propuesta {@code EN_CURSO}; en las demas (una atencion
	 * a medio cargar, un alta) repetir duplicaria.
	 */
	static final java.util.Set<TipoDeAccion> REPETIBLES = java.util.EnumSet.of(TipoDeAccion.PAGO,
			TipoDeAccion.ASISTENCIA_CLASE, TipoDeAccion.LLEGADA, TipoDeAccion.TURNO);

	/** Cuanto se espera antes de dar por muerto al pedido que tomo una propuesta. */
	static final java.time.Duration ABANDONO = java.time.Duration.ofMinutes(2);
	static final String TEXTO_PROPUESTA = "Entendí esto. Revisalo y confirmá.";
	static final String SIN_PERMISO = "No tenés permiso para hacer eso.";
	static final String NO_DISPONIBLE = "Eso no lo puedo cargar desde el asistente.";
	static final String YA_CONFIRMADA = "Esto ya estaba confirmado: no lo grabé de nuevo.";

	private final AsistenteAjustes ajustes;
	private final PermissionEvaluator permisos;
	private final FuncionesIaDelCentro funcionesIa;
	private final AccionesPropuestas propuestas;
	private final AuditoriaDelAsistente auditoria;
	private final Map<TipoDeAccion, AccionDelAsistente> acciones = new EnumMap<>(TipoDeAccion.class);
	private final Clock clock;
	private final JsonMapper json = JsonMapper.builder().build();

	@Autowired
	public AccionesDelAsistente(AsistenteAjustes ajustes, PermissionEvaluator permisos,
			FuncionesIaDelCentro funcionesIa, AccionesPropuestas propuestas, AuditoriaDelAsistente auditoria,
			List<AccionDelAsistente> acciones) {
		this(ajustes, permisos, funcionesIa, propuestas, auditoria, acciones, Clock.systemUTC());
	}

	AccionesDelAsistente(AsistenteAjustes ajustes, PermissionEvaluator permisos, FuncionesIaDelCentro funcionesIa,
			AccionesPropuestas propuestas, AuditoriaDelAsistente auditoria, List<AccionDelAsistente> acciones,
			Clock clock) {
		this.ajustes = ajustes;
		this.permisos = permisos;
		this.funcionesIa = funcionesIa;
		this.propuestas = propuestas;
		this.auditoria = auditoria;
		this.clock = clock;
		for (AccionDelAsistente accion : acciones) {
			if (this.acciones.put(accion.tipo(), accion) != null) {
				throw new IllegalStateException("Dos acciones del asistente para " + accion.tipo());
			}
		}
	}

	/**
	 * Arma la tarjeta de lo que el agente entendio, sin grabar nada (la herramienta {@code proponer_accion}).
	 * Lo que se dijo mal o falta lo revalida y lo marca el modulo dueño en la tarjeta; la persona la
	 * corrige o la descarta.
	 *
	 * @param actor  ya con la sede activa; el interruptor del asistente y {@code asistente:use} los
	 *               controlo el llamador
	 * @param pedido lo que el agente entendio; la persona ya resuelta a un id y su nombre del padron
	 * @return {@link Resultado#PROPUESTA} con la tarjeta, o un texto sin tarjeta (por ejemplo "no tiene
	 *         turno hoy") como {@link Resultado#RESPONDIDA}
	 */
	public RespuestaDelAsistente proponerPedido(ActorDelAsistente actor, ZoneId zona, PedidoDeAccion pedido) {
		if (!ajustes.acciones() || !puede(actor, PermissionCodes.ASISTENTE_ACCIONES)) {
			return simple(SIN_PERMISO, Resultado.SIN_PERMISO);
		}
		TipoDeAccion tipo = tipo(pedido.tipo(), actor);
		AccionDelAsistente accion = tipo == null ? null : acciones.get(tipo);
		if (accion == null) {
			return simple(NO_DISPONIBLE, Resultado.RESPONDIDA);
		}
		// El servicio de cada acción revalida su permiso, pero su rechazo (PermissionDeniedException de organization)
		// no es una AccessDeniedException: se escapaba como error y el usuario leía "No tenés permiso para usar el
		// asistente". Se mira antes, con el permiso que pide cada acción (AKINE-asistente-acciones.md §6).
		String[] requerido = PERMISO_DE.get(tipo);
		if (requerido != null && !puede(actor, requerido[0])) {
			return simple("No tenés permiso para " + requerido[1] + ".", Resultado.SIN_PERMISO);
		}
		ZoneId enLaSede = zona != null ? zona : pedido.zona();
		LocalDate hoy = pedido.hoy() != null ? pedido.hoy() : LocalDate.now(clock.withZone(enLaSede));
		PedidoDeAccion completo = new PedidoDeAccion(tipo, pedido.personaId(), pedido.personaNombre(),
				pedido.clase(), pedido.modoAsistencia(), pedido.nombres(), pedido.monto(), pedido.medio(),
				pedido.practicas(), pedido.datos(), pedido.frase() == null ? "" : pedido.frase().strip(), hoy, enLaSede,
				pedido.turno());
		PropuestaDeAccion propuesta;
		try {
			propuesta = accion.preparar(actor, completo);
		}
		catch (AccessDeniedException e) {
			return simple(SIN_PERMISO, Resultado.SIN_PERMISO);
		}
		if (propuesta.sinTarjeta() != null || propuesta.tarjeta() == null) {
			return simple(Objects.requireNonNullElse(propuesta.sinTarjeta(), NO_DISPONIBLE), Resultado.RESPONDIDA);
		}
		Instant ahora = Instant.now(clock);
		Instant venceEn = ahora.plus(ajustes.vigenciaDeAccion());
		long id = propuestas.guardar(AccionPropuesta.nueva(actor.organizationId(), actor.consultorioId(),
				actor.accountId(), tipo, propuesta.referencias(), ahora, venceEn));
		auditar("ASISTENTE_ACCION_PROPUESTA", actor, id, tipo, propuesta.referencias());
		String texto = propuesta.titulo() == null || propuesta.titulo().isBlank() ? TEXTO_PROPUESTA
				: "Entendí esto: " + propuesta.titulo() + ". Revisalo y confirmá.";
		return new RespuestaDelAsistente(texto, Interpretacion.FUERA_DE_ALCANCE, List.of(),
				List.of(), null, List.of(), Resultado.PROPUESTA, null, new AccionParaConfirmar(id, tipo,
						propuesta.titulo(), venceEn, propuesta.tarjeta(), propuesta.avisos(), propuesta.bloqueos()));
	}

	/**
	 * Graba lo que la persona confirmo. Confirmar dos veces no graba de nuevo: la segunda devuelve
	 * {@code CONFIRMADA} con el mismo enlace y los mismos ids, y un texto que lo dice.
	 *
	 * @throws AccionesDeshabilitadasException con el interruptor apagado (409)
	 * @throws AccessDeniedException sin contexto o sin {@code asistente:acciones} (403)
	 * @throws AccionNoEncontradaException si no existe o es de otra cuenta, sede u organizacion (404)
	 * @throws AccionInvalidaException si la tarjeta no es la de la propuesta (400)
	 * @throws AccionNoVigenteException si vencio, se descarto o la esta confirmando otro pedido (409)
	 */
	public ResultadoDeAccion confirmar(ActorDelAsistente actor, long consultorioId, long accionId, Tarjeta tarjeta) {
		ActorDelAsistente enLaSede = exigirAcceso(actor, consultorioId);
		AccionPropuesta fila = buscar(enLaSede, accionId);
		if (tarjeta == null || !tarjeta.esDe(fila.tipo())
				|| !Objects.equals(fila.referencias().get(PropuestaDeAccion.PERSONA), tarjeta.persona())) {
			throw new AccionInvalidaException();
		}
		AccionDelAsistente accion = acciones.get(fila.tipo());
		if (accion == null) {
			throw new AccionNoVigenteException();
		}
		Instant ahora = Instant.now(clock);
		if (!propuestas.tomar(accionId, ahora, REPETIBLES.contains(fila.tipo()) ? ahora.minus(ABANDONO) : null)) {
			AccionPropuesta actual = buscar(enLaSede, accionId);
			if (actual.estado() == AccionPropuesta.Estado.CONFIRMADA && actual.resultado() != null) {
				// La fila guarda solo ids (§5.4): el texto de la primera vez no esta, y no hace falta.
				ResultadoDeAccion guardado = json.readValue(actual.resultado(), ResultadoDeAccion.class);
				return ResultadoDeAccion.confirmada(YA_CONFIRMADA, guardado.enlace(), guardado.referencias());
			}
			throw new AccionNoVigenteException();
		}
		ResultadoDeAccion resultado;
		try {
			resultado = accion.ejecutar(enLaSede, accionId, tarjeta);
		}
		catch (AccessDeniedException e) {
			resultado = ResultadoDeAccion.rechazada(SIN_PERMISO);
		}
		catch (RuntimeException e) {
			// No se sabe si llego a grabar algo: la propuesta se suelta y cada accion es idempotente por
			// su cuenta donde la operacion lo permite (la clave del cobro, la de la sesion sin turno).
			propuestas.soltar(accionId);
			log.warn("La accion {} del asistente fallo al ejecutar: {}", fila.tipo(), e.getClass().getSimpleName());
			throw e;
		}
		if (resultado.fueConfirmada()) {
			// Sin el texto ni los detalles: nombran a la persona, y la fila no guarda textos (§5.4).
			try {
				propuestas.confirmar(accionId, json.writeValueAsString(ResultadoDeAccion.confirmada(null,
						resultado.enlace(), resultado.referencias())), Instant.now(clock));
			}
			catch (RuntimeException e) {
				// Ya se grabo: el usuario recibe su resultado igual. La fila queda EN_CURSO; si la accion es
				// repetible se puede volver a tomar y la clave de idempotencia evita la segunda escritura.
				log.warn("La accion {} se grabo pero no se pudo marcar confirmada: {}", fila.tipo(),
						e.getClass().getSimpleName());
			}
			auditar("ASISTENTE_ACCION_CONFIRMADA", enLaSede, accionId, fila.tipo(), resultado.referencias());
		}
		else {
			propuestas.soltar(accionId);
			auditar("ASISTENTE_ACCION_RECHAZADA", enLaSede, accionId, fila.tipo(), fila.referencias());
		}
		return resultado;
	}

	/** Descarta una propuesta. Descartar una que ya no esta propuesta no hace nada. */
	public void descartar(ActorDelAsistente actor, long consultorioId, long accionId) {
		ActorDelAsistente enLaSede = exigirAcceso(actor, consultorioId);
		AccionPropuesta fila = buscar(enLaSede, accionId);
		if (propuestas.descartar(accionId, Instant.now(clock))) {
			auditar("ASISTENTE_ACCION_DESCARTADA", enLaSede, accionId, fila.tipo(), fila.referencias());
		}
	}

	private ActorDelAsistente exigirAcceso(ActorDelAsistente actor, long consultorioId) {
		if (!ajustes.enabled() || !ajustes.acciones()) {
			throw new AccionesDeshabilitadasException();
		}
		if (actor.organizationId() == null) {
			throw new AccessDeniedException("La operacion requiere una organizacion en contexto");
		}
		if (!funcionesIa.prendida(actor.organizationId(), FuncionIa.ASISTENTE)) {
			throw new AccionesDeshabilitadasException();
		}
		ActorDelAsistente enLaSede = new ActorDelAsistente(actor.accountId(), actor.platformAdmin(),
				actor.organizationId(), consultorioId, actor.roleCode());
		if (!puede(enLaSede, PermissionCodes.ASISTENTE_ACCIONES)) {
			throw new AccessDeniedException("Permiso requerido: " + PermissionCodes.ASISTENTE_ACCIONES);
		}
		return enLaSede;
	}

	private AccionPropuesta buscar(ActorDelAsistente actor, long accionId) {
		return propuestas.buscar(accionId, actor.organizationId(), actor.consultorioId(), actor.accountId())
				.orElseThrow(AccionNoEncontradaException::new);
	}

	/** Quien no puede registrar una sesion y cuenta una atencion, registra la llegada (§6.4). */
	private TipoDeAccion tipo(TipoDeAccion pedido, ActorDelAsistente actor) {
		return pedido == TipoDeAccion.ATENCION && !puede(actor, SESION_REGISTER) ? TipoDeAccion.LLEGADA : pedido;
	}

	/** Las que hablan de una persona ya registrada: el pedido trae su id. */
	static boolean usaPersona(TipoDeAccion tipo) {
		return tipo == TipoDeAccion.PAGO || tipo == TipoDeAccion.ATENCION || tipo == TipoDeAccion.LLEGADA
				|| tipo == TipoDeAccion.PACIENTE_EDICION || tipo == TipoDeAccion.TURNO;
	}

	private boolean puede(ActorDelAsistente actor, String permiso) {
		return permisos.evaluate(new PermissionQuery(actor.accountId(), permiso, actor.organizationId(),
				actor.consultorioId(), null, Instant.now(clock))).granted();
	}

	private static RespuestaDelAsistente simple(String texto, Resultado resultado) {
		return new RespuestaDelAsistente(texto, Interpretacion.FUERA_DE_ALCANCE, List.of(), List.of(), null,
				List.of(), resultado);
	}

	/** Tipo e ids. Sin la frase ni nada de la tarjeta: pueden traer nombres y la nota clinica. */
	private void auditar(String evento, ActorDelAsistente actor, long accionId, TipoDeAccion tipo,
			Map<String, Long> ids) {
		Map<String, String> detalles = new LinkedHashMap<>();
		detalles.put("accionId", String.valueOf(accionId));
		detalles.put("tipo", tipo.name());
		ids.forEach((clave, valor) -> detalles.put(clave, String.valueOf(valor)));
		auditoria.registrarAccion(evento, actor.organizationId(), actor.consultorioId(), actor.accountId(), detalles);
	}
}
