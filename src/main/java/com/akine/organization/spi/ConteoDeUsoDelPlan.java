package com.akine.organization.spi;

/**
 * Conteo de un recurso limitado por el plan cuya tabla vive en OTRO modulo (28/11/2026).
 *
 * <p>{@code organization} decide si un alta entra y muestra el consumo del plan, pero nunca cuenta
 * una tabla ajena: el modulo propietario implementa este puerto y {@code TenantUsageCounter} lo
 * usa para el limite que declara. Hoy lo implementa {@code person} para
 * {@link LimitCode#MAX_PACIENTES}.
 *
 * <p>Fuera del gate el numero es informativo (consumo de la suscripcion, excesos al bajar de
 * plan). Dentro del gate lo invoca {@link PlanGate} con el bloqueo de la suscripcion tomado.
 */
public interface ConteoDeUsoDelPlan {

	/** El limite que cuenta. Un limite tiene a lo sumo una implementacion. */
	LimitCode limite();

	/** Recursos ACTIVOS de la organizacion para ese limite. */
	long contar(long organizationId);
}
