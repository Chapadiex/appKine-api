package com.akine.platform.spi.modelo.agente;

import java.util.List;

/**
 * Una respuesta del modelo: texto y/o llamadas a herramientas.
 *
 * @param crudo contenido nativo del proveedor (en Claude, los bloques con pensamiento), para reenviarlo
 *              sin cambios
 */
public record TurnoDelAgente(String texto, List<LlamadaAHerramienta> llamadas, Object crudo, UsoDelModelo uso) {

	public TurnoDelAgente {
		llamadas = llamadas == null ? List.of() : List.copyOf(llamadas);
	}

	/** Aviso que el proveedor agrega al texto cuando el modelo agoto el largo maximo de la respuesta. */
	public static final String CORTADA = "(La respuesta quedo incompleta: se alcanzo el largo maximo de la respuesta.)";

	/** {@code true} si el proveedor corto el turno por largo: el texto esta a medias. */
	public boolean cortado() {
		return texto != null && texto.endsWith(CORTADA);
	}

	/** {@code true} si el modelo no pidio ninguna herramienta: la respuesta es final. */
	public boolean terminado() {
		return llamadas.isEmpty();
	}
}
