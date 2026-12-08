package com.akine.activity.infrastructure;

import com.akine.activity.application.AsistenciaService;
import com.akine.activity.application.ClaseService;
import com.akine.activity.application.ClaseView;
import com.akine.activity.application.DetalleOperativoView;
import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.assistant.spi.ContextoDeConsulta;
import com.akine.assistant.spi.ResultadoDeHerramienta;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ClasesParaElAgenteTest {

	private static com.akine.organization.spi.PermissionEvaluator concedido() {
		var p = mock(com.akine.organization.spi.PermissionEvaluator.class);
		when(p.evaluate(any())).thenReturn(com.akine.organization.spi.PermissionDecision.concedida("CONSULTORIO", false));
		return p;
	}

	private static final Instant AHORA = Instant.parse("2026-11-15T15:00:00Z");

	private static ClaseView clase(long id, String titulo, String inicio) {
		ClaseView c = mock(ClaseView.class);
		when(c.id()).thenReturn(id);
		when(c.titulo()).thenReturn(titulo);
		when(c.inicio()).thenReturn(Instant.parse(inicio));
		return c;
	}

	private final List<ClaseView> semana = List.of(
			clase(1, "Yoga", "2026-11-11T21:00:00Z"),
			clase(2, "Yoga para embarazadas", "2026-11-12T21:00:00Z"),
			clase(3, "Pilates Reformer", "2026-11-13T21:00:00Z"),
			clase(4, "Yoga", "2026-11-17T21:00:00Z"));

	@Test
	void el_titulo_mas_largo_escrito_en_la_pregunta_gana_aunque_el_modelo_lo_acorte() {
		// Los casos XC2 y XC3 de la medicion del 15/11.
		assertThat(ClasesParaElAgente.elegir(semana, "yoga", "quiénes faltaron a la clase de yoga para embarazadas", AHORA))
				.extracting(ClaseView::id).containsExactly(2L);
		assertThat(ClasesParaElAgente.elegir(semana, "pilates", "presentes en pilates reformer ayer", AHORA))
				.extracting(ClaseView::id).containsExactly(3L);
	}

	@Test
	void si_la_pregunta_dice_solo_yoga_vienen_todas_las_de_yoga_las_ya_empezadas_primero() {
		assertThat(ClasesParaElAgente.elegir(semana, "yoga", "quienes vinieron a yoga", AHORA))
				.extracting(ClaseView::id).containsExactly(2L, 1L, 4L);
	}

	@Test
	void una_clase_sin_titulo_se_encuentra_por_el_nombre_de_la_oferta() {
		ClaseView sinTitulo = clase(9, null, "2026-11-16T19:00:00Z");
		when(sinTitulo.ofertaNombre()).thenReturn("Yoga");

		assertThat(ClasesParaElAgente.elegir(List.of(sinTitulo), "yoga", "quienes van a yoga manana", AHORA))
				.extracting(ClaseView::id).containsExactly(9L);
		assertThat(ClasesParaElAgente.nombre(sinTitulo)).isEqualTo("Yoga");
	}

	@Test
	void sin_coincidencias_o_sin_texto_no_hay_clases() {
		assertThat(ClasesParaElAgente.elegir(semana, "zumba", "quienes fueron a zumba", AHORA)).isEmpty();
		assertThat(ClasesParaElAgente.elegir(semana, null, "quienes fueron", AHORA)).isEmpty();
	}

	@Test
	void ejecutar_usa_la_pregunta_original_y_no_solo_el_fragmento_del_modelo() {
		ClaseService clases = mock(ClaseService.class);
		when(clases.listar(any(), eq(3L), any(), any())).thenReturn(semana);
		AsistenciaService asistencias = mock(AsistenciaService.class);
		DetalleOperativoView sinParticipantes = mock(DetalleOperativoView.class);
		when(sinParticipantes.contenido()).thenReturn(List.of());
		when(asistencias.detalleOperativo(any(), eq(3L), anyLong(), anyInt(), anyInt())).thenReturn(sinParticipantes);
		ContextoDeConsulta ctx = new ContextoDeConsulta(LocalDate.of(2026, 11, 15),
				ZoneId.of("America/Argentina/Cordoba"), null, "¿quiénes van a yoga para embarazadas?");

		ResultadoDeHerramienta r = new ClasesParaElAgente(clases, asistencias, concedido(), mock(InscripcionClaseRepository.class)).ejecutar(
				new ActorDelAsistente(11L, false, 7L, 3L, "ADMINISTRATIVO"),
				Map.of("actividad", "yoga", "desde", "2026-11-09", "hasta", "2026-11-20"), ctx);

		assertThat(r.filas()).extracting(f -> f.get("clase")).containsExactly("Yoga para embarazadas");
	}
	@Test
	void persona_filtra_y_usa_periodo_predeterminado_con_asistencia() {
		ClaseService servicio = mock(ClaseService.class);
		when(servicio.listar(any(), eq(3L), any(), any())).thenReturn(semana);
		var repo = mock(InscripcionClaseRepository.class);
		var registro = mock(InscripcionClaseRepository.AsistenciaDePersona.class);
		when(registro.getClaseId()).thenReturn(2L);
		when(repo.asistenciasDePersona(eq(7L), eq(3L), eq(25L), any())).thenReturn(List.of(registro));
		var herramienta = new ClasesParaElAgente(servicio, mock(AsistenciaService.class), concedido(), repo);
		var ctx = new ContextoDeConsulta(LocalDate.of(2026, 11, 15), ZoneId.of("America/Argentina/Cordoba"), null, null);
		var r = herramienta.ejecutar(new ActorDelAsistente(11L, false, 7L, 3L, "ADMINISTRATIVO"),
				Map.of("persona_id", 25, "actividad", "yoga"), ctx);
		assertThat(r.filas()).singleElement().satisfies(f -> {
			assertThat(f.get("clase")).isEqualTo("Yoga para embarazadas");
			assertThat(f.get("resultado")).isEqualTo("SIN TOMAR");
			assertThat(f.get("inicio")).isEqualTo("2026-11-12 18:00");
		});
		assertThat(r.advertencias()).contains("Período consultado: del 2026-10-16 al 2026-11-22.");
		org.mockito.Mockito.verify(servicio).listar(any(), eq(3L), eq(Instant.parse("2026-10-16T03:00:00Z")),
				eq(Instant.parse("2026-11-23T03:00:00Z")));
	}

	@Test
	void deniega_detalle_sin_permiso_y_no_lee_datos() {
		ClaseService servicio = mock(ClaseService.class);
		var permisos = mock(com.akine.organization.spi.PermissionEvaluator.class);
		when(permisos.evaluate(any())).thenReturn(com.akine.organization.spi.PermissionDecision.concedida("CONSULTORIO", false),
				com.akine.organization.spi.PermissionDecision.rechazada(com.akine.organization.spi.DenialKind.NO_PERMISSION));
		var herramienta = new ClasesParaElAgente(servicio, mock(AsistenciaService.class), permisos, mock(InscripcionClaseRepository.class));
		var ctx = new ContextoDeConsulta(LocalDate.of(2026, 11, 15), ZoneId.of("UTC"), null, null);
		assertThat(herramienta.ejecutar(new ActorDelAsistente(11L, false, 7L, 3L, "ADMINISTRATIVO"),
				Map.of("persona_id", 25), ctx).sinPermiso()).isTrue();
		org.mockito.Mockito.verifyNoInteractions(servicio);
	}

	@Test
	void lista_sin_detalle_avisa_truncamiento_y_periodo_y_admite_vacio() {
		ClaseService servicio = mock(ClaseService.class);
		var muchas = java.util.stream.LongStream.range(1, 35)
				.mapToObj(i -> clase(i, "Movimiento", "2026-11-15T15:00:00Z")).toList();
		when(servicio.listar(any(), eq(3L), any(), any())).thenReturn(muchas, List.of());
		var herramienta = new ClasesParaElAgente(servicio, mock(AsistenciaService.class), concedido(), mock(InscripcionClaseRepository.class));
		var ctx = new ContextoDeConsulta(LocalDate.of(2026, 11, 15), ZoneId.of("UTC"), null, null);
		var actor = new ActorDelAsistente(11L, false, 7L, 3L, "ADMINISTRATIVO");
		var r = herramienta.ejecutar(actor, Map.of("incluir", "clases"), ctx);
		assertThat(r.filas()).hasSize(30);
		assertThat(r.advertencias()).contains("Hay 34 resultados; muestro los primeros 30.",
				"Período consultado: del 2026-11-15 al 2026-11-15.");
		assertThat(herramienta.ejecutar(actor, Map.of("incluir", "clases"), ctx).filas()).isEmpty();
	}

	@Test
	void alcance_propio_sin_persona_delega_clases_y_detalle_a_los_servicios() {
		var servicio = mock(ClaseService.class);
		when(servicio.listar(any(), eq(3L), any(), any())).thenReturn(List.of(semana.get(0)));
		var asistencia = mock(AsistenciaService.class);
		var detalle = mock(DetalleOperativoView.class);
		when(detalle.contenido()).thenReturn(List.of());
		when(asistencia.detalleOperativo(any(), eq(3L), eq(1L), eq(0), anyInt())).thenReturn(detalle);
		var permisos = mock(com.akine.organization.spi.PermissionEvaluator.class);
		when(permisos.evaluate(any())).thenReturn(com.akine.organization.spi.PermissionDecision.concedida("ACTIVIDAD_PROPIA", false));
		var herramienta = new ClasesParaElAgente(servicio, asistencia, permisos, mock(InscripcionClaseRepository.class));
		var ctx = new ContextoDeConsulta(LocalDate.of(2026, 11, 15), ZoneId.of("UTC"), null, null);
		var actor = new ActorDelAsistente(11L, false, 7L, 3L, "PROFESIONAL");
		var r = herramienta.ejecutar(actor, Map.of("incluir", "participantes"), ctx);
		assertThat(r.sinPermiso()).isFalse();
		assertThat(r.filas()).hasSize(1);
		org.mockito.Mockito.verify(asistencia).detalleOperativo(any(), eq(3L), eq(1L), eq(0), anyInt());
		assertThat(herramienta.ejecutar(actor, Map.of("persona_id", 25), ctx).sinPermiso()).isTrue();
	}


	@Test
	void una_actividad_nombrada_sin_clases_lo_dice_y_un_mal_uso_sigue_sugiriendo_turnos() {
		assertThat(ClasesParaElAgente.actividadNombrada("Pilates", "en pilates faltaron Carla y Roberto")).isTrue();
		assertThat(ClasesParaElAgente.actividadNombrada("yoga", "vinieron todos menos María a yoga")).isTrue();
		assertThat(ClasesParaElAgente.actividadNombrada("Yoga", "Yoga: faltó María")).isTrue();
		assertThat(ClasesParaElAgente.actividadNombrada("hoy", "¿Quiénes faltaron hoy?")).isFalse();
		assertThat(ClasesParaElAgente.actividadNombrada("Sede Norte", "¿Quiénes faltaron hoy en Sede Norte?")).isFalse();
		assertThat(ClasesParaElAgente.actividadNombrada("Pérez", "¿asistió hoy Pérez?")).isFalse();
		assertThat(ClasesParaElAgente.actividadNombrada("esta_semana", "¿y quién faltó en la otra sede?")).isFalse();
		assertThat(ClasesParaElAgente.actividadNombrada("zumba", "¿quién faltó a yoga?")).isFalse();
	}

	@Test
	void la_fila_de_un_participante_nombra_a_la_persona() {
		var servicio = mock(ClaseService.class);
		when(servicio.listar(any(), eq(3L), any(), any())).thenReturn(List.of(semana.get(0)));
		var participante = mock(com.akine.activity.application.ParticipanteOperativoView.class);
		when(participante.apellido()).thenReturn("Quiroga");
		when(participante.nombre()).thenReturn("Pedro");
		var detalle = mock(DetalleOperativoView.class);
		when(detalle.contenido()).thenReturn(List.of(participante));
		var asistencia = mock(AsistenciaService.class);
		when(asistencia.detalleOperativo(any(), eq(3L), eq(1L), eq(0), anyInt())).thenReturn(detalle);
		var r = new ClasesParaElAgente(servicio, asistencia, concedido(), mock(InscripcionClaseRepository.class)).ejecutar(
				new ActorDelAsistente(11L, false, 7L, 3L, "ADMINISTRATIVO"), Map.of(),
				new ContextoDeConsulta(LocalDate.of(2026, 11, 11), ZoneId.of("UTC"), null, null));
		assertThat(r.filas()).singleElement().satisfies(f -> assertThat(f.get("persona")).isEqualTo("Quiroga, Pedro"));
	}
}
