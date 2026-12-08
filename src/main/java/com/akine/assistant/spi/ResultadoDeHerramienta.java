package com.akine.assistant.spi;

import java.util.List;
import java.util.Map;

/**
 * Lo que devuelve una herramienta: filas planas que la plantilla del asistente convierte en texto.
 *
 * <p>Sin datos clinicos de contenido: fechas, estados, nombres y montos. Lo que no se puede ver en la
 * pantalla con el mismo permiso no viaja aca.
 *
 * @param filas        una por elemento, con claves estables por intencion (las fija cada plantilla)
 * @param advertencias lo que el usuario tiene que saber para no leer mal el resultado
 * @param enlace       ruta del frontend donde ver el detalle, o {@code null}
 * @param sinPermiso   {@code true} si el servicio rechazo al actor; las filas vienen vacias
 * @param resumen      cifras de TODA la consulta ({@code deuda_abierta}, {@code precio_particular}), que no van
 *                     como fila. Claves {@code [A-Za-z_][A-Za-z_0-9]*}; reservadas y por lo tanto ignoradas:
 *                     {@code total}, {@code filas}, {@code periodo}, {@code enlace}, {@code fN} y
 *                     {@code <campo>_distintos}. Valores escalares; nunca datos de un item del detalle ni
 *                     nombres de personas
 */
public record ResultadoDeHerramienta(
		List<Map<String, Object>> filas,
		List<String> advertencias,
		String enlace,
		boolean sinPermiso,
		Map<String, Object> resumen) {

	public ResultadoDeHerramienta {
		var conValor = new java.util.LinkedHashMap<String, Object>();
		if (resumen != null) resumen.forEach((clave, valor) -> {
			if (valor != null) conValor.put(clave, valor);
		});
		resumen = java.util.Collections.unmodifiableMap(conValor);
		filas = filas == null ? List.of() : List.copyOf(filas);
		advertencias = advertencias == null ? List.of() : List.copyOf(advertencias);
	}

	/** Sin resumen: la forma de casi todas las herramientas. */
	public ResultadoDeHerramienta(List<Map<String, Object>> filas, List<String> advertencias, String enlace,
			boolean sinPermiso) {
		this(filas, advertencias, enlace, sinPermiso, Map.of());
	}

	/**
	 * Lo que se muestra y se redacta: el resumen, si lo hay, como primera fila, y despues el detalle. Con resumen
	 * y sin detalle el resultado no esta vacio.
	 */
	public List<Map<String, Object>> filasConResumen() {
		if (resumen.isEmpty()) return filas;
		return java.util.stream.Stream.concat(java.util.stream.Stream.of(resumen), filas.stream()).toList();
	}

	/**
	 * Aviso para el modelo: por la pregunta, lo pedido lo responde otra herramienta. El agente le da una
	 * oportunidad de consultarla si respondió sin hacerlo. Uso: {@code REDIRIGE + nombre + "."}.
	 */
	public static final String REDIRIGE = "Lo que pide la pregunta lo responde otra herramienta: consultá ";

	/** El servicio dueño del dato rechazo al actor. Se responde con 200 y un texto, no con 403. */
	public static ResultadoDeHerramienta denegado() {
		return new ResultadoDeHerramienta(List.of(), List.of(), null, true);
	}
}
