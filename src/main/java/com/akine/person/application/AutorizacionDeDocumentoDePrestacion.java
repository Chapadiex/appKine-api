package com.akine.person.application;

import com.akine.organization.spi.PermissionDecision;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionGuard;
import com.akine.organization.spi.PermissionQuery;
import com.akine.person.domain.PermissionCodes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;

import java.time.Instant;
import java.util.List;

/**
 * Quien puede adjuntar, quitar y ver el documento de una prestacion (RQ-REC-09).
 *
 * <p>Alcanza con <b>uno</b> de tres permisos sobre la sede del contexto, porque el papel lo recibe
 * quien esta con el paciente: la recepcion desde el turno o el profesional desde la atencion, que
 * no tiene permisos de padron.
 *
 * <pre>
 *   ADJUNTAR / QUITAR  paciente:manage, turno:manage o sesion:register
 *   LISTAR / DESCARGAR paciente:read, turno:read o sesion:register
 * </pre>
 *
 * <p>Los tres se preguntan con {@link PermissionEvaluator}, que no corta. Si ninguno alcanza, se
 * exige el primero con {@link PermissionGuard}: asi el rechazo sale con el mismo 403 y la misma
 * fila {@code PERMISSION_DENIED} que cualquier otro del modulo.
 */
final class AutorizacionDeDocumentoDePrestacion {

	private static final Logger log =
			LoggerFactory.getLogger(AutorizacionDeDocumentoDePrestacion.class);

	private static final List<String> PARA_CARGAR = List.of(
			PermissionCodes.PACIENTE_MANAGE,
			PermissionCodes.TURNO_MANAGE,
			PermissionCodes.SESION_REGISTER);

	private static final List<String> PARA_LEER = List.of(
			PermissionCodes.PACIENTE_READ,
			PermissionCodes.TURNO_READ,
			PermissionCodes.SESION_REGISTER);

	private AutorizacionDeDocumentoDePrestacion() {
		// Utilidad de autorizacion.
	}

	static PermissionDecision exigirCarga(
			PermissionEvaluator evaluator,
			PermissionGuard guard,
			OperatingActor actor,
			String operacion) {
		return exigirAlguno(evaluator, guard, actor, operacion, PARA_CARGAR);
	}

	static PermissionDecision exigirLectura(
			PermissionEvaluator evaluator,
			PermissionGuard guard,
			OperatingActor actor,
			String operacion) {
		return exigirAlguno(evaluator, guard, actor, operacion, PARA_LEER);
	}

	private static PermissionDecision exigirAlguno(
			PermissionEvaluator evaluator,
			PermissionGuard guard,
			OperatingActor actor,
			String operacion,
			List<String> permisos) {

		if (actor.contextOrganizationId() == null || actor.consultorioId() == null) {
			log.info("{} sin contexto validado: accountId={}", operacion, actor.accountId());
			throw new AccessDeniedException("La operacion requiere un contexto de trabajo activo");
		}

		Instant ahora = Instant.now();
		for (String permiso : permisos) {
			PermissionDecision decision = evaluator.evaluate(consulta(actor, permiso, ahora));
			if (decision != null && decision.granted()) {
				return decision;
			}
		}
		// Ninguno alcanzo: el guard lanza el 403 de siempre y deja la fila PERMISSION_DENIED.
		return guard.requirePermission(consulta(actor, permisos.get(0), ahora));
	}

	private static PermissionQuery consulta(OperatingActor actor, String permiso, Instant ahora) {
		return new PermissionQuery(
				actor.accountId(),
				permiso,
				actor.contextOrganizationId(),
				actor.consultorioId(),
				null,
				ahora);
	}
}
