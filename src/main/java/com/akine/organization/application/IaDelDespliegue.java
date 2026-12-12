package com.akine.organization.application;

import com.akine.organization.spi.FuncionIa;

/**
 * Que funciones de IA ofrece este despliegue. El asistente y la evolucion existen siempre; la
 * biblioteca depende de {@code akine.biblioteca.enabled} (carga el modelo local), y las sugerencias
 * citan de ella. Lo que el despliegue ofrece, lo prende o apaga cada centro.
 */
public record IaDelDespliegue(boolean biblioteca) {

	public boolean ofrece(FuncionIa funcion) {
		return switch (funcion) {
			case ASISTENTE, EVOLUCION -> true;
			case SUGERENCIAS, BIBLIOTECA -> biblioteca;
		};
	}
}
