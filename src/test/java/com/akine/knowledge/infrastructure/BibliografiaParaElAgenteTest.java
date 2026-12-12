package com.akine.knowledge.infrastructure;

import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.assistant.spi.BibliografiaDelAgente;
import com.akine.assistant.spi.ContextoDeConsulta;
import com.akine.assistant.spi.ResultadoDeHerramienta;
import com.akine.knowledge.domain.BibliotecaAjustes;
import com.akine.knowledge.spi.BibliotecaDirectory;
import com.akine.knowledge.spi.CaminoBusqueda;
import com.akine.knowledge.spi.PasajeRecuperado;
import com.akine.knowledge.spi.ResultadoBusqueda;
import com.akine.organization.spi.DenialKind;
import com.akine.organization.spi.FuncionIa;
import com.akine.organization.spi.FuncionesIaDelCentro;
import com.akine.organization.spi.PermissionDecision;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BibliografiaParaElAgenteTest {

	private static final ActorDelAsistente ACTOR = new ActorDelAsistente(11L, false, 7L, 3L, "PROFESIONAL");
	private static final ContextoDeConsulta CTX = new ContextoDeConsulta(LocalDate.of(2026, 12, 12),
			ZoneId.of("America/Argentina/Cordoba"), null);

	private final BibliotecaDirectory biblioteca = mock(BibliotecaDirectory.class);
	private final FuncionesIaDelCentro funciones = mock(FuncionesIaDelCentro.class);
	private final PermissionEvaluator permisos = mock(PermissionEvaluator.class);
	private final BibliografiaParaElAgente herramienta = herramienta(true);

	private BibliografiaParaElAgente herramienta(boolean desplegada) {
		return new BibliografiaParaElAgente(biblioteca, new BibliotecaAjustes(desplegada, 1000), funciones, permisos);
	}

	@BeforeEach
	void todoPermitido() {
		when(funciones.prendida(7L, FuncionIa.BIBLIOTECA)).thenReturn(true);
		when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO", false));
		when(biblioteca.hayLibrosListos(7L)).thenReturn(true);
	}

	@Test
	void esta_disponible_con_el_permiso_de_consultar_en_la_sede_y_la_funcion_prendida() {
		assertThat(herramienta.disponiblePara(ACTOR)).isTrue();

		ArgumentCaptor<PermissionQuery> consulta = ArgumentCaptor.forClass(PermissionQuery.class);
		verify(permisos).evaluate(consulta.capture());
		assertThat(consulta.getValue().permissionCode()).isEqualTo("biblioteca:consultar");
		assertThat(consulta.getValue().consultorioId()).isEqualTo(3L);
	}

	@Test
	void no_esta_disponible_sin_permiso_con_la_funcion_apagada_o_sin_despliegue() {
		assertThat(herramienta(false).disponiblePara(ACTOR)).isFalse();

		when(permisos.evaluate(any())).thenReturn(PermissionDecision.rechazada(DenialKind.values()[1]));
		assertThat(herramienta.disponiblePara(ACTOR)).isFalse();
		assertThat(herramienta.ejecutar(ACTOR, Map.of("pregunta", "lumbalgia"), CTX).sinPermiso()).isTrue();

		when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO", false));
		when(funciones.prendida(7L, FuncionIa.BIBLIOTECA)).thenReturn(false);
		assertThat(herramienta.disponiblePara(ACTOR)).isFalse();
		verify(biblioteca, never()).buscar(anyLong(), anyString(), anyInt());
	}

	@Test
	void devuelve_solo_los_pasajes_que_superan_el_corte() {
		when(biblioteca.buscar(7L, "lumbalgia", BibliografiaParaElAgente.PASAJES)).thenReturn(resultado(
				new PasajeRecuperado(1, "Libro sintetico", 41, 43, "Ejercicio progresivo", 0.9, true),
				new PasajeRecuperado(2, "Otro libro", 5, 5, "Nada que ver", 0.4, false)));

		ResultadoDeHerramienta r = herramienta.ejecutar(ACTOR, Map.of("pregunta", "lumbalgia"), CTX);

		assertThat(r.filas()).containsExactly(Map.of(BibliografiaDelAgente.LIBRO_ID, 1L,
				BibliografiaDelAgente.TITULO, "Libro sintetico", BibliografiaDelAgente.PAGINA_DESDE, 41,
				BibliografiaDelAgente.PAGINA_HASTA, 43, BibliografiaDelAgente.TEXTO, "Ejercicio progresivo"));
		assertThat(r.advertencias()).isEmpty();
	}

	@Test
	void sin_pasajes_sobre_el_corte_no_devuelve_filas() {
		when(biblioteca.buscar(anyLong(), anyString(), anyInt())).thenReturn(resultado(
				new PasajeRecuperado(2, "Otro libro", 5, 5, "Nada que ver", 0.4, false)));

		ResultadoDeHerramienta r = herramienta.ejecutar(ACTOR, Map.of("pregunta", "ondas de choque"), CTX);

		assertThat(r.filas()).isEmpty();
		assertThat(r.advertencias()).isEmpty();
	}

	@Test
	void sin_libros_lo_avisa_y_no_busca() {
		when(biblioteca.hayLibrosListos(7L)).thenReturn(false);

		ResultadoDeHerramienta r = herramienta.ejecutar(ACTOR, Map.of("pregunta", "lumbalgia"), CTX);

		assertThat(r.filas()).isEmpty();
		assertThat(r.advertencias()).containsExactly(BibliografiaDelAgente.SIN_LIBROS);
		verify(biblioteca, never()).buscar(anyLong(), anyString(), anyInt());
	}

	@Test
	void sin_pregunta_es_un_error_de_entrada() {
		assertThatThrownBy(() -> herramienta.ejecutar(ACTOR, Map.of(), CTX))
				.isInstanceOf(IllegalArgumentException.class);
	}

	private static ResultadoBusqueda resultado(PasajeRecuperado... pasajes) {
		return new ResultadoBusqueda(CaminoBusqueda.VECTOR, 0.8, false, List.of(pasajes));
	}
}
