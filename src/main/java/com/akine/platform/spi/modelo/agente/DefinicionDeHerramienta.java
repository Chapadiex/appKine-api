package com.akine.platform.spi.modelo.agente;

/**
 * Una herramienta que el modelo puede pedir; el esquema es JSON Schema serializado.
 *
 * <p>{@code diferida}: el proveedor que sepa hacerlo (hoy solo Claude, con tool search) no mete la
 * definicion en el contexto hasta que el modelo la busca. Los demas ignoran el atributo y la mandan.
 */
public record DefinicionDeHerramienta(String nombre, String descripcion, String esquemaJson, boolean diferida) {

	/** Una herramienta fija: siempre en el contexto del modelo. */
	public DefinicionDeHerramienta(String nombre, String descripcion, String esquemaJson) {
		this(nombre, descripcion, esquemaJson, false);
	}
}
