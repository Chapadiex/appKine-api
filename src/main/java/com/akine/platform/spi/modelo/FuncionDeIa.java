package com.akine.platform.spi.modelo;

/** Las funciones que consumen IA. {@link #codigo()} es lo que se guarda en el consumo: no cambiarlo. */
public enum FuncionDeIa {
	ASISTENTE("asistente"),
	BIBLIOTECA("biblioteca"),
	SUGERENCIAS("sugerencias"),
	DICTADO("dictado");

	private final String codigo;

	FuncionDeIa(String codigo) {
		this.codigo = codigo;
	}

	public String codigo() {
		return codigo;
	}
}
