package com.akine.portal.domain;

/** Ciclo de vida del acceso de una persona al portal del paciente. */
public enum EstadoDeAcceso {
	/** Se mando la invitacion y todavia no se acepto. */
	INVITADO,
	/** La persona acepto: tiene cuenta y membership PACIENTE. */
	ACTIVO,
	/** Terminal. La persona puede volver a invitarse en una fila nueva. */
	REVOCADO
}
