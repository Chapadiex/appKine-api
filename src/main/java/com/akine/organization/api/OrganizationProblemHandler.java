package com.akine.organization.api;

import com.akine.platform.spi.problem.ProblemType;
import com.akine.organization.application.CampoInvalidoException;
import com.akine.organization.application.ConsultorioAltaEnCursoException;
import com.akine.organization.application.GeocodificadorNoDisponibleException;
import com.akine.organization.application.TipoDeCambioNoDisponibleException;
import com.akine.organization.application.IdempotencyKeyConflictException;
import com.akine.organization.application.PlanNotFoundException;
import com.akine.organization.domain.exception.ConsultorioHasActiveReferencesException;
import com.akine.organization.domain.exception.ConsultorioInactiveException;
import com.akine.organization.domain.exception.ConsultorioNameTakenException;
import com.akine.organization.domain.exception.ConsultorioNotAccessibleException;
import com.akine.organization.domain.exception.ContextNotAuthorizedException;
import com.akine.organization.domain.exception.LastConsultorioException;
import com.akine.organization.domain.exception.FounderRevocationNotAllowedException;
import com.akine.organization.domain.exception.GrantAlreadyActiveException;
import com.akine.organization.domain.exception.LastAdminException;
import com.akine.organization.domain.exception.MembershipAlreadyExistsException;
import com.akine.organization.domain.exception.MembershipNotAccessibleException;
import com.akine.organization.domain.exception.MembershipNotActiveException;
import com.akine.organization.domain.exception.PermisoNoOtorgableAlRolException;
import com.akine.organization.domain.exception.PermissionDeniedException;
import com.akine.organization.domain.exception.PlatformRoleNotFoundException;
import com.akine.organization.domain.exception.SelfRevokeNotAllowedException;
import com.akine.organization.domain.exception.SupportAccessNotFoundException;
import com.akine.organization.domain.exception.UnknownPermissionCodeException;
import com.akine.organization.domain.exception.PlantillaDeRolInvalidaException;
import com.akine.organization.domain.exception.FeatureNotAvailableException;
import com.akine.organization.domain.exception.CobroNoAdmitidoException;
import com.akine.organization.domain.exception.InvalidSubscriptionTransitionException;
import com.akine.organization.domain.exception.OrganizationNotFoundException;
import com.akine.organization.domain.exception.OrganizationSlugInvalidException;
import com.akine.organization.domain.exception.OrganizationSlugTakenException;
import com.akine.organization.domain.exception.PlanLimitExceededException;
import com.akine.organization.domain.exception.ServicioNoContratadoException;
import com.akine.organization.domain.exception.ClaveDeAnthropicInvalidaException;
import com.akine.organization.domain.exception.ClaveDeIaNoCargadaException;
import com.akine.organization.domain.exception.ClaveNoVerificadaException;
import com.akine.organization.domain.exception.DemasiadasVerificacionesException;
import com.akine.organization.domain.exception.IaModalidadNoPermiteClaveException;
import com.akine.organization.domain.exception.IaNoIncluidaException;
import com.akine.organization.domain.exception.IaSinWorkspaceException;
import com.akine.platform.spi.modelo.agente.AdminDeAnthropicException;
import com.akine.organization.domain.exception.PedidoDeCambioDePlanNotFoundException;
import com.akine.organization.domain.exception.PedidoDePlanPendienteException;
import com.akine.organization.domain.exception.PedidoExcedeLimitesException;
import com.akine.organization.domain.exception.PedidoSinCambiosException;
import com.akine.organization.domain.exception.DebitoAutomaticoNotFoundException;
import com.akine.organization.domain.exception.IntentoDePagoNotFoundException;
import com.akine.organization.domain.exception.IntentoNoARevisarException;
import com.akine.organization.spi.CompraNoReintentableException;
import com.akine.organization.domain.exception.PagoDevueltoEnMercadoPagoException;
import com.akine.organization.domain.exception.DebitoAutomaticoActivoException;
import com.akine.organization.domain.exception.DebitoAutomaticoYaActivoException;
import com.akine.organization.domain.exception.PagoEnCursoException;
import com.akine.organization.domain.exception.PagoNoAdmitidoException;
import com.akine.organization.domain.exception.PagoNoDisponibleException;
import com.akine.organization.domain.exception.PrecioNoDefinidoException;
import com.akine.organization.domain.exception.SolicitudDePruebaNotFoundException;
import com.akine.organization.domain.exception.SubscriptionSuspendedException;
import com.akine.organization.domain.exception.TerminosDelPedidoException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.URI;
import java.util.Map;

/**
 * Traduccion de las excepciones de dominio de {@code organization} a Problem Details.
 *
 * <h2>Por que no esta en {@code GlobalExceptionHandler}</h2>
 * <b>No es duplicacion: es la unica ubicacion legal.</b> {@code GlobalExceptionHandler} vive en
 * {@code platform}, que es el modulo base. Mapear ahi estas excepciones exige importarlas, y eso
 * crea una dependencia {@code platform -> organization} que cierra un ciclo —{@code organization}
 * ya depende de {@code platform.spi} para la auditoria y el contexto de tenant—. Verificado
 * contra {@code ModuleArchitectureTest}: rompe {@code modulos_solo_se_alcanzan_por_su_spi} y
 * {@code sin_ciclos_entre_modulos}.
 * <p>Lo que se comparte con {@code platform} es lo que importa: la <b>convencion</b>. Mismo
 * formato RFC 7807, mismos {@code type} bajo {@code https://akine.app/problems/}, misma regla de
 * no filtrar nada interno. Cada modulo funcional que agregue excepciones propias hace lo mismo
 * en su propio {@code api}.
 *
 * <h2>Orden</h2>
 * {@code HIGHEST_PRECEDENCE} es obligatorio, no cosmetico. {@code GlobalExceptionHandler} tiene
 * un manejador de {@code Exception} como red de contencion, y Spring resuelve por advice antes
 * que por especificidad: si el advice global se consultara primero, se tragaria estas
 * excepciones y las devolveria como 500. Con este orden, lo especifico gana y la red de
 * contencion sigue siendo lo ultimo.
 *
 * <h2>Que se publica y que no</h2>
 * Ninguna respuesta lleva nombres de clase, paquetes, SQL ni stack traces. Los errores de limite
 * de plan SI llevan el limite y el uso actual: es lo que el cliente necesita para decirle al
 * usuario que le falta y ofrecerle un upgrade con sentido, y no revela nada de otros tenants ni
 * de la implementacion.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class OrganizationProblemHandler {

	private static final Logger log = LoggerFactory.getLogger(OrganizationProblemHandler.class);

	private static final URI NOT_FOUND = ProblemType.NOT_FOUND.uri();
	private static final URI INVALID_SUBSCRIPTION_TRANSITION =
			ProblemType.INVALID_SUBSCRIPTION_TRANSITION.uri();
	private static final URI PLAN_LIMIT_EXCEEDED =
			ProblemType.PLAN_LIMIT_EXCEEDED.uri();
	private static final URI FEATURE_NOT_AVAILABLE =
			ProblemType.FEATURE_NOT_AVAILABLE.uri();
	private static final URI SUBSCRIPTION_SUSPENDED =
			ProblemType.SUBSCRIPTION_SUSPENDED.uri();
	private static final URI ORGANIZATION_SLUG_TAKEN =
			ProblemType.ORGANIZATION_SLUG_TAKEN.uri();
	private static final URI IDEMPOTENCY_KEY_CONFLICT =
			ProblemType.IDEMPOTENCY_KEY_CONFLICT.uri();
	private static final URI FORBIDDEN = ProblemType.FORBIDDEN.uri();
	private static final URI LAST_ADMIN_REQUIRED =
			ProblemType.LAST_ADMIN_REQUIRED.uri();
	private static final URI SELF_REVOKE_NOT_ALLOWED =
			ProblemType.SELF_REVOKE_NOT_ALLOWED.uri();
	private static final URI MEMBERSHIP_NOT_ACTIVE =
			ProblemType.MEMBERSHIP_NOT_ACTIVE.uri();
	private static final URI MEMBERSHIP_ALREADY_EXISTS =
			ProblemType.MEMBERSHIP_ALREADY_EXISTS.uri();
	private static final URI GRANT_ALREADY_ACTIVE =
			ProblemType.GRANT_ALREADY_ACTIVE.uri();
	private static final URI PERMISO_NO_OTORGABLE_AL_ROL =
			ProblemType.PERMISO_NO_OTORGABLE_AL_ROL.uri();
	private static final URI VALIDATION_ERROR =
			ProblemType.VALIDATION_ERROR.uri();
	private static final URI CONFLICT = ProblemType.CONFLICT.uri();
	private static final URI CONSULTORIO_NAME_TAKEN =
			ProblemType.CONSULTORIO_NAME_TAKEN.uri();
	private static final URI CONSULTORIO_INACTIVE =
			ProblemType.CONSULTORIO_INACTIVE.uri();
	private static final URI CONSULTORIO_ALREADY_INACTIVE =
			ProblemType.CONSULTORIO_ALREADY_INACTIVE.uri();
	private static final URI LAST_CONSULTORIO_REQUIRED =
			ProblemType.LAST_CONSULTORIO_REQUIRED.uri();
	private static final URI CONSULTORIO_HAS_ACTIVE_REFERENCES =
			ProblemType.CONSULTORIO_HAS_ACTIVE_REFERENCES.uri();
	private static final URI MISSING_TENANT_CONTEXT =
			ProblemType.MISSING_TENANT_CONTEXT.uri();
	private static final URI GEOCODIFICADOR_NO_DISPONIBLE =
			ProblemType.GEOCODIFICADOR_NO_DISPONIBLE.uri();
	private static final URI TIPO_DE_CAMBIO_NO_DISPONIBLE =
			ProblemType.TIPO_DE_CAMBIO_NO_DISPONIBLE.uri();

	/**
	 * Organizacion inexistente, dada de baja, o de otro tenant.
	 *
	 * <p><b>Los tres casos responden lo mismo, a proposito.</b> Distinguirlos permitiria
	 * enumerar los clientes del SaaS probando ids consecutivos: bastaria comparar 403 contra 404
	 * para saber cuales existen. Para quien no tiene acceso, el recurso no existe.
	 */
	@ExceptionHandler(SolicitudDePruebaNotFoundException.class)
	public ProblemDetail handleSolicitudDePruebaNotFound(SolicitudDePruebaNotFoundException exception) {
		return noEncontrado();
	}

	@ExceptionHandler(com.akine.organization.domain.exception.CobroNoAnulableException.class)
	public ProblemDetail handleCobroNoAnulable(com.akine.organization.domain.exception.CobroNoAnulableException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
		problem.setTitle("El cobro no se puede anular");
		problem.setType(CONFLICT);
		return problem;
	}

	@ExceptionHandler(com.akine.organization.domain.exception.AjusteDeContratacionNotFoundException.class)
	public ProblemDetail handleAjusteNotFound(
			com.akine.organization.domain.exception.AjusteDeContratacionNotFoundException exception) {
		return noEncontrado();
	}

	@ExceptionHandler(PedidoDeCambioDePlanNotFoundException.class)
	public ProblemDetail handlePedidoDeCambioDePlanNotFound(PedidoDeCambioDePlanNotFoundException exception) {
		return noEncontrado();
	}

	/** Falta el precio de algo contratado: se publica cual, para que la plataforma sepa que cargar. */
	@ExceptionHandler(PrecioNoDefinidoException.class)
	public ProblemDetail handlePrecioNoDefinido(PrecioNoDefinidoException exception) {
		if (exception.faltaTipoDeCambio()) {
			ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
					"Todavia no hay tipo de cambio cargado: los precios estan en dolares y se cobran en pesos.");
			problem.setTitle("Precio no definido");
			problem.setType(ProblemType.PRECIO_NO_DEFINIDO.uri());
			problem.setProperty("falta", "TIPO_DE_CAMBIO");
			return problem;
		}
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
				"Todavia no hay precio cargado para lo que contrato el centro.");
		problem.setTitle("Precio no definido");
		problem.setType(ProblemType.PRECIO_NO_DEFINIDO.uri());
		problem.setProperty("falta", "PRECIO");
		problem.setProperty("concepto", exception.getConcepto().name());
		if (exception.getCodigo() != null) {
			problem.setProperty("codigo", exception.getCodigo());
		}
		if (exception.getServicios() != null) {
			problem.setProperty("servicios", exception.getServicios().name());
		}
		return problem;
	}

	/** Intento de pago inexistente, de otro centro, o pago en linea apagado: 404 igual. */
	@ExceptionHandler(IntentoDePagoNotFoundException.class)
	public ProblemDetail handleIntentoDePagoNotFound(IntentoDePagoNotFoundException exception) {
		return noEncontrado();
	}

	@ExceptionHandler(DebitoAutomaticoNotFoundException.class)
	public ProblemDetail handleDebitoNotFound(DebitoAutomaticoNotFoundException exception) {
		return noEncontrado();
	}

	/** La plataforma quiso resolver un pago que ya no esta a revisar (otro admin o una notificacion llego antes). */
	@ExceptionHandler(IntentoNoARevisarException.class)
	public ProblemDetail handleIntentoNoARevisar(IntentoNoARevisarException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
		problem.setTitle("El pago ya no esta a revisar");
		problem.setType(ProblemType.CONFLICT.uri());
		return problem;
	}

	/**
	 * Accion de la bandeja que no aplica a esa compra directa (tramo B): reintentar el alta de algo que
	 * no es una compra, esta cerrada o no tiene pago; o registrar el cobro de una compra sin centro.
	 */
	@ExceptionHandler(CompraNoReintentableException.class)
	public ProblemDetail handleCompraNoReintentable(CompraNoReintentableException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
		problem.setTitle("Accion no disponible para esta compra");
		problem.setType(ProblemType.CONFLICT.uri());
		return problem;
	}

	/** El pago a revisar ya fue devuelto en Mercado Pago: no hay plata para registrar el cobro. */
	@ExceptionHandler(PagoDevueltoEnMercadoPagoException.class)
	public ProblemDetail handlePagoDevuelto(PagoDevueltoEnMercadoPagoException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
		problem.setTitle("Pago devuelto en Mercado Pago");
		problem.setType(ProblemType.CONFLICT.uri());
		return problem;
	}

	/** Suscripcion frenada por la plataforma: la pantalla dice "comunicate con AKINE". */
	@ExceptionHandler(PagoNoAdmitidoException.class)
	public ProblemDetail handlePagoNoAdmitido(PagoNoAdmitidoException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
		problem.setTitle("Pago no admitido");
		problem.setType(ProblemType.PAGO_NO_ADMITIDO.uri());
		problem.setProperty("estado", exception.getStatus().name());
		return problem;
	}

	@ExceptionHandler(DebitoAutomaticoYaActivoException.class)
	public ProblemDetail handleDebitoYaActivo(DebitoAutomaticoYaActivoException exception) {
		return conflicto(exception, "Pago automático ya activo", ProblemType.DEBITO_AUTOMATICO_YA_ACTIVO);
	}

	@ExceptionHandler(DebitoAutomaticoActivoException.class)
	public ProblemDetail handleDebitoActivo(DebitoAutomaticoActivoException exception) {
		return conflicto(exception, "Pago automático activo", ProblemType.DEBITO_AUTOMATICO_ACTIVO);
	}

	@ExceptionHandler(PagoEnCursoException.class)
	public ProblemDetail handlePagoEnCurso(PagoEnCursoException exception) {
		return conflicto(exception, "Pago en curso", ProblemType.PAGO_EN_CURSO);
	}

	private static ProblemDetail conflicto(RuntimeException exception, String titulo, ProblemType tipo) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
		problem.setTitle(titulo);
		problem.setType(tipo.uri());
		return problem;
	}

	/** Mercado Pago no respondio: el detalle tecnico queda en el log y en el intento, no aca. */
	@ExceptionHandler(PagoNoDisponibleException.class)
	public ProblemDetail handlePagoNoDisponible(PagoNoDisponibleException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY,
				"El pago en linea no esta disponible en este momento. Reintenta en unos minutos.");
		problem.setTitle("Pago no disponible");
		problem.setType(ProblemType.PAGO_NO_DISPONIBLE.uri());
		return problem;
	}

	/** Ya hay un pedido de cambio de plan esperando respuesta: el centro lo ve o lo cancela. */
	@ExceptionHandler(PedidoDePlanPendienteException.class)
	public ProblemDetail handlePedidoDePlanPendiente(PedidoDePlanPendienteException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
		problem.setTitle("Pedido de cambio de plan pendiente");
		problem.setType(ProblemType.PEDIDO_DE_PLAN_PENDIENTE.uri());
		return problem;
	}

	/** El centro supera los topes del plan pedido: se publica cuanto, para que sepa que ajustar. */
	@ExceptionHandler(PedidoExcedeLimitesException.class)
	public ProblemDetail handlePedidoExcedeLimites(PedidoExcedeLimitesException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
				"El centro tiene mas sedes o profesionales de los que permite el plan pedido. Tiene que "
						+ "cerrar sedes o dar de baja profesionales antes de que se apruebe.");
		problem.setTitle("El centro supera los topes del plan pedido");
		problem.setType(ProblemType.PEDIDO_EXCEDE_LIMITES.uri());
		problem.setProperty("excesos", exception.getExcesos().stream()
				.map(e -> Map.of("limitCode", e.limitCode().name(), "tope", e.tope(), "uso", e.uso()))
				.toList());
		return problem;
	}

	/** Lo pedido es lo que el centro ya tiene: no hay nada que aprobar. */
	@ExceptionHandler(PedidoSinCambiosException.class)
	public ProblemDetail handlePedidoSinCambios(PedidoSinCambiosException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
		problem.setTitle("El pedido no cambia nada");
		problem.setType(ProblemType.PEDIDO_SIN_CAMBIOS.uri());
		return problem;
	}

	/** El pedido de prueba no acepto los terminos vigentes: 400 con el campo, como el alta. */
	@ExceptionHandler(TerminosDelPedidoException.class)
	public ProblemDetail handleTerminosDelPedido(TerminosDelPedidoException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.BAD_REQUEST, "La solicitud contiene campos invalidos");
		problem.setTitle("Error de validacion");
		problem.setType(VALIDATION_ERROR);
		problem.setProperty("errors", Map.of(exception.getCampo(), exception.getMessage()));
		return problem;
	}

	@ExceptionHandler(OrganizationNotFoundException.class)
	public ProblemDetail handleOrganizationNotFound(OrganizationNotFoundException exception) {
		log.debug("Organizacion no accesible: organizationId={}", exception.getOrganizationId());
		return noEncontrado();
	}

	/**
	 * Contexto de trabajo no autorizado para la cuenta.
	 *
	 * <p>Tambien 404 y no 403, por el mismo motivo: responder "prohibido" confirmaria que esa
	 * organizacion o ese consultorio existen. El id pedido va al log, nunca a la respuesta.
	 */
	@ExceptionHandler(ContextNotAuthorizedException.class)
	public ProblemDetail handleContextNotAuthorized(ContextNotAuthorizedException exception) {
		log.info("Contexto no autorizado: accountId={} organizationId={} consultorioId={}",
				exception.getAccountId(),
				exception.getOrganizationId(),
				exception.getConsultorioId());
		return noEncontrado();
	}

	/**
	 * Plan inexistente o ya no contratable.
	 *
	 * <p>Un plan retirado del catalogo se responde igual que uno que nunca existio: para quien
	 * intenta contratarlo, la diferencia no cambia nada de lo que puede hacer.
	 */
	@ExceptionHandler(PlanNotFoundException.class)
	public ProblemDetail handlePlanNotFound(PlanNotFoundException exception) {
		log.debug("Plan no contratable: planCode={}", exception.getPlanCode());
		return noEncontrado();
	}

	/**
	 * Salto que la maquina de estados de la suscripcion no admite.
	 *
	 * <p>Se publican los estados origen y destino porque el cliente los envio o los conoce: no
	 * es informacion nueva, y sin ellos el mensaje seria inaccionable. Repetir el estado actual
	 * cuenta como transicion invalida: no es un no-op silencioso.
	 */
	@ExceptionHandler(InvalidSubscriptionTransitionException.class)
	public ProblemDetail handleInvalidTransition(InvalidSubscriptionTransitionException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"La suscripcion no admite pasar de " + exception.getFrom()
						+ " a " + exception.getTo() + ".");
		problem.setTitle("Transicion de suscripcion no permitida");
		problem.setType(INVALID_SUBSCRIPTION_TRANSITION);
		problem.setProperty("fromStatus", exception.getFrom());
		problem.setProperty("toStatus", exception.getTo());
		return problem;
	}

	/**
	 * Alta rechazada por un limite del plan contratado.
	 *
	 * <p>Se publican el limite y el uso actual deliberadamente: sin ellos el cliente no puede
	 * decirle al usuario que le falta ni ofrecerle el plan que lo resuelve. Son datos del propio
	 * tenant y no revelan nada de la implementacion.
	 */
	@ExceptionHandler(PlanLimitExceededException.class)
	public ProblemDetail handlePlanLimitExceeded(PlanLimitExceededException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"Alcanzo el limite del plan contratado para " + exception.getLimitCode() + ".");
		problem.setTitle("Limite del plan alcanzado");
		problem.setType(PLAN_LIMIT_EXCEEDED);
		problem.setProperty("limitCode", exception.getLimitCode());
		problem.setProperty("limitValue", exception.getLimitValue());
		problem.setProperty("currentUsage", exception.getCurrentUsage());
		return problem;
	}

	/** Funcionalidad no incluida en el plan vigente. Se publica cual, para poder ofrecer upgrade. */
	// --- IA por plan (docs/diseno/AKINE-ia-con-key-propia.md) ----------------------------------------

	/** Cargar, borrar o probar la clave de Anthropic sin tener IA propia: 409. */
	@ExceptionHandler(IaModalidadNoPermiteClaveException.class)
	public ProblemDetail handleIaModalidadNoPermiteClave(IaModalidadNoPermiteClaveException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
		problem.setTitle("El nivel de IA del centro no permite cargar una clave");
		problem.setType(ProblemType.IA_MODALIDAD_NO_PERMITE_CLAVE.uri());
		problem.setProperty("nivelIa", exception.getNivelIa().name());
		return problem;
	}

	/** La plataforma solo opera la IA de un centro con IA integrada: 409. */
	@ExceptionHandler(IaNoIncluidaException.class)
	public ProblemDetail handleIaNoIncluida(IaNoIncluidaException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
		problem.setTitle("El centro no tiene IA integrada");
		problem.setType(ProblemType.IA_NO_INCLUIDA.uri());
		problem.setProperty("nivelIa", exception.getNivelIa().name());
		return problem;
	}

	@ExceptionHandler(IaSinWorkspaceException.class)
	public ProblemDetail handleIaSinWorkspace(IaSinWorkspaceException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
		problem.setTitle("Workspace de Anthropic del centro");
		problem.setType(ProblemType.CONFLICT.uri());
		return problem;
	}

	/** Admin API de Anthropic sin configurar (409), rechazada o con un pedido invalido (502) o sin respuesta (503). */
	@ExceptionHandler(AdminDeAnthropicException.class)
	public ProblemDetail handleAdminDeAnthropic(AdminDeAnthropicException exception) {
		HttpStatus status = switch (exception.getMotivo()) {
			case NO_CONFIGURADA -> HttpStatus.CONFLICT;
			case RECHAZADA, NO_ENCONTRADO, PEDIDO_INVALIDO -> HttpStatus.BAD_GATEWAY;
			case SIN_RESPUESTA -> HttpStatus.SERVICE_UNAVAILABLE;
		};
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, exception.getMessage());
		problem.setTitle("Admin API de Anthropic");
		problem.setType(ProblemType.ADMIN_DE_ANTHROPIC.uri());
		problem.setProperty("motivo", exception.getMotivo().name());
		return problem;
	}

	@ExceptionHandler(ClaveDeIaNoCargadaException.class)
	public ProblemDetail handleClaveDeIaNoCargada(ClaveDeIaNoCargadaException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
		problem.setTitle("El centro no cargo su clave");
		problem.setType(ProblemType.CONFLICT.uri());
		return problem;
	}

	/** Una clave que no es de API o que Anthropic rechaza. El mensaje nunca incluye la clave. */
	@ExceptionHandler(ClaveDeAnthropicInvalidaException.class)
	public ProblemDetail handleClaveDeAnthropicInvalida(ClaveDeAnthropicInvalidaException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
		problem.setTitle("Clave de Anthropic invalida");
		problem.setType(ProblemType.VALIDATION_ERROR.uri());
		return problem;
	}

	@ExceptionHandler(ClaveNoVerificadaException.class)
	public ProblemDetail handleClaveNoVerificada(ClaveNoVerificadaException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
				exception.getMessage());
		problem.setTitle("No se pudo verificar la clave");
		problem.setType(ProblemType.CLAVE_NO_VERIFICADA.uri());
		return problem;
	}

	@ExceptionHandler(DemasiadasVerificacionesException.class)
	public ProblemDetail handleDemasiadasVerificaciones(DemasiadasVerificacionesException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS,
				exception.getMessage());
		problem.setTitle("Demasiados intentos");
		problem.setType(ProblemType.RATE_LIMITED.uri());
		return problem;
	}

	/**
	 * El centro no contrato el servicio o el adicional (18/11/2026). Mismo {@code type} que una
	 * funcionalidad fuera del plan, con la propiedad {@code servicio}.
	 */
	@ExceptionHandler(com.akine.organization.spi.NivelesDeIaExcluyentesException.class)
	public ProblemDetail handleNivelesDeIaExcluyentes(com.akine.organization.spi.NivelesDeIaExcluyentesException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
		problem.setTitle("Niveles de IA excluyentes");
		problem.setType(ProblemType.IA_NIVELES_EXCLUYENTES.uri());
		return problem;
	}

	@ExceptionHandler(ServicioNoContratadoException.class)
	public ProblemDetail handleServicioNoContratado(ServicioNoContratadoException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				exception.isSoloLectura()
						? "El centro dejo de tener " + exception.getContratable()
								+ ": se puede consultar pero no cargar ni cambiar. Para volver a usarlo, pedi sumarlo"
								+ " en Suscripcion."
						: "El centro no tiene contratado " + exception.getContratable()
								+ ". Se suma desde la plataforma.");
		problem.setProperty("soloLectura", exception.isSoloLectura());
		problem.setTitle("Servicio no contratado");
		problem.setType(FEATURE_NOT_AVAILABLE);
		problem.setProperty("servicio", exception.getContratable());
		return problem;
	}

	@ExceptionHandler(FeatureNotAvailableException.class)
	public ProblemDetail handleFeatureNotAvailable(FeatureNotAvailableException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"La funcionalidad " + exception.getFeatureCode()
						+ " no esta incluida en el plan contratado.");
		problem.setTitle("Funcionalidad no incluida en el plan");
		problem.setType(FEATURE_NOT_AVAILABLE);
		problem.setProperty("featureCode", exception.getFeatureCode());
		return problem;
	}

	/**
	 * Mutacion de negocio bloqueada porque la suscripcion no esta activa.
	 *
	 * <p>409 y no 403: el actor tiene el permiso, lo que no esta habilitado es el estado del
	 * tenant. Y suspender bloquea, jamas destruye: las lecturas y la administracion de la
	 * suscripcion siguen disponibles —son las que hacen falta para salir de la suspension—.
	 */
	@ExceptionHandler(SubscriptionSuspendedException.class)
	public ProblemDetail handleSubscriptionSuspended(SubscriptionSuspendedException exception) {
		log.info("Mutacion bloqueada por suscripcion no activa: organizationId={}",
				exception.getOrganizationId());

		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"La suscripcion de la organizacion no esta activa: se permiten lecturas y "
						+ "administracion, no mutaciones de negocio.");
		problem.setTitle("Suscripcion suspendida");
		problem.setType(SUBSCRIPTION_SUSPENDED);
		return problem;
	}

	/**
	 * Cobro sobre una suscripcion SUSPENDIDA o CANCELADA guardada (19/11/2026). Mismo {@code type}
	 * que la suscripcion no activa, con el estado en {@code subscriptionStatus}: la salida es reactivarla
	 * primero por la transicion de siempre.
	 */
	@ExceptionHandler(CobroNoAdmitidoException.class)
	public ProblemDetail handleCobroNoAdmitido(CobroNoAdmitidoException exception) {
		log.info("Cobro rechazado por suscripcion {}: organizationId={}",
				exception.getStatus(), exception.getOrganizationId());
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"La suscripcion esta " + exception.getStatus()
						+ ": primero se reactiva y despues se registra el cobro.");
		problem.setTitle("La suscripcion no admite cobros");
		problem.setType(SUBSCRIPTION_SUSPENDED);
		problem.setProperty("subscriptionStatus", exception.getStatus());
		return problem;
	}

	/**
	 * La misma clave de idempotencia se reuso con un contenido distinto.
	 *
	 * <p>Es un error del cliente y no un reintento: una clave identifica UN intento. Aceptarlo
	 * ejecutaria una operacion distinta bajo la promesa de que era la misma. La clave no se
	 * devuelve en el cuerpo —el cliente ya la tiene— y si se registra en el log, que es donde
	 * sirve para investigar.
	 */
	@ExceptionHandler(IdempotencyKeyConflictException.class)
	public ProblemDetail handleIdempotencyConflict(IdempotencyKeyConflictException exception) {
		log.warn("Clave de idempotencia reusada con contenido distinto: idempotencyKey={}",
				exception.getIdempotencyKey());

		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"La clave de idempotencia ya fue usada para una solicitud con otro contenido. "
						+ "Use una clave nueva o reenvie la solicitud original.");
		problem.setTitle("Clave de idempotencia en conflicto");
		problem.setType(IDEMPOTENCY_KEY_CONFLICT);
		return problem;
	}

	/**
	 * El identificador legible pedido para la organizacion ya lo usa otro tenant.
	 *
	 * <p>409 y no 404: el slug es unico GLOBAL y el conflicto es con algo que el cliente
	 * acaba de elegir, no con un recurso que este intentando ver. Y no revela nada util para
	 * enumerar: el slug se usa en URLs publicas, asi que "esta tomado" es exactamente lo que
	 * cualquiera puede averiguar tipeandolo en el navegador.
	 *
	 * <p><b>El slug NO vuelve en el cuerpo.</b> Lo mando el cliente y reflejar en la respuesta
	 * lo que llega en el request es el vector clasico de XSS reflejado. Va al log.
	 */
	@ExceptionHandler(OrganizationSlugTakenException.class)
	public ProblemDetail handleSlugTaken(OrganizationSlugTakenException exception) {
		log.info("Slug de organizacion en conflicto: slug={}", exception.getSlug());

		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"El identificador de la organizacion ya esta en uso. Elija otro.");
		problem.setTitle("Identificador de organizacion en uso");
		problem.setType(ORGANIZATION_SLUG_TAKEN);
		return problem;
	}

	/**
	 * El slug pedido no sirve como subdominio: mal formado o reservado (09/12/2026).
	 *
	 * <p>{@code motivo} dice cual de las dos, para que la pantalla explique que corregir. El slug
	 * no vuelve en el cuerpo, por lo mismo que en {@link #handleSlugTaken}.
	 */
	@ExceptionHandler(OrganizationSlugInvalidException.class)
	public ProblemDetail handleSlugInvalid(OrganizationSlugInvalidException exception) {
		log.info("Slug de organizacion rechazado: slug={} motivo={}", exception.getSlug(), exception.getMotivo());

		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.BAD_REQUEST, exception.getMessage()
						+ ". Usa de 3 a 30 letras minusculas, numeros o guiones, sin guion al principio ni al final.");
		problem.setTitle("Identificador de organizacion invalido");
		problem.setType(ProblemType.ORGANIZATION_SLUG_INVALID.uri());
		problem.setProperty("motivo", exception.getMotivo().name());
		return problem;
	}

	// =================================================================================
	// AKINE-01.03 — permisos, memberships y grants
	// =================================================================================

	/**
	 * El actor tiene contexto valido y le falta el permiso sobre un recurso de SU organizacion.
	 *
	 * <p><b>403 y no 404</b>, al reves que casi todo el resto de este advice. El 404 existe para
	 * no confirmar la existencia de datos de otro tenant; sobre un recurso que el actor ya sabe
	 * que existe —es de su organizacion— no protege nada y ademas le miente. El permiso que falto
	 * SI se publica: es lo que el usuario necesita para saber que pedirle a su administrador.
	 */
	@ExceptionHandler(PermissionDeniedException.class)
	public ProblemDetail handlePermissionDenied(PermissionDeniedException exception) {
		log.info("Permiso denegado: accountId={} organizationId={} permiso={}",
				exception.getAccountId(), exception.getOrganizationId(),
				exception.getPermissionCode());

		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.FORBIDDEN,
				"No tiene el permiso necesario para realizar esta operacion.");
		problem.setTitle("Permiso insuficiente");
		problem.setType(FORBIDDEN);
		problem.setProperty("requiredPermission", exception.getPermissionCode());
		return problem;
	}

	/**
	 * Membership inexistente o fuera del alcance del actor.
	 *
	 * <p>404 en los dos casos: un 403 confirmaria que ese id existe y bastaria con recorrer
	 * numeros consecutivos para enumerar a los colaboradores de otros centros.
	 */
	@ExceptionHandler(MembershipNotAccessibleException.class)
	public ProblemDetail handleMembershipNotAccessible(MembershipNotAccessibleException exception) {
		log.debug("Membership no accesible: membershipId={}", exception.getMembershipId());
		return noEncontrado();
	}

	/**
	 * La operacion dejaria a la organizacion sin ningun administrador vigente.
	 *
	 * <p>409 y no 403: el actor tiene el permiso, lo que no admite la operacion es el estado en
	 * el que dejaria al tenant. La diferencia importa en la pantalla: "no podes" es inaccionable,
	 * "promove a otro administrador antes" no.
	 */
	@ExceptionHandler(LastAdminException.class)
	public ProblemDetail handleLastAdmin(LastAdminException exception) {
		log.info("Operacion rechazada por invariante de ultimo admin: organizationId={}",
				exception.getOrganizationId());

		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"La organizacion no puede quedar sin ningun administrador vigente. "
						+ "Asigne otro administrador antes de continuar.");
		problem.setTitle("Se requiere al menos un administrador");
		problem.setType(LAST_ADMIN_REQUIRED);
		return problem;
	}

	/** El actor intento quitarse a si mismo su ultimo rol administrativo. */
	@ExceptionHandler(SelfRevokeNotAllowedException.class)
	public ProblemDetail handleSelfRevoke(SelfRevokeNotAllowedException exception) {
		log.info("Self-revoke rechazado: accountId={}", exception.getAccountId());

		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"No puede quitarse a si mismo su ultimo rol administrativo: despues de hacerlo "
						+ "no podria deshacerlo. Pidale a otro administrador que lo haga.");
		problem.setTitle("Operacion no permitida sobre uno mismo");
		problem.setType(SELF_REVOKE_NOT_ALLOWED);
		return problem;
	}

	/**
	 * Un administrador que no es el fundador intento desvincularlo.
	 *
	 * <p><b>403 y no 409</b>, a diferencia de los dos anteriores: no es una restriccion sobre el
	 * estado en el que quedaria el tenant, es una restriccion sobre QUIEN puede hacerlo.
	 */
	@ExceptionHandler(FounderRevocationNotAllowedException.class)
	public ProblemDetail handleFounderProtected(FounderRevocationNotAllowedException exception) {
		log.info("Intento de desvincular al fundador: membershipId={}", exception.getMembershipId());

		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.FORBIDDEN,
				"El vinculo del fundador de la organizacion no puede ser modificado por otro "
						+ "administrador.");
		problem.setTitle("Vinculo protegido");
		problem.setType(FORBIDDEN);
		return problem;
	}

	/** La membership no esta en un estado desde el que la transicion pedida sea posible. */
	@ExceptionHandler(MembershipNotActiveException.class)
	public ProblemDetail handleMembershipNotActive(MembershipNotActiveException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"El vinculo esta en " + exception.getEstadoActual()
						+ " y no admite pasar a " + exception.getEstadoPedido() + ".");
		problem.setTitle("Estado de vinculo incompatible");
		problem.setType(MEMBERSHIP_NOT_ACTIVE);
		problem.setProperty("currentState", exception.getEstadoActual().name());
		problem.setProperty("requestedState", exception.getEstadoPedido().name());
		return problem;
	}

	/**
	 * Ya hay un permiso adicional vigente igual sobre esa membership.
	 *
	 * <p>Viene de la clave duplicada, no de un chequeo previo: dos administradores otorgando el
	 * mismo permiso a la vez leerian los dos "no existe". El unique decide y el perdedor recibe
	 * <b>409</b>, no 500.
	 */
	@ExceptionHandler(GrantAlreadyActiveException.class)
	public ProblemDetail handleGrantAlreadyActive(GrantAlreadyActiveException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"Ese permiso adicional ya esta vigente sobre este colaborador.");
		problem.setTitle("Permiso adicional ya otorgado");
		problem.setType(GRANT_ALREADY_ACTIVE);
		problem.setProperty("permissionCode", exception.getPermissionCode());
		return problem;
	}

	/**
	 * La cuenta ya tiene un vinculo con ese alcance en la organizacion.
	 *
	 * <p>El mensaje menciona explicitamente el vinculo revocado porque es el caso que mas
	 * desconcierta: el unique de {@code membership} incluye las filas historicas, asi que
	 * revincular a alguien en la sede donde ya trabajo choca. Es la decision D-13, abierta.
	 */
	@ExceptionHandler(MembershipAlreadyExistsException.class)
	public ProblemDetail handleMembershipExists(MembershipAlreadyExistsException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"Esa cuenta ya tiene un vinculo con ese alcance en la organizacion. "
						+ "Puede tratarse de un vinculo anterior ya revocado.");
		problem.setTitle("Vinculo ya existente");
		problem.setType(MEMBERSHIP_ALREADY_EXISTS);
		return problem;
	}

	/**
	 * Permiso del catalogo que la matriz no admite otorgar como grant al rol del vinculo.
	 *
	 * <p>Rol y permiso viajan como propiedades y no solo en el {@code detail}: la pantalla de
	 * colaboradores ramifica por el {@code type} y nombra lo rechazado sin parsear prosa.
	 */
	@ExceptionHandler(PermisoNoOtorgableAlRolException.class)
	public ProblemDetail handlePermisoNoOtorgableAlRol(PermisoNoOtorgableAlRolException exception) {
		log.info("Grant rechazado por la matriz: rol={} permiso={}",
				exception.getRoleCode(), exception.getPermissionCode());

		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.BAD_REQUEST, exception.getMessage());
		problem.setTitle("Permiso no otorgable a ese rol");
		problem.setType(PERMISO_NO_OTORGABLE_AL_ROL);
		problem.setProperty("roleCode", exception.getRoleCode());
		problem.setProperty("permissionCode", exception.getPermissionCode());
		return problem;
	}

	/** Codigo de permiso o de rol fuera del catalogo. */
	@ExceptionHandler(UnknownPermissionCodeException.class)
	public ProblemDetail handleUnknownPermission(UnknownPermissionCodeException exception) {
		log.info("Codigo fuera del catalogo: code={}", exception.getPermissionCode());

		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.BAD_REQUEST, exception.getMessage());
		problem.setTitle("Valor no valido");
		problem.setType(VALIDATION_ERROR);
		return problem;
	}

	/** Seleccion de la plantilla de un rol que no se puede guardar (04/12/2026). */
	@ExceptionHandler(PlantillaDeRolInvalidaException.class)
	public ProblemDetail handlePlantillaDeRolInvalida(PlantillaDeRolInvalidaException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
		problem.setTitle("La plantilla no se puede guardar");
		problem.setType(VALIDATION_ERROR);
		problem.setProperty("problemas", exception.getProblemas());
		return problem;
	}

	/** Acceso de soporte inexistente o ya cerrado. */
	@ExceptionHandler(SupportAccessNotFoundException.class)
	public ProblemDetail handleSupportAccessNotFound(SupportAccessNotFoundException exception) {
		log.debug("Acceso de soporte no encontrado: id={}", exception.getSupportAccessId());
		return noEncontrado();
	}

	/** Rol de plataforma inexistente o ya revocado. */
	@ExceptionHandler(PlatformRoleNotFoundException.class)
	public ProblemDetail handlePlatformRoleNotFound(PlatformRoleNotFoundException exception) {
		log.debug("Rol de plataforma no encontrado: id={}", exception.getPlatformRoleId());
		return noEncontrado();
	}

	/**
	 * El endpoint exige contexto de trabajo y el request no lo trae.
	 *
	 * <p><b>403 y jamas 401.</b> Mismo {@code type} que emite {@code TenantContextFilter} para el
	 * mismo caso, porque el frontend ramifica por ese campo y llevar al selector de contexto o
	 * mostrar un mensaje de permiso son dos reacciones distintas.
	 */
	@ExceptionHandler(MissingTenantContextException.class)
	public ProblemDetail handleMissingTenantContext(MissingTenantContextException exception) {
		log.info("Operacion sin contexto de trabajo sobre una ruta que lo exige");

		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.FORBIDDEN,
				"Esta autenticado pero no selecciono un contexto de trabajo. "
						+ "Elija organizacion y consultorio para continuar.");
		problem.setTitle("Contexto de trabajo no seleccionado");
		problem.setType(MISSING_TENANT_CONTEXT);
		return problem;
	}

	/**
	 * La cuenta ya tenia el rol de plataforma vigente.
	 *
	 * <p>409 y no 500: viene de la clave unica, igual que el grant duplicado, y significa que
	 * otro administrador llego primero. Sin este manejador el caso caeria en la red de
	 * contencion del advice global.
	 */
	@ExceptionHandler(PlatformRoleAlreadyGrantedException.class)
	public ProblemDetail handlePlatformRoleAlreadyGranted(
			PlatformRoleAlreadyGrantedException exception) {

		log.info("Otorgamiento de rol de plataforma rechazado: ya estaba vigente");

		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT, "Esa cuenta ya tiene el rol de plataforma vigente.");
		problem.setTitle("Rol de plataforma ya otorgado");
		problem.setType(CONFLICT);
		return problem;
	}

	// El @Version de JPA (ObjectOptimisticLockingFailureException) ya NO se mapea aca: desde DP-21
	// toda modificacion concurrente sale por GlobalExceptionHandler.handleOptimisticLocking con
	// concurrent-modification, en todos los modulos. Este advice era el unico que lo emitia, y solo
	// para la subclase de JPA: la version comparada a mano salia como conflict.

	// =================================================================================
	// AKINE-02.01 — sedes
	// =================================================================================

	/**
	 * Sede inexistente o de otro tenant.
	 *
	 * <p>404 en los dos casos: un 403 confirmaria que ese id existe y bastaria recorrer numeros
	 * consecutivos para enumerar las sedes del SaaS.
	 *
	 * <p><b>Una sede INACTIVA no llega aca.</b> Se lee con 200 y conserva su historia: devolver
	 * 404 sobre ella seria borrar informacion historica por la puerta de atras (RF-M03-004).
	 */
	@ExceptionHandler(ConsultorioNotAccessibleException.class)
	public ProblemDetail handleConsultorioNotAccessible(ConsultorioNotAccessibleException exception) {
		log.debug("Sede no accesible: consultorioId={}", exception.getConsultorioId());
		return noEncontrado();
	}

	/**
	 * Ya hay una sede vigente con ese nombre en el tenant.
	 *
	 * <p>Viene de la clave duplicada, no de un chequeo previo: dos altas simultaneas con el mismo
	 * nombre leerian las dos "no existe". El unique decide y el perdedor recibe <b>409</b>, no
	 * 500.
	 *
	 * <p><b>El nombre NO vuelve en el cuerpo.</b> Lo mando el cliente, y reflejar en la respuesta
	 * lo que llega en el request es el vector clasico de XSS reflejado. Va al log.
	 *
	 * <p>El mensaje menciona explicitamente la reutilizacion porque es el caso que desconcierta:
	 * el nombre de una sede DADA DE BAJA si se puede reusar, asi que un 409 aca significa que hay
	 * otra sede vigente, no una historica.
	 */
	@ExceptionHandler(ConsultorioNameTakenException.class)
	public ProblemDetail handleConsultorioNameTaken(ConsultorioNameTakenException exception) {
		log.info("Nombre de sede en conflicto: name={}", exception.getName());

		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"Ya existe una sede vigente con ese nombre en la organizacion. El nombre de una "
						+ "sede dada de baja si se puede reusar.");
		problem.setTitle("Nombre de sede en uso");
		problem.setType(CONSULTORIO_NAME_TAKEN);
		return problem;
	}

	/**
	 * La sede esta dada de baja y no admite la operacion pedida (RN-M03-003).
	 *
	 * <p>409 y no 403 —el actor tiene el permiso, lo que no admite la operacion es el estado— y
	 * 409 y no 404 —la sede existe, es del tenant del actor y la ve en su propio listado—.
	 *
	 * <p>El {@code type} distingue editar de volver a dar de baja porque el frontend ramifica por
	 * ahi y los dos mensajes son distintos.
	 */
	@ExceptionHandler(ConsultorioInactiveException.class)
	public ProblemDetail handleConsultorioInactive(ConsultorioInactiveException exception) {
		boolean segundaBaja =
				exception.getOperacion() == ConsultorioInactiveException.Operacion.BAJA;

		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				segundaBaja
						? "La sede ya estaba dada de baja."
						: "La sede esta dada de baja y no admite modificaciones. Su informacion "
								+ "sigue siendo consultable.");
		problem.setTitle(segundaBaja ? "Sede ya dada de baja" : "Sede dada de baja");
		problem.setType(segundaBaja ? CONSULTORIO_ALREADY_INACTIVE : CONSULTORIO_INACTIVE);
		return problem;
	}

	/**
	 * La baja dejaria al tenant sin ninguna sede activa.
	 *
	 * <p>409 y no 403: el actor tiene el permiso; lo que no admite la operacion es el estado en
	 * el que dejaria al tenant. La diferencia importa en la pantalla: "no podes" es
	 * inaccionable, "crea otra sede antes de cerrar esta" no.
	 *
	 * <p>Es una restriccion AGREGADA al comportamiento de RF-M03-004: ningun requerimiento la
	 * pide, y esta declarada como decision en el registro de cierre de la etapa.
	 */
	@ExceptionHandler(LastConsultorioException.class)
	public ProblemDetail handleLastConsultorio(LastConsultorioException exception) {
		log.info("Baja rechazada por invariante de ultima sede: organizationId={}",
				exception.getOrganizationId());

		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"La organizacion no puede quedar sin ninguna sede activa: sin una sede nadie "
						+ "podria elegir contexto de trabajo. Cree otra sede antes de dar de baja "
						+ "esta.");
		problem.setTitle("Se requiere al menos una sede activa");
		problem.setType(LAST_CONSULTORIO_REQUIRED);
		return problem;
	}

	/**
	 * Algun modulo declaro referencias vigentes que bloquean la baja de la sede.
	 *
	 * <p>Lo emite {@code scheduling.infrastructure.SedeConTurnosPendientes} cuando la sede tiene
	 * turnos pendientes (paquete E-1). El codigo estaba reservado desde 02.01 y nadie lo emitia
	 * hasta entonces.
	 *
	 * <p>Se publican el tipo y la cantidad de referencias: son datos del propio tenant, no
	 * revelan nada de otros, y sin ellos el mensaje seria inaccionable.
	 */
	@ExceptionHandler(ConsultorioHasActiveReferencesException.class)
	public ProblemDetail handleConsultorioHasReferences(
			ConsultorioHasActiveReferencesException exception) {

		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"La sede tiene registros vigentes que impiden darla de baja. Resuelvalos antes de "
						+ "continuar.");
		problem.setTitle("La sede tiene referencias vigentes");
		problem.setType(CONSULTORIO_HAS_ACTIVE_REFERENCES);
		problem.setProperty("referenceType", exception.getReferenceType());
		problem.setProperty("referenceCount", exception.getReferenceCount());
		return problem;
	}

	/**
	 * Dos altas de sede con la misma clave de idempotencia, a la vez.
	 *
	 * <p>409 y no 500: el cliente no hizo nada mal, llego segundo a su propio doble click. No se
	 * puede resolver haciendo replay dentro del mismo request —la sesion de JPA ya no se puede
	 * usar despues del flush que fallo— asi que se le pide reintentar, y el reintento encuentra
	 * el registro y devuelve la sede del ganador.
	 */
	@ExceptionHandler(ConsultorioAltaEnCursoException.class)
	public ProblemDetail handleConsultorioAltaEnCurso(ConsultorioAltaEnCursoException exception) {
		log.info("Alta de sede concurrente con la misma clave: idempotencyKey={}",
				exception.getIdempotencyKey());

		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"Otra solicitud con la misma clave de idempotencia esta en curso. Reintente en "
						+ "unos instantes con la misma clave.");
		problem.setTitle("Alta en curso");
		problem.setType(CONFLICT);
		return problem;
	}

	/**
	 * Un campo que Bean Validation no puede evaluar sola: el CUIT con digito verificador, la
	 * ubicacion a medias (V140).
	 *
	 * <p>Misma forma que el 400 de un {@code @Valid}: {@code validation-error} con el campo en
	 * {@code errors}, para que el formulario lo marque como a cualquier otro.
	 */
	@ExceptionHandler(CampoInvalidoException.class)
	public ProblemDetail handleCampoInvalido(CampoInvalidoException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.BAD_REQUEST, "La solicitud contiene campos invalidos");
		problem.setTitle("Error de validacion");
		problem.setType(VALIDATION_ERROR);
		problem.setProperty("errors", Map.of(exception.getCampo(), exception.getMessage()));
		return problem;
	}

	/**
	 * El geocodificador no respondio o esta apagado (V140).
	 *
	 * <p>503 y no 502 ni 500: no es un error de este sistema ni del cliente, es un servicio de
	 * terceros que hoy no esta. {@code Retry-After} le dice a la pantalla cuando volver a intentar; la
	 * sede se puede guardar igual sin coordenadas. La causa va al log y nunca a la respuesta.
	 */
	@ExceptionHandler(GeocodificadorNoDisponibleException.class)
	public ResponseEntity<ProblemDetail> handleGeocodificadorNoDisponible(
			GeocodificadorNoDisponibleException exception) {
		log.warn("Geocodificador no disponible: {}", exception.getMessage());
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.SERVICE_UNAVAILABLE,
				"La busqueda de direcciones no esta disponible en este momento. Podes guardar la sede "
						+ "con la direccion escrita y ubicarla despues, o fijar la ubicacion a mano.");
		problem.setTitle("Geocodificador no disponible");
		problem.setType(GEOCODIFICADOR_NO_DISPONIBLE);
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
				.header(HttpHeaders.RETRY_AFTER,
						Integer.toString(GeocodificadorNoDisponibleException.SEGUNDOS_PARA_REINTENTAR))
				.body(problem);
	}

	/**
	 * La fuente del tipo de cambio no respondio o la consulta esta apagada (06/12/2026). 503 como el
	 * geocodificador: es un servicio de terceros que hoy no esta. Sigue rigiendo el ultimo tipo de
	 * cambio y se puede cargar a mano. La causa va al log y nunca a la respuesta.
	 */
	@ExceptionHandler(TipoDeCambioNoDisponibleException.class)
	public ResponseEntity<ProblemDetail> handleTipoDeCambioNoDisponible(TipoDeCambioNoDisponibleException exception) {
		log.warn("Tipo de cambio no disponible: {}", exception.getMessage());
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.SERVICE_UNAVAILABLE,
				"No se pudo traer el dolar oficial de internet en este momento. Sigue rigiendo el ultimo tipo "
						+ "de cambio; podes cargarlo a mano.");
		problem.setTitle("Tipo de cambio no disponible");
		problem.setType(TIPO_DE_CAMBIO_NO_DISPONIBLE);
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
				.header(HttpHeaders.RETRY_AFTER,
						Integer.toString(TipoDeCambioNoDisponibleException.SEGUNDOS_PARA_REINTENTAR))
				.body(problem);
	}

	/** Cuerpo unico de 404: mismo texto para no existe, dado de baja y de otro tenant. */
	private ProblemDetail noEncontrado() {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.NOT_FOUND, "El recurso solicitado no existe o no esta disponible.");
		problem.setTitle("Recurso no encontrado");
		problem.setType(NOT_FOUND);
		return problem;
	}
}
