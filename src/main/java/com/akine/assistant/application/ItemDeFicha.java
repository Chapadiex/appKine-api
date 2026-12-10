package com.akine.assistant.application;

/**
 * Un dato que el dictado cargaria en la ficha, con la cita del dictado de donde sale.
 *
 * <p>{@code valor} es el dato: la descripcion (antecedente, observacion), el texto (ocupacion, detalle,
 * otra condicion), el numero en kg o cm (peso, altura), el codigo de la condicion o el nivel de actividad.
 * {@code tipo} solo se usa en {@link CampoDeFicha#ANTECEDENTE}; {@code anio} y {@code zona}, tambien.
 * {@code vecesPorSemana} solo se usa en {@link CampoDeFicha#DETALLE_ACTIVIDAD}: la frecuencia dicha
 * ("tres veces por semana" es 3), de 1 a 7.
 */
public record ItemDeFicha(
		CampoDeFicha campo,
		String tipo,
		String valor,
		Integer anio,
		String zona,
		String cita,
		OrigenDeItemDeFicha origen,
		Integer vecesPorSemana) {

	/** Un item sin frecuencia: todos los campos salvo el detalle de la actividad. */
	public ItemDeFicha(CampoDeFicha campo, String tipo, String valor, Integer anio, String zona, String cita,
			OrigenDeItemDeFicha origen) {
		this(campo, tipo, valor, anio, zona, cita, origen, null);
	}

	ItemDeFicha conValor(String nuevoValor) {
		return new ItemDeFicha(campo, tipo, nuevoValor, anio, zona, cita, origen, vecesPorSemana);
	}

	ItemDeFicha sinAnio() {
		return new ItemDeFicha(campo, tipo, valor, null, zona, cita, origen, vecesPorSemana);
	}

	ItemDeFicha sinZona() {
		return new ItemDeFicha(campo, tipo, valor, anio, null, cita, origen, vecesPorSemana);
	}

	/** Una observacion sin campo propio: el texto tal cual, con su origen. */
	static ItemDeFicha observacion(String texto, OrigenDeItemDeFicha origen) {
		return new ItemDeFicha(CampoDeFicha.OBSERVACION, null, texto, null, null, texto, origen);
	}

	/** Una condicion de la lista que el paciente nego ("no es hipertenso"): la pantalla la saca de la ficha. */
	static ItemDeFicha condicionNegada(String codigo, String cita) {
		return new ItemDeFicha(CampoDeFicha.CONDICION, null, codigo, null, null, cita, OrigenDeItemDeFicha.NEGADO);
	}
}
