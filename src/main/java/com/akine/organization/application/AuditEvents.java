package com.akine.organization.application;

import com.akine.platform.spi.audit.AuditEntry;
import org.slf4j.MDC;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Catalogo de eventos auditables del modulo y utilidades para armarlos.
 *
 * <p>Los tipos son constantes y no un enum porque {@code AuditEntry.eventType} es un
 * {@code String} en el contrato de {@code platform.spi.audit}: cada modulo declara su propio
 * catalogo sin que la plataforma tenga que conocerlos todos. Tenerlos aca evita que el mismo
 * evento se escriba de tres formas distintas en tres servicios.
 *
 * <p><b>Regla que no se negocia:</b> el mapa {@code details} nunca lleva secretos, tokens ni
 * contenido clinico. La auditoria registra QUE paso, QUIEN lo hizo y SOBRE QUE, no el
 * contenido del dato: la tabla se consulta para investigar incidentes y termina en backups.
 */
final class AuditEvents {

	/** Alta de organizacion, por endpoint administrativo o por onboarding (RF-M01-001). */
	static final String ORGANIZATION_CREATED = "ORGANIZATION_CREATED";

	/** Edicion de los datos de la organizacion. */
	static final String ORGANIZATION_UPDATED = "ORGANIZATION_UPDATED";

	/** Cambio de estado de la suscripcion (RF-M01-003). */
	static final String SUBSCRIPTION_TRANSITIONED = "SUBSCRIPTION_TRANSITIONED";

	/** Cambio de plan contratado. No es una transicion de estado. */
	static final String SUBSCRIPTION_PLAN_CHANGED = "SUBSCRIPTION_PLAN_CHANGED";

	/** Un alta rechazada por limite de plan (RF-M01-004). */
	static final String PLAN_LIMIT_REJECTED = "PLAN_LIMIT_REJECTED";

	/** Seleccion de contexto de trabajo (RF-M01-005, ADR-0009). */
	static final String CONTEXT_SELECTED = "CONTEXT_SELECTED";

	/** Alta de una sede adicional (RF-M03-001). La primera la audita ORGANIZATION_CREATED. */
	static final String CONSULTORIO_CREATED = "CONSULTORIO_CREATED";

	/** Edicion de datos, zona horaria o intervalo de una sede (RF-M03-003). */
	static final String CONSULTORIO_UPDATED = "CONSULTORIO_UPDATED";

	/**
	 * Baja logica de una sede (RF-M03-004). Motivo obligatorio.
	 *
	 * <p>{@code previousState}/{@code newState} llevan el estado DERIVADO —{@code ACTIVO} /
	 * {@code INACTIVO}—, que no existe como columna: ver {@code Consultorio}.
	 */
	static final String CONSULTORIO_DEACTIVATED = "CONSULTORIO_DEACTIVATED";

	/** Alta de una membership: la del fundador (01.01) o el alta directa por un admin (01.03). */
	static final String MEMBERSHIP_CREATED = "MEMBERSHIP_CREATED";

	/** Cambio de rol de una membership (RF-M02-004). {@code previousState}/{@code newState} = RoleCode. */
	static final String MEMBERSHIP_ROLE_CHANGED = "MEMBERSHIP_ROLE_CHANGED";

	/** Cambio de alcance: la membership pasa de una sede a otra, o a alcance organizacion. */
	static final String MEMBERSHIP_SCOPE_CHANGED = "MEMBERSHIP_SCOPE_CHANGED";

	/** Suspension temporal del vinculo (§33). Motivo obligatorio. */
	static final String MEMBERSHIP_SUSPENDED = "MEMBERSHIP_SUSPENDED";

	/** Vuelta desde SUSPENDIDA a ACTIVA. */
	static final String MEMBERSHIP_REACTIVATED = "MEMBERSHIP_REACTIVATED";

	/** Revocacion del vinculo (RN-M05-003). Motivo obligatorio. Estado terminal, sin borrado. */
	static final String MEMBERSHIP_REVOKED = "MEMBERSHIP_REVOKED";

	/** Permiso adicional otorgado a una membership (matriz §3). */
	static final String GRANT_ASSIGNED = "GRANT_ASSIGNED";

	/** Permiso adicional dado de baja. */
	static final String GRANT_REVOKED = "GRANT_REVOKED";

	/** Alta de un rol de plataforma. {@code organizationId = null}: es un evento de plataforma. */
	static final String PLATFORM_ROLE_GRANTED = "PLATFORM_ROLE_GRANTED";

	/** Baja de un rol de plataforma. {@code organizationId = null}. */
	static final String PLATFORM_ROLE_REVOKED = "PLATFORM_ROLE_REVOKED";

	/** Otorgamiento de un acceso de soporte sobre un tenant. Motivo obligatorio. */
	static final String SUPPORT_ACCESS_GRANTED = "SUPPORT_ACCESS_GRANTED";

	/** Revocacion anticipada de un acceso de soporte. */
	static final String SUPPORT_ACCESS_REVOKED = "SUPPORT_ACCESS_REVOKED";

	/**
	 * CADA operacion que un {@code PLATFORM_ADMIN} realiza dentro de un tenant amparado por un
	 * acceso de soporte vigente (matriz §7).
	 *
	 * <p>No alcanza con auditar el otorgamiento: lo que hay que poder reconstruir es que hizo
	 * mientras estuvo adentro.
	 */
	static final String SUPPORT_ACCESS_USED = "SUPPORT_ACCESS_USED";

	/**
	 * Rechazo por falta de permiso sobre un recurso que SI esta en el alcance del actor
	 * (AGENT.md §10: "auditoria de toda excepcion de permiso").
	 *
	 * <p>Los rechazos por ALCANCE —los 404— deliberadamente no se registran: ver
	 * {@code PermissionDenialAuditor}.
	 */
	static final String PERMISSION_DENIED = "PERMISSION_DENIED";

	/** Marca del tenant: colores, datos de contacto y logo. */
	static final String ORGANIZATION_BRANDING_UPDATED = "ORGANIZATION_BRANDING_UPDATED";
	static final String ORGANIZATION_LOGO_UPDATED = "ORGANIZATION_LOGO_UPDATED";
	static final String ORGANIZATION_LOGO_REMOVED = "ORGANIZATION_LOGO_REMOVED";

	/** El ORG_ADMIN cargo o borro la clave de Anthropic de su centro (IA propia). Solo los ultimos 4. */
	static final String ORGANIZATION_IA_CLAVE_CARGADA = "ORGANIZATION_IA_CLAVE_CARGADA";
	static final String ORGANIZATION_IA_CLAVE_BORRADA = "ORGANIZATION_IA_CLAVE_BORRADA";
	// IA integrada, operada por la plataforma (docs/diseno/AKINE-ia-con-key-propia.md). Nunca la clave: solo ultimos4.
	static final String IA_PLATAFORMA_CONSULTADA = "ORGANIZATION_IA_PLATAFORMA_CONSULTADA";
	static final String IA_PLATAFORMA_CLAVE_CARGADA = "ORGANIZATION_IA_PLATAFORMA_CLAVE_CARGADA";
	static final String IA_PLATAFORMA_CLAVE_PROBADA = "ORGANIZATION_IA_PLATAFORMA_CLAVE_PROBADA";
	static final String IA_PLATAFORMA_MODELO_CAMBIADO = "ORGANIZATION_IA_PLATAFORMA_MODELO_CAMBIADO";
	static final String IA_PLATAFORMA_WORKSPACE_CREADO = "ORGANIZATION_IA_PLATAFORMA_WORKSPACE_CREADO";
	static final String IA_PLATAFORMA_WORKSPACE_REGISTRADO = "ORGANIZATION_IA_PLATAFORMA_WORKSPACE_REGISTRADO";
	static final String IA_PLATAFORMA_CLAVE_ARCHIVADA = "ORGANIZATION_IA_PLATAFORMA_CLAVE_ARCHIVADA";
	static final String IA_PLATAFORMA_CUPO_FIJADO = "ORGANIZATION_IA_PLATAFORMA_CUPO_FIJADO";
	static final String IA_PLATAFORMA_CLAVE_PARA_ARCHIVAR_A_MANO = "ORGANIZATION_IA_PLATAFORMA_CLAVE_PARA_ARCHIVAR_A_MANO";

	/** Funciones de IA que el centro decidio usar. */
	static final String ORGANIZATION_IA_UPDATED = "ORGANIZATION_IA_UPDATED";
	/** El centro cambio como recibe a sus pacientes (cobro previo). */
	static final String ORGANIZATION_RECEPCION_UPDATED = "ORGANIZATION_RECEPCION_UPDATED";
	/** Datos de ARCA del centro, su certificado y la prueba de conexion (07/12/2026). Sin secretos. */
	static final String ORGANIZATION_ARCA_UPDATED = "ORGANIZATION_ARCA_UPDATED";
	static final String ORGANIZATION_ARCA_CERTIFICADO = "ORGANIZATION_ARCA_CERTIFICADO";
	static final String ORGANIZATION_ARCA_PRUEBA = "ORGANIZATION_ARCA_PRUEBA";
	/** El centro cambio o restablecio la plantilla de permisos de un rol (04/12/2026). */
	static final String ROL_PLANTILLA_UPDATED = "ROL_PLANTILLA_UPDATED";
	static final String ROL_PLANTILLA_RESTABLECIDA = "ROL_PLANTILLA_RESTABLECIDA";
	static final String ORGANIZATION_IA_CONSENTIMIENTO_ACEPTADO = "ORGANIZATION_IA_CONSENTIMIENTO_ACEPTADO";

	/** La plataforma cambio el plan, los servicios o los adicionales de un centro (18/11/2026). */
	static final String CONTRATACION_UPDATED = "CONTRATACION_UPDATED";

	/** La plataforma registro un cobro de la suscripcion de un centro (19/11/2026). */
	static final String SUBSCRIPTION_COBRO_REGISTRADO = "SUBSCRIPTION_COBRO_REGISTRADO";
	static final String SUBSCRIPTION_COBRO_ANULADO = "SUBSCRIPTION_COBRO_ANULADO";

	/** La plataforma cargo una tanda de precios y descuentos de la suscripcion (27/11/2026). */
	static final String PRECIOS_CAMBIADOS = "PRECIOS_CAMBIADOS";

	static final String ENTITY_PRECIO = "Precio";

	/** La plataforma cargo un tipo de cambio para cobrar en pesos los precios en dolares (28/11/2026). */
	static final String TIPO_DE_CAMBIO_CAMBIADO = "TIPO_DE_CAMBIO_CAMBIADO";

	static final String ENTITY_TIPO_DE_CAMBIO = "TipoDeCambio";

	/** Llego un pedido de prueba gratis desde la landing. */
	static final String SOLICITUD_PRUEBA_RECIBIDA = "SOLICITUD_PRUEBA_RECIBIDA";

	/** La plataforma aprobo o descarto un pedido de prueba. */
	static final String SOLICITUD_PRUEBA_RESUELTA = "SOLICITUD_PRUEBA_RESUELTA";

	static final String ENTITY_SOLICITUD_PRUEBA = "SolicitudDePrueba";

	/** Un centro pidio un cambio de plan desde Suscripcion (25/11/2026). */
	static final String PEDIDO_PLAN_RECIBIDO = "PEDIDO_PLAN_RECIBIDO";

	/** La plataforma aprobo o rechazo un pedido de cambio de plan, o el centro lo cancelo. */
	static final String PEDIDO_PLAN_RESUELTO = "PEDIDO_PLAN_RESUELTO";

	static final String ENTITY_PEDIDO_PLAN = "PedidoDeCambioDePlan";

	/** Un centro inicio un pago con Mercado Pago (27/11/2026): se creo el intento. */
	static final String PAGO_INTENTO_CREADO = "PAGO_INTENTO_CREADO";

	/** Mercado Pago aprobo el pago y se registro el cobro. */
	static final String PAGO_APROBADO = "PAGO_APROBADO";

	/** Aprobado en Mercado Pago sin cobro registrado: monto distinto o suscripcion que no lo admite. */
	static final String PAGO_A_REVISAR = "PAGO_A_REVISAR";

	/** Devolucion o contracargo de un pago aprobado. */
	static final String PAGO_DEVUELTO = "PAGO_DEVUELTO";

	/** La plataforma registro el cobro de un pago que estaba a revisar. */
	static final String PAGO_COBRO_REGISTRADO = "PAGO_COBRO_REGISTRADO";

	/** La plataforma cerro un pago a revisar sin registrar cobro. */
	static final String PAGO_RESUELTO_SIN_COBRO = "PAGO_RESUELTO_SIN_COBRO";

	/** Compra directa desde la landing (tramo B): se creo el intento y la compra. */
	static final String COMPRA_DIRECTA_CREADA = "COMPRA_DIRECTA_CREADA";

	/** Compra directa: el alta termino, el centro existe y el cobro quedo acreditado. */
	static final String COMPRA_DIRECTA_ACREDITADA = "COMPRA_DIRECTA_ACREDITADA";

	/** Compra directa: el alta no termino y la compra quedo a revisar. */
	static final String COMPRA_DIRECTA_A_REVISAR = "COMPRA_DIRECTA_A_REVISAR";

	/** Debito automatico (01/12/2026, V68): se creo, lo autorizo el centro, cambio el monto, se cancelo o se rechazo un cobro. */
	static final String DEBITO_AUTOMATICO_CREADO = "DEBITO_AUTOMATICO_CREADO";

	static final String DEBITO_AUTOMATICO_AUTORIZADO = "DEBITO_AUTOMATICO_AUTORIZADO";

	static final String DEBITO_AUTOMATICO_MONTO_CAMBIADO = "DEBITO_AUTOMATICO_MONTO_CAMBIADO";

	static final String DEBITO_AUTOMATICO_CANCELADO = "DEBITO_AUTOMATICO_CANCELADO";

	static final String DEBITO_AUTOMATICO_COBRO_RECHAZADO = "DEBITO_AUTOMATICO_COBRO_RECHAZADO";

	static final String ENTITY_DEBITO_AUTOMATICO = "DebitoAutomatico";

	static final String ENTITY_INTENTO_DE_PAGO = "IntentoDePago";

	static final String ENTITY_ORGANIZATION = "Organization";
	static final String ENTITY_SUBSCRIPTION = "Subscription";
	static final String ENTITY_MEMBERSHIP = "Membership";
	static final String ENTITY_CONSULTORIO = "Consultorio";
	static final String ENTITY_ACTIVE_CONTEXT = "AccountActiveContext";
	static final String ENTITY_MEMBERSHIP_GRANT = "MembershipGrant";
	static final String ENTITY_PLATFORM_ROLE = "PlatformRole";
	static final String ENTITY_SUPPORT_ACCESS = "SupportAccess";

	/**
	 * Entidad de los rechazos por permiso.
	 *
	 * <p>No es una tabla: el rechazo no apunta a una fila concreta, apunta a una DECISION. Usar
	 * el tipo de la entidad pedida obligaria a que el evaluador supiera sobre que recurso se
	 * estaba decidiendo, y eso lo acoplaria a cada operacion del sistema.
	 */
	static final String ENTITY_PERMISSION = "Permission";

	/** Clave con la que Micrometer Tracing publica el trace id del request en el MDC. */
	private static final String MDC_TRACE_ID = "traceId";

	private AuditEvents() {
		// Catalogo de constantes.
	}

	/** Un evento sobre la organizacion misma, sin sede ni estados. */
	static AuditEntry deOrganizacion(String evento, long organizationId, Long accountId,
			java.util.Map<String, String> detalles, java.time.Instant ahora) {
		return new AuditEntry(organizationId, null, accountId, evento, ENTITY_ORGANIZATION, organizationId, null, null,
				detalles, null, correlationId(), ahora);
	}

	/**
	 * Trace id del request en curso, para correlacionar la fila de auditoria con el log
	 * estructurado (ADR-0005).
	 *
	 * <p>Se lee del MDC y no se recibe por parametro para que ningun servicio pueda olvidarse
	 * de propagarlo. Devuelve {@code null} fuera de un request —un job, un test— y eso es
	 * informacion valida: significa que el hecho no nacio de una llamada HTTP.
	 */
	static String correlationId() {
		return MDC.get(MDC_TRACE_ID);
	}

	/**
	 * Arma la entrada {@code SUPPORT_ACCESS_USED}: UNA definicion para los cinco puntos que la
	 * escriben.
	 *
	 * <p>Estaba duplicada en {@code MembershipService} y {@code ConsultorioService} con formas
	 * parecidas pero no iguales, y otros cuatro puntos de acceso directamente no la escribian.
	 * Si cada llamador arma la suya, investigar un incidente obliga a saber por cual de ellos
	 * entro cada fila — que es justo lo que la auditoria existe para no tener que adivinar.
	 *
	 * <p><b>Esta clase decide QUE se registra; cada llamador decide DONDE.</b> Una lectura la
	 * escribe por {@code SupportAccessReadAuditor} (transaccion propia, porque la suya
	 * es {@code readOnly} y ademas puede terminar en rollback por 404); una mutacion la escribe
	 * con el {@code AuditTrail} dentro de su propia transaccion (regla T-2). Esa diferencia NO
	 * se puede esconder aca adentro: depende de la transaccion del llamador, no del evento.
	 *
	 * @param consultorioId alcance de la decision, o {@code null} si fue de organizacion
	 * @param entityId      recurso sobre el que se ejercio el acceso, cuando hay uno concreto
	 */
	static AuditEntry usoDeSoporte(
			Long organizationId,
			Long consultorioId,
			long actorAccountId,
			String permissionCode,
			Long entityId,
			Instant ahora) {

		Map<String, String> detalles = new LinkedHashMap<>();
		detalles.put("permissionCode", permissionCode);
		return new AuditEntry(
				organizationId, consultorioId, actorAccountId,
				SUPPORT_ACCESS_USED, ENTITY_SUPPORT_ACCESS, entityId,
				null, null, detalles, null, correlationId(), ahora);
	}
}
