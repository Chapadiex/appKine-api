package com.akine.person.domain;

/**
 * Que papel de la obra social se adjunta a una prestacion (RQ-REC-09).
 *
 * <p>Cada tipo se guarda en el legajo con una {@link CategoriaAdjunto}: el archivo es uno solo y
 * tambien se ve entre los documentos del paciente. La lista esta repetida en el {@code CHECK} de
 * {@code V61}.
 */
public enum TipoDocumentoDePrestacion {

	ORDEN(CategoriaAdjunto.ORDEN_MEDICA),
	AUTORIZACION(CategoriaAdjunto.AUTORIZACION),
	BONO(CategoriaAdjunto.BONO),
	PLANILLA(CategoriaAdjunto.PLANILLA_ASISTENCIA),
	OTRO(CategoriaAdjunto.OTRO);

	private final CategoriaAdjunto categoria;

	TipoDocumentoDePrestacion(CategoriaAdjunto categoria) {
		this.categoria = categoria;
	}

	/** La categoria con la que el archivo queda en el legajo del paciente. */
	public CategoriaAdjunto categoria() {
		return categoria;
	}
}
