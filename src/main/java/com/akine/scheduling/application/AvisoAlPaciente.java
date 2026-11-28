package com.akine.scheduling.application;

/**
 * Que paso con el aviso al paciente de un turno cancelado o movido en lote (RQ-CAL-02).
 *
 * <p>Los avisos salen por correo. Quien no tiene correo cargado no recibe nada, y la recepcion
 * necesita saberlo para llamarlo: por eso viaja el telefono <b>solo</b> cuando no hubo correo.
 *
 * @param estado   {@code ENCOLADO}: el correo quedo en la cola de envio. {@code SIN_CORREO}: la ficha no
 *                 tiene correo y no se aviso
 * @param telefono el telefono de la ficha, solo en {@code SIN_CORREO}; {@code null} si tampoco tiene
 */
public record AvisoAlPaciente(String estado, String telefono) {

	public static final String ENCOLADO = "ENCOLADO";
	public static final String SIN_CORREO = "SIN_CORREO";
}
