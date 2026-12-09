package com.akine.organization.application;

import com.akine.organization.domain.exception.OrganizationSlugInvalidException;
import com.akine.platform.spi.tenant.ReglasDeSlug;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * El slug del tenant, que desde el 09/12/2026 es su subdominio (docs/diseno/multitenant-subdominios.md
 * §3.1).
 *
 * <p>El dominio es argentino: acentos y "ñ" entran por el nombre del centro todos los dias y
 * tienen que salir como un slug usable en una URL. Los acentos se DESCARTAN, no se traducen:
 * asi dos nombres iguales tipeados distinto producen el mismo slug y la colision la resuelve
 * el sufijo numerico, en vez de convivir dos tenants que parecen el mismo.
 */
class SlugsTest {

	private static final Predicate<String> NADA_OCUPADO = candidato -> false;
	private static final ReglasDeSlug REGLAS = new ReglasDeSlug();
	private static final String NOMBRE_LARGO =
			"Centro de Kinesiologia y Rehabilitacion Integral del Norte de la Provincia de Cordoba";

	@ParameterizedTest
	@CsvSource({
			"Centro Kine Norte,               centro-kine-norte",
			"Kinesiologia Nuñez,         kinesiologia-nunez",
			"Rehabilitación Integral,    rehabilitacion-integral",
			"  Espacios   Multiples  ,        espacios-multiples",
			"Centro (Kine) 2024!,             centro-kine-2024",
			"---Guiones---Sueltos---,         guiones-sueltos",
			"MAYUSCULAS,                      mayusculas",
			"Salud & Movimiento,              salud-movimiento"
	})
	@DisplayName("La normalizacion baja a minusculas, quita acentos y deja solo a-z0-9 con guiones")
	void la_normalizacion_produce_un_slug_usable(String nombre, String esperado) {
		assertThat(Slugs.normalizar(nombre)).isEqualTo(esperado);
		assertThat(Slugs.derivar(nombre, NADA_OCUPADO, REGLAS)).isEqualTo(esperado);
	}

	@ParameterizedTest
	@CsvSource({
			"abc,                              VALIDO",
			"a1-b2,                            VALIDO",
			"abcdefghijklmnopqrstuvwxyz0123,   VALIDO",
			"ab,                               INVALIDO",
			"abcdefghijklmnopqrstuvwxyz01234,  INVALIDO",
			"-abc,                             INVALIDO",
			"abc-,                             INVALIDO",
			"Abc,                              INVALIDO",
			"ab_c,                             INVALIDO",
			"acme.sub,                         INVALIDO",
			"www,                              RESERVADO",
			"api,                              RESERVADO",
			"plataforma,                       RESERVADO"
	})
	@DisplayName("Formato de 3 a 30 en minusculas, sin guion al borde, y los reservados no son de nadie")
	void las_reglas_de_formato_y_reservados(String slug, ReglasDeSlug.Evaluacion esperada) {
		assertThat(REGLAS.evaluar(slug)).isEqualTo(esperada);
	}

	@Test
	@DisplayName("El despliegue puede sumar reservados por configuracion, sin importar mayusculas")
	void los_reservados_se_extienden_por_configuracion() {
		ReglasDeSlug conExtras = new ReglasDeSlug(List.of(" Intranet ", ""));

		assertThat(conExtras.evaluar("intranet")).isEqualTo(ReglasDeSlug.Evaluacion.RESERVADO);
		assertThat(REGLAS.evaluar("intranet")).isEqualTo(ReglasDeSlug.Evaluacion.VALIDO);
	}

	@Test
	@DisplayName("Un nombre sin ningun caracter latino usable cae en 'centro', nunca en vacio")
	void un_nombre_no_latino_no_deja_el_slug_vacio() {
		assertThat(Slugs.derivar("中文诊所", NADA_OCUPADO, REGLAS)).isEqualTo("centro");
		assertThat(Slugs.derivar("!!! ???", NADA_OCUPADO, REGLAS)).isEqualTo("centro");
	}

	@Test
	@DisplayName("Un nombre largo se recorta a 30 sin dejar un guion colgando")
	void un_nombre_largo_se_recorta_a_30() {
		String slug = Slugs.derivar(NOMBRE_LARGO, NADA_OCUPADO, REGLAS);

		assertThat(slug).hasSizeLessThanOrEqualTo(30).startsWith("centro-de-kinesiologia").doesNotEndWith("-");
		assertThat(REGLAS.esValido(slug)).isTrue();
	}

	@Test
	@DisplayName("Un slug ocupado se resuelve con el primer sufijo numerico libre")
	void un_slug_ocupado_recibe_sufijo() {
		Set<String> ocupados = Set.of("centro-kine-norte", "centro-kine-norte-2");

		assertThat(Slugs.derivar("Centro Kine Norte", ocupados::contains, REGLAS))
				.isEqualTo("centro-kine-norte-3");
	}

	@Test
	@DisplayName("Un nombre que deriva en un reservado o en algo demasiado corto recibe sufijo")
	void reservado_o_corto_se_resuelve_con_sufijo() {
		assertThat(Slugs.derivar("Admin", NADA_OCUPADO, REGLAS)).isEqualTo("admin-2");
		assertThat(Slugs.derivar("Kx", NADA_OCUPADO, REGLAS)).isEqualTo("kx-2");
	}

	@Test
	@DisplayName("El sufijo se agrega recortando la base: el slug nunca supera los 30 caracteres")
	void el_sufijo_no_desborda_el_largo_maximo() {
		Set<String> ocupados = new HashSet<>();
		ocupados.add(Slugs.derivar(NOMBRE_LARGO, NADA_OCUPADO, REGLAS));

		String slug = Slugs.derivar(NOMBRE_LARGO, ocupados::contains, REGLAS);

		assertThat(slug).hasSizeLessThanOrEqualTo(30).endsWith("-2");
		assertThat(REGLAS.esValido(slug)).isTrue();
	}

	@Test
	@DisplayName("Agotados los sufijos legibles se devuelve el ultimo y decide la restriccion unica")
	void agotados_los_intentos_decide_la_restriccion() {
		// Preferimos un 409 explicito antes que un identificador al azar que nadie puede leer
		// por telefono cuando llama a soporte.
		assertThat(Slugs.derivar("Centro Kine Norte", candidato -> true, REGLAS))
				.isEqualTo("centro-kine-norte-50");
	}

	@Test
	@DisplayName("Un slug explicito se normaliza y se acepta si cumple las reglas")
	void un_slug_explicito_valido_se_normaliza() {
		assertThat(Slugs.exigirValido("  Kinesiologia Nuñez  ", REGLAS)).isEqualTo("kinesiologia-nunez");
	}

	@ParameterizedTest
	@ValueSource(strings = {"ab", "!!!", "un-identificador-de-centro-demasiado-largo"})
	@DisplayName("Un slug explicito que no cumple el formato se rechaza, no se recorta en silencio")
	void un_slug_explicito_invalido_se_rechaza(String pedido) {
		assertThatThrownBy(() -> Slugs.exigirValido(pedido, REGLAS))
				.isInstanceOf(OrganizationSlugInvalidException.class)
				.extracting(e -> ((OrganizationSlugInvalidException) e).getMotivo())
				.isEqualTo(ReglasDeSlug.Evaluacion.INVALIDO);
	}

	@Test
	@DisplayName("Un slug explicito reservado se rechaza con motivo RESERVADO")
	void un_slug_explicito_reservado_se_rechaza() {
		assertThatThrownBy(() -> Slugs.exigirValido("WWW", REGLAS))
				.isInstanceOf(OrganizationSlugInvalidException.class)
				.extracting(e -> ((OrganizationSlugInvalidException) e).getMotivo())
				.isEqualTo(ReglasDeSlug.Evaluacion.RESERVADO);
	}
}
