package com.akine.encounter.domain.evolucion;

/**
 * Los umbrales de M31, ya resueltos de la configuracion del despliegue.
 *
 * <p>Vive en {@code domain} para que {@code application} lo reciba sin depender de
 * {@code infrastructure}, igual que {@code OutboxWorkerSettings} en {@code notification}.
 *
 * <p>No hay interruptor de servidor: el analisis y la pestana Evolucion del paciente estan siempre
 * disponibles, con la puerta de la historia clinica, y las alertas dependen de la funcion de IA
 * {@code EVOLUCION} del centro.
 */
public record ConfiguracionDeEvolucion(UmbralesDeEvolucion umbrales) {
}
