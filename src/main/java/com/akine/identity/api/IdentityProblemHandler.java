package com.akine.identity.api;

import com.akine.platform.spi.problem.ProblemType;
import com.akine.identity.application.EmailSinCuentaException;
import com.akine.identity.application.IdempotencyKeyConflictException;
import com.akine.identity.domain.exception.AccountNotFoundException;
import com.akine.identity.domain.exception.ColaboradorYaVinculadoException;
import com.akine.identity.domain.exception.ContextNotAvailableException;
import com.akine.identity.domain.exception.InvalidAccountTransitionException;
import com.akine.identity.domain.exception.InvalidCredentialsException;
import com.akine.identity.domain.exception.InvalidRefreshTokenException;
import com.akine.identity.domain.exception.InvalidVerificationTokenException;
import com.akine.identity.domain.exception.InvitacionNoPendienteException;
import com.akine.identity.domain.exception.InvitacionNotAccessibleException;
import com.akine.identity.domain.exception.InvitacionPendienteDuplicadaException;
import com.akine.identity.domain.exception.InvitacionVencidaException;
import com.akine.identity.domain.exception.PasswordPolicyViolationException;
import com.akine.identity.domain.exception.TerminosNoAceptadosException;
import com.akine.identity.domain.exception.TerminosPendientesException;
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
 * Traduccion de las excepciones de {@code identity} a Problem Details.
 *
 * <h2>Por que no esta en {@code GlobalExceptionHandler}</h2>
 *
 * <b>No es duplicacion: es la unica ubicacion legal.</b> {@code GlobalExceptionHandler} vive en
 * {@code platform}, que es el modulo base. Mapear ahi estas excepciones exige importarlas, y
 * eso crea una flecha {@code platform -> identity.domain} que cierra un ciclo —{@code identity}
 * ya depende de {@code platform.spi} para la auditoria, el contexto y la emision de tokens—.
 * {@code ModuleArchitectureTest} lo caza con {@code modulos_solo_se_alcanzan_por_su_spi} y con
 * {@code sin_ciclos_entre_modulos}. Lo que se comparte con {@code platform} es la
 * <b>convencion</b>: mismo RFC 7807, mismos {@code type} bajo {@code https://akine.app/problems/}
 * y la misma regla de no filtrar nada interno. Es el mismo criterio que
 * {@code OrganizationProblemHandler}.
 *
 * <h2>Orden</h2>
 *
 * {@code HIGHEST_PRECEDENCE}, igual que el advice de {@code organization} y por el mismo
 * motivo: {@code GlobalExceptionHandler} tiene un manejador de {@code Exception} como red de
 * contencion y Spring resuelve por advice antes que por especificidad. Sin este orden, cada una
 * de estas excepciones saldria como 500. Los dos advices manejan tipos disjuntos, asi que
 * compartir precedencia no los enfrenta.
 *
 * <h2>La regla que gobierna todo este archivo</h2>
 *
 * <p><b>Ningun cuerpo dice por que fallo.</b> "Usuario inexistente", "contrasena incorrecta",
 * "cuenta bloqueada", "token vencido" y "refresh reusado" son cinco mensajes distintos que
 * responden preguntas que nadie deberia poder hacerle a este endpoint (ADR-0018). Salen dos
 * textos fijos: uno para credenciales y otro para tokens. La diferencia real vive en la
 * auditoria —{@code LOGIN_FALLIDO}, {@code LOGIN_RECHAZADO_ESTADO},
 * {@code REFRESH_REUSO_DETECTADO}— que es donde se puede investigar sin devolversela a quien
 * pregunta.
 *
 * <p>La unica excepcion deliberada es {@link PasswordPolicyViolationException}: ahi el mensaje
 * si es explicito, porque habla de lo que la persona acaba de tipear y no de nada que exista en
 * la base.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class IdentityProblemHandler {

	private static final Logger log = LoggerFactory.getLogger(IdentityProblemHandler.class);

	private static final URI INVALID_CREDENTIALS = ProblemType.INVALID_CREDENTIALS.uri();
	private static final URI INVALID_REFRESH = ProblemType.INVALID_REFRESH.uri();
	private static final URI INVALID_TOKEN = ProblemType.INVALID_TOKEN.uri();
	private static final URI TERMINOS_PENDIENTES = ProblemType.TERMINOS_PENDIENTES.uri();
	private static final URI VALIDATION_ERROR = ProblemType.VALIDATION_ERROR.uri();
	private static final URI NOT_FOUND = ProblemType.NOT_FOUND.uri();
	private static final URI CONFLICT = ProblemType.CONFLICT.uri();
	private static final URI IDEMPOTENCY_KEY_CONFLICT = ProblemType.IDEMPOTENCY_KEY_CONFLICT.uri();
	private static final URI INVITACION_PENDIENTE_DUPLICADA =
			ProblemType.INVITACION_PENDIENTE_DUPLICADA.uri();
	private static final URI INVITACION_VENCIDA = ProblemType.INVITACION_VENCIDA.uri();
	private static final URI INVITACION_YA_RESUELTA = ProblemType.INVITACION_YA_RESUELTA.uri();
	private static final URI COLABORADOR_YA_VINCULADO = ProblemType.COLABORADOR_YA_VINCULADO.uri();

	/**
	 * Credenciales rechazadas (RF-M02-002, ADR-0018).
	 *
	 * <p>Un email sin cuenta, una contrasena incorrecta y una contrasena <b>correcta</b> sobre
	 * una cuenta bloqueada, desactivada o pendiente de activacion salen los tres por aca, con el
	 * mismo estado y el mismo cuerpo. El tercero es el que incomoda y es el que mas importa:
	 * responder "cuenta bloqueada" convertiria el login en un verificador de credenciales
	 * filtradas de otros sitios.
	 *
	 * <p>Ni siquiera se loguea el email: el servicio ya registro el intento en la auditoria con
	 * la granularidad correcta, y repetirlo aca lo duplicaria en el log de aplicacion, que es
	 * mas facil de exportar.
	 */
	@ExceptionHandler(InvalidCredentialsException.class)
	public ProblemDetail handleInvalidCredentials(InvalidCredentialsException exception) {
		log.debug("Login rechazado");
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.UNAUTHORIZED,
				"Email o contrasena incorrectos.");
		problem.setTitle("Credenciales invalidas");
		problem.setType(INVALID_CREDENTIALS);
		return problem;
	}

	/**
	 * Refresh inservible: inexistente, vencido, revocado o <b>reusado</b> (ADR-0017).
	 *
	 * <p>El reuso —dos portadores de la misma cadena, o sea una cookie robada— ya provoco la
	 * revocacion de la familia completa dentro del servicio. Hacia afuera es indistinguible de
	 * un token cualquiera que no sirve: decirle al atacante que su copia fue detectada le
	 * regala la unica informacion que necesita para ajustar el ataque.
	 *
	 * <p>La respuesta <b>borra la cookie</b>. Sin eso el navegador seguiria presentando un
	 * refresh muerto en cada intento, y el frontend quedaria en un bucle de 401 con una cookie
	 * que ya no sirve para nada.
	 */
	@ExceptionHandler(InvalidRefreshTokenException.class)
	public ResponseEntity<ProblemDetail> handleInvalidRefresh(InvalidRefreshTokenException exception) {
		log.debug("Refresh rechazado");
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.UNAUTHORIZED,
				"La sesion no es valida o expiro. Volve a iniciar sesion.");
		problem.setTitle("Sesion invalida");
		problem.setType(INVALID_REFRESH);

		return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
				.header(HttpHeaders.SET_COOKIE, RefreshCookies.borrar())
				.body(problem);
	}

	/**
	 * Contexto de trabajo no disponible para esta cuenta.
	 *
	 * <p><b>404, jamas 403.</b> Regla heredada de 01.01 y reafirmada por ADR-0019: un 403
	 * confirmaria que ese consultorio existe pero es de otro, y bastaria recorrer ids
	 * consecutivos para mapear los centros de la competencia. Consultorio inexistente,
	 * consultorio ajeno, membership vencida y suscripcion cancelada responden lo mismo.
	 *
	 * <p>Los ids pedidos van al log y nunca a la respuesta.
	 */
	/**
	 * Cuenta valida en el host equivocado (09/12/2026, subdominios por centro): en la raiz solo la
	 * plataforma, en un subdominio solo sus miembros. {@code centros} trae slug y nombre de los
	 * centros de la cuenta, para que el frontend la mande al suyo. Va despues de verificar la
	 * contrasena: no revela nada que la cuenta no sepa.
	 */
	@ExceptionHandler(com.akine.identity.domain.exception.CuentaFueraDelHostException.class)
	public ProblemDetail handleCuentaFueraDelHost(com.akine.identity.domain.exception.CuentaFueraDelHostException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(org.springframework.http.HttpStatus.FORBIDDEN,
				"Esta cuenta no trabaja desde esta direccion. Entra por el subdominio de tu centro.");
		problem.setTitle("Entra por el subdominio de tu centro");
		problem.setType(com.akine.platform.spi.problem.ProblemType.WRONG_TENANT_HOST.uri());
		problem.setProperty("centros", exception.centros());
		return problem;
	}

	@ExceptionHandler(ContextNotAvailableException.class)
	public ProblemDetail handleContextNotAvailable(ContextNotAvailableException exception) {
		log.info("Contexto no disponible: organizationId={} consultorioId={}",
				exception.getOrganizationId(), exception.getConsultorioId());
		return noEncontrado();
	}

	/**
	 * Token de activacion o de reset que no sirve (ADR-0018).
	 *
	 * <p>Inexistente, ya usado, invalidado por uno mas nuevo, vencido, o del tipo equivocado:
	 * los cinco casos, el mismo 400 y el mismo texto. Responder "expirado" le confirmaria a
	 * quien prueba valores que acerto uno real, que es justo lo que necesita saber.
	 *
	 * <p>400 y no 404: el recurso al que se apunta es la propia solicitud, y lo invalido es lo
	 * que se envio. Un 404 ademas invitaria al frontend a mostrar una pantalla de "no existe"
	 * en vez de la de "pedi un enlace nuevo", que es la accion util.
	 */
	@ExceptionHandler(InvalidVerificationTokenException.class)
	public ProblemDetail handleInvalidVerificationToken(InvalidVerificationTokenException exception) {
		log.debug("Token de verificacion rechazado");
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.BAD_REQUEST,
				"El enlace no es valido o ya vencio. Pedi uno nuevo.");
		problem.setTitle("Enlace invalido");
		problem.setType(INVALID_TOKEN);
		return problem;
	}

	/**
	 * La contrasena propuesta no cumple la politica (RNF-M02-008).
	 *
	 * <p><b>Aca el mensaje SI es explicito</b>, y es la unica excepcion a la regla de arriba: no
	 * hay nada que enumerar porque el motivo habla de lo que la persona acaba de tipear, no de
	 * si existe algo en la base. Un "invalida" a secas la dejaria adivinando que le falta.
	 */
	/** Portal del paciente: el documento falta o no coincide. No dice cual de las dos. */
	@ExceptionHandler(com.akine.identity.spi.IdentidadDelPacienteNoVerificadaException.class)
	public ProblemDetail handleIdentidadDelPaciente(
			com.akine.identity.spi.IdentidadDelPacienteNoVerificadaException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
		problem.setTitle("Documento no verificado");
		problem.setType(com.akine.platform.spi.problem.ProblemType.PORTAL_DOCUMENTO_NO_COINCIDE.uri());
		return problem;
	}

	@ExceptionHandler(PasswordPolicyViolationException.class)
	public ProblemDetail handlePasswordPolicy(PasswordPolicyViolationException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.BAD_REQUEST, exception.getMessage());
		problem.setTitle("Contrasena rechazada por la politica");
		problem.setType(VALIDATION_ERROR);
		return problem;
	}

	/**
	 * El alta no acepto la version vigente de los terminos (DP-45).
	 *
	 * <p>Misma forma que el 400 de un {@code @Valid}: {@code validation-error} con el campo en
	 * {@code errors}, para que el formulario lo marque como cualquier otro campo. No dice nada
	 * de la cuenta: se evalua antes de mirar el email (ADR-0018).
	 */
	@ExceptionHandler(TerminosNoAceptadosException.class)
	public ProblemDetail handleTerminosNoAceptados(TerminosNoAceptadosException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.BAD_REQUEST, "La solicitud contiene campos invalidos");
		problem.setTitle("Error de validacion");
		problem.setType(VALIDATION_ERROR);
		problem.setProperty("errors",
				Map.of(exception.getCampo(), exception.getMessage()));
		return problem;
	}

	/**
	 * La cuenta no acepto la version vigente de los terminos (19/11/2026). 403 y no 401: la
	 * sesion sigue valida y la pantalla manda a aceptarlos.
	 */
	@ExceptionHandler(TerminosPendientesException.class)
	public ProblemDetail handleTerminosPendientes(TerminosPendientesException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.FORBIDDEN, exception.getMessage());
		problem.setTitle("Terminos pendientes");
		problem.setType(TERMINOS_PENDIENTES);
		problem.setProperty("versionVigente", exception.getVersionVigente());
		return problem;
	}

	/**
	 * Cuenta inexistente, o de una organizacion que no es la del actor (ADR-0019).
	 *
	 * <p>Los dos casos, el mismo 404. Distinguirlos dejaria que un administrador enumere las
	 * cuentas de organizaciones ajenas preguntando por ids consecutivos, que es la version
	 * cross-tenant del mismo problema que resuelve la regla de 01.01.
	 */
	@ExceptionHandler(RegistroDeshabilitadoException.class)
	public ProblemDetail handleRegistroDeshabilitado(RegistroDeshabilitadoException exception) {
		return noEncontrado();
	}

	@ExceptionHandler(AccountNotFoundException.class)
	public ProblemDetail handleAccountNotFound(AccountNotFoundException exception) {
		log.debug("Cuenta no alcanzable para el actor");
		return noEncontrado();
	}

	/**
	 * El email tipeado en un alta directa no tiene cuenta.
	 *
	 * <p><b>Mismo cuerpo, palabra por palabra, que el 404 de una cuenta ajena.</b> No es
	 * casualidad ni ahorro: distinguir "ese email no existe" de "esa cuenta no es tuya" seria
	 * agregar un segundo oraculo encima del que la decision ya acepto. Lo que este 404 revela es
	 * unicamente si la direccion esta registrada, y eso ya se paga con las dos mitigaciones de
	 * {@code MembershipProvisioningController}: rate limit propio de la ruta y auditoria de cada
	 * intento fallido en el tenant.
	 *
	 * <p>El mensaje interno de la excepcion lleva la direccion normalizada y <b>no</b> viaja al
	 * cliente: el cuerpo se arma aca desde cero.
	 */
	@ExceptionHandler(EmailSinCuentaException.class)
	public ProblemDetail handleEmailSinCuenta(EmailSinCuentaException exception) {
		// Sin la direccion: el rastro con la direccion es el evento de auditoria del tenant, que
		// tiene la retencion y el control de acceso que el log de aplicacion no tiene.
		log.debug("Alta directa sobre un email sin cuenta");
		return noEncontrado();
	}

	/**
	 * Transicion que la maquina de estados de la cuenta no admite.
	 *
	 * <p>409 y no 403: el actor tiene derecho a la operacion, lo que no se puede es aplicarla
	 * desde el estado actual. Se publican origen y destino porque el destino lo eligio quien
	 * llama y el origen es una cuenta que ya puede ver: no es informacion nueva, y sin ella el
	 * mensaje seria inaccionable.
	 *
	 * <p>Bloquear una cuenta ya bloqueada entra aca a proposito, en vez de responder un 200
	 * silencioso: dos administradores operando a la vez tienen que enterarse de que el otro
	 * llego primero.
	 */
	@ExceptionHandler(InvalidAccountTransitionException.class)
	public ProblemDetail handleInvalidTransition(InvalidAccountTransitionException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"La cuenta no admite pasar de " + exception.getDesde()
						+ " a " + exception.getHacia() + ".");
		problem.setTitle("Transicion de cuenta no permitida");
		problem.setType(CONFLICT);
		problem.setProperty("fromStatus", exception.getDesde().name());
		problem.setProperty("toStatus", exception.getHacia().name());
		return problem;
	}

	/**
	 * Ya hay una invitacion pendiente para ese email en ese alcance.
	 *
	 * <p>409 y no 200 con la invitacion existente: el administrador pidio emitir una nueva y no
	 * la emitio nadie. Lo que quiere en ese caso es <b>reenviar</b>, que rota el token de la que
	 * ya esta, y el mensaje lo dice para que no tenga que adivinarlo.
	 */
	@ExceptionHandler(InvitacionPendienteDuplicadaException.class)
	public ProblemDetail handleInvitacionDuplicada(InvitacionPendienteDuplicadaException exception) {
		log.debug("Invitacion duplicada sobre un email ya invitado");
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"Ya hay una invitacion pendiente para esa persona en ese alcance. Si el enlace "
						+ "vencio o no le llego, reenviala en vez de emitir una nueva.");
		problem.setTitle("Invitacion pendiente duplicada");
		problem.setType(INVITACION_PENDIENTE_DUPLICADA);
		return problem;
	}

	/**
	 * El enlace de la invitacion existe pero vencio.
	 *
	 * <p>409 y no 404, contra la regla uniforme del resto del modulo, y es deliberado: quien
	 * presenta el token ya demostro que llega al buzon del invitado, asi que no hay nada que
	 * enumerar. Confundirlo con "no existe" mandaria al invitado a reportar que el sistema esta
	 * roto cuando lo unico que necesita es pedir un reenvio.
	 */
	@ExceptionHandler(InvitacionVencidaException.class)
	public ProblemDetail handleInvitacionVencida(InvitacionVencidaException exception) {
		log.debug("Invitacion vencida presentada");
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"Esta invitacion vencio. Pedile a quien te invito que te la reenvie: el enlace "
						+ "nuevo llega al mismo correo.");
		problem.setTitle("Invitacion vencida");
		problem.setType(INVITACION_VENCIDA);
		return problem;
	}

	/**
	 * Se intento resolver una invitacion que ya no esta pendiente.
	 *
	 * <p>Es el caso de dos personas operando la misma invitacion a la vez, o del invitado que
	 * abre el enlace dos veces. Responder 200 en silencio le diria a la segunda que su accion
	 * tuvo efecto cuando lo que quedo registrado es la primera.
	 */
	@ExceptionHandler(InvitacionNoPendienteException.class)
	public ProblemDetail handleInvitacionResuelta(InvitacionNoPendienteException exception) {
		log.debug("Invitacion ya resuelta");
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"Esta invitacion ya fue resuelta. Recarga para ver como quedo.");
		problem.setTitle("Invitacion ya resuelta");
		problem.setType(INVITACION_YA_RESUELTA);
		problem.setProperty("estado", exception.getEstado().name());
		return problem;
	}

	/**
	 * La persona ya tiene vinculo con la organizacion.
	 *
	 * <p>No revela nada que quien invita no pueda ver: sus propios colaboradores ya los lista.
	 * Del lado del invitado tampoco, porque para llegar aca tuvo que presentar el token.
	 */
	@ExceptionHandler(ColaboradorYaVinculadoException.class)
	public ProblemDetail handleYaVinculado(ColaboradorYaVinculadoException exception) {
		log.debug("Invitacion sobre una persona ya vinculada");
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"Esa persona ya trabaja en esta organizacion. Si lo que queres es cambiarle el rol "
						+ "o la sede, hacelo desde el listado de colaboradores.");
		problem.setTitle("Colaborador ya vinculado");
		problem.setType(COLABORADOR_YA_VINCULADO);
		return problem;
	}

	/**
	 * La invitacion no existe, es de otro tenant, o el token no resuelve.
	 *
	 * <p>Los tres responden igual (ADR-0018): distinguirlos permitiria enumerar invitaciones
	 * ajenas probando ids y, en el camino publico, averiguar si una direccion fue invitada.
	 */
	@ExceptionHandler(InvitacionNotAccessibleException.class)
	public ProblemDetail handleInvitacionNoAccesible(InvitacionNotAccessibleException exception) {
		log.debug("Invitacion no alcanzable");
		return noEncontrado();
	}

	/** Cuerpo unico de 404: mismo texto para no existe, no accesible y de otro tenant. */
	private ProblemDetail noEncontrado() {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.NOT_FOUND, "El recurso solicitado no existe o no esta disponible.");
		problem.setTitle("Recurso no encontrado");
		problem.setType(NOT_FOUND);
		return problem;
	}

	/**
	 * Alta self-service reintentada con la misma {@code Idempotency-Key} y otro contenido
	 * (escenario 7b).
	 *
	 * <p>409 {@code idempotency-key-conflict}, el mismo tipo transversal que el resto de los
	 * modulos. No dice nada del email: el conflicto lo decide la clave del cliente y el hash de
	 * su pedido, y sale igual exista o no la cuenta.
	 */
	@ExceptionHandler(IdempotencyKeyConflictException.class)
	public ProblemDetail handleIdempotencyConflict(IdempotencyKeyConflictException exception) {
		log.warn("Alta self-service con clave de idempotencia reusada y otro contenido: "
				+ "idempotencyKey={}", exception.getIdempotencyKey());
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"La clave de idempotencia ya fue usada para una solicitud con otro contenido. "
						+ "Use una clave nueva o reenvie la solicitud original.");
		problem.setTitle("Clave de idempotencia en conflicto");
		problem.setType(IDEMPOTENCY_KEY_CONFLICT);
		return problem;
	}
}
