package com.akine.encounter.domain.evolucion;

/**
 * El interruptor de M31 y sus umbrales, ya resueltos de la configuracion del despliegue.
 *
 * <p>Vive en {@code domain} para que {@code application} lo reciba sin depender de
 * {@code infrastructure}, igual que {@code OutboxWorkerSettings} en {@code notification}.
 *
 * @param habilitada         RN-M31-010: apagada, la operacion responde 404
 * @param pacienteHabilitada D1: la pestana Evolucion del paciente. Prendida, la evolucion del caso
 *                           responde aunque M31 o la funcion de IA del centro esten apagadas (sin
 *                           alertas), y existen el resumen de la persona y la comparacion
 */
public record ConfiguracionDeEvolucion(
		boolean habilitada, UmbralesDeEvolucion umbrales, boolean pacienteHabilitada) {

	/** Sin la pestana del paciente: el comportamiento de M31 de siempre. */
	public ConfiguracionDeEvolucion(boolean habilitada, UmbralesDeEvolucion umbrales) {
		this(habilitada, umbrales, false);
	}
}
