package com.akine.assistant.spi;

/**
 * Lo que comparten el agente y la herramienta de la bibliografia del centro (la implementa
 * {@code knowledge}): el agente la reconoce por nombre porque su resultado no son datos de la sede.
 */
public final class BibliografiaDelAgente {

	public static final String NOMBRE = "buscar_en_bibliografia";

	/** Advertencia de la herramienta cuando el centro no tiene ningun libro activo y listo. */
	public static final String SIN_LIBROS = "El centro no tiene libros listos en la bibliografia.";

	/** Claves de sus filas: un pasaje por fila. */
	public static final String LIBRO_ID = "libro_id";
	public static final String TITULO = "titulo";
	public static final String PAGINA_DESDE = "pagina_desde";
	public static final String PAGINA_HASTA = "pagina_hasta";
	public static final String TEXTO = "texto";

	private BibliografiaDelAgente() {
	}
}
