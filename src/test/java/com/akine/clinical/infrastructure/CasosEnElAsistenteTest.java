package com.akine.clinical.infrastructure;

import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionDecision;
import com.akine.assistant.spi.ContextoDeConsulta;
import com.akine.assistant.spi.ResultadoDeHerramienta;
import com.akine.clinical.application.CasoClinicoService;
import com.akine.clinical.application.CasoClinicoView;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CasosEnElAsistenteTest {

	private static PermissionEvaluator concedido() {
		PermissionEvaluator evaluador = mock(PermissionEvaluator.class);
		when(evaluador.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO", false));
		return evaluador;
	}

	private static final ActorDelAsistente ACTOR = new ActorDelAsistente(11L, false, 7L, 3L, "PROFESIONAL");
	private static final ContextoDeConsulta CTX = new ContextoDeConsulta(LocalDate.of(2026, 11, 23),
			ZoneId.of("America/Argentina/Cordoba"), null);

	private final CasoClinicoService casos = mock(CasoClinicoService.class);
	private final CasosEnElAsistente herramienta = new CasosEnElAsistente(casos, concedido());

	private static CasoClinicoView caso(long id) {
		return new CasoClinicoView(id, 70L, (int) id, 42L, 3L, "Kinesiologia", "dx", "obj", "ABIERTO",
				Instant.parse("2026-11-01T12:00:00Z"), 11L, null, null, null, List.of(), 0L, null, null);
	}

	@Test
	void describe_la_herramienta() {
		assertThat(herramienta.nombre()).isEqualTo("casos_persona");
		assertThat(herramienta.descripcion()).isNotBlank();
		assertThat(herramienta.esquemaEntrada()).contains("persona_id");
	}

	@Test
	void lista_los_casos_sin_diagnostico() {
		when(casos.listarDePersona(any(), eq(20L), eq(true), anyString())).thenReturn(Optional.of(List.of(caso(1))));

		ResultadoDeHerramienta r = herramienta.ejecutar(ACTOR, Map.of("persona_id", 20), CTX);

		assertThat(r.filas()).singleElement().satisfies(f -> {
			assertThat(f).containsEntry("caso_id", 1L).containsEntry("oferta", "Kinesiologia")
					.containsEntry("estado", "ABIERTO").containsEntry("abierto_en", "2026-11-01 09:00");
			assertThat(f).doesNotContainKeys("diagnostico", "diagnosticoPresuntivo");
		});
		assertThat(r.advertencias()).isEmpty();
	}

	@Test
	void sin_historia_no_encuentra_la_persona() {
		when(casos.listarDePersona(any(), anyLong(), anyBoolean(), anyString())).thenReturn(Optional.empty());

		assertThat(herramienta.ejecutar(ACTOR, Map.of("persona_id", 20), CTX).advertencias())
				.containsExactly("No encontré esa persona");
	}

	@Test
	void corta_en_el_tope_y_avisa() {
		when(casos.listarDePersona(any(), anyLong(), anyBoolean(), anyString())).thenReturn(Optional.of(
				IntStream.rangeClosed(1, 55).mapToObj(CasosEnElAsistenteTest::caso).toList()));

		ResultadoDeHerramienta r = herramienta.ejecutar(ACTOR, Map.of("persona_id", 20), CTX);

		assertThat(r.filas()).hasSize(50);
		assertThat(r.advertencias()).singleElement().asString().contains("55");
	}

	@Test
	void no_devuelve_casos_de_otra_sede_ni_cuenta_sus_filas_en_el_aviso() {
		var local = caso(1);
		var otraSede = new CasoClinicoView(2, 70L, 2, 43L, 9L, "Otra sede", "dx ajeno", "obj",
				"ABIERTO", Instant.now(), 11L, null, null, null, List.of(), 0L, null, null);
		when(casos.listarDePersona(any(), anyLong(), anyBoolean(), anyString()))
				.thenReturn(Optional.of(java.util.stream.Stream.concat(
						java.util.stream.Stream.of(local), IntStream.range(0, 55).mapToObj(i -> otraSede)).toList()));
		var r = herramienta.ejecutar(ACTOR, Map.of("persona_id", 20, "consultorio_id", 9), CTX);
		assertThat(r.filas()).singleElement().satisfies(f -> assertThat(f).containsEntry("caso_id", 1L));
		assertThat(r.advertencias()).isEmpty();
	}

	@Test
	void cambia_los_resultados_solo_si_cambia_el_contexto_del_actor() {
		var enTres = caso(1);
		var enNueve = new CasoClinicoView(2, 70L, 2, 43L, 9L, "Otra sede", "dx", "obj",
				"ABIERTO", Instant.now(), 11L, null, null, null, List.of(), 0L, null, null);
		when(casos.listarDePersona(any(), anyLong(), anyBoolean(), anyString()))
				.thenReturn(Optional.of(List.of(enTres, enNueve)));
		var actorEnNueve = new ActorDelAsistente(ACTOR.accountId(), false, ACTOR.organizationId(), 9L, "PROFESIONAL");
		assertThat(herramienta.ejecutar(actorEnNueve, Map.of("persona_id", 20), CTX).filas())
				.singleElement().satisfies(f -> assertThat(f).containsEntry("caso_id", 2L));
	}

	@Test
	void sin_organizacion_es_denegado_y_sin_persona_es_error() {
		ActorDelAsistente sinOrg = new ActorDelAsistente(11L, false, null, null, "PROFESIONAL");
		assertThat(herramienta.ejecutar(sinOrg, Map.of("persona_id", 20), CTX).sinPermiso()).isTrue();
		var sinSede = new ActorDelAsistente(11L, false, 7L, null, "PROFESIONAL");
		assertThat(herramienta.ejecutar(sinSede, Map.of("persona_id", 20), CTX).sinPermiso()).isTrue();
		assertThatThrownBy(() -> herramienta.ejecutar(ACTOR, Map.of(), CTX))
				.isInstanceOf(IllegalArgumentException.class);
		verifyNoInteractions(casos);
	}
}
