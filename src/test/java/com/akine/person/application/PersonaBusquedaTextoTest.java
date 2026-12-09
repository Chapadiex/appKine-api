package com.akine.person.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PersonaBusquedaTextoTest {

	private static String patronNombre(String q) {
		return new PersonaBusqueda(q, null, null).patronNombre();
	}

	private static String patronClave(String q) {
		return new PersonaBusqueda(q, null, null).patronClave();
	}

	@Test
	@DisplayName("'Apellido, Nombre' se busca sin la coma")
	void sin_coma() {
		assertThat(patronNombre("gomez, martina")).isEqualTo("%GOMEZ MARTINA%");
		assertThat(patronNombre("GÓMEZ,Martína")).isEqualTo("%GOMEZ MARTINA%");
	}

	@Test
	@DisplayName("'DNI 123' se busca como el numero, sin el tipo de documento")
	void sin_prefijo_de_documento() {
		assertThat(patronClave("DNI 30.111.222")).isEqualTo("%30111222%");
		assertThat(patronClave("dni30111222")).isEqualTo("%30111222%");
		assertThat(patronClave("Pasaporte AB123")).isEqualTo("%PASAPORTEAB123%");
		assertThat(patronNombre("dni martina")).isEqualTo("%DNI MARTINA%");
		assertThat(patronNombre(null)).isEqualTo("%");
	}
}
