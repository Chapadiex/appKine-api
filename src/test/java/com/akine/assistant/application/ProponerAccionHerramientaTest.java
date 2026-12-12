package com.akine.assistant.application;

import com.akine.assistant.application.RespuestaDelAsistente.Resultado;
import com.akine.assistant.domain.AsistenteAjustes;
import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.assistant.spi.ContextoDeConsulta;
import com.akine.assistant.spi.HerramientaDelAgente;
import com.akine.assistant.spi.PedidoDeAccion;
import com.akine.assistant.spi.ResultadoDeHerramienta;
import com.akine.organization.spi.PermissionEvaluator;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** {@code proponer_accion} con el nombre dicho y sin {@code persona_id}: lo resuelve buscar_persona. */
class ProponerAccionHerramientaTest {

	private static final ActorDelAsistente ACTOR = new ActorDelAsistente(11L, false, 7L, 3L, "ADMINISTRATIVO");
	private static final ContextoDeConsulta CTX = new ContextoDeConsulta(LocalDate.of(2026, 11, 23),
			ZoneId.of("America/Argentina/Cordoba"), null);

	private static HerramientaDelAgente herramienta(String nombre, List<Map<String, Object>> filas) {
		return new HerramientaDelAgente() {
			@Override
			public String nombre() {
				return nombre;
			}

			@Override
			public String descripcion() {
				return nombre;
			}

			@Override
			public String esquemaEntrada() {
				return "{\"type\":\"object\"}";
			}

			@Override
			public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada,
					ContextoDeConsulta ctx) {
				return new ResultadoDeHerramienta(filas, List.of(), null, false);
			}
		};
	}

	@Test
	@SuppressWarnings("unchecked")
	void un_nombre_con_una_sola_coincidencia_arma_la_tarjeta_de_esa_persona() {
		AccionesDelAsistente acciones = mock(AccionesDelAsistente.class);
		when(acciones.proponerPedido(any(), any(), any())).thenReturn(new RespuestaDelAsistente(
				AccionesDelAsistente.TEXTO_PROPUESTA, Interpretacion.FUERA_DE_ALCANCE, List.of(), List.of(), null,
				List.of(), Resultado.PROPUESTA));
		Map<String, Object> pedro = Map.of("persona_id", 42L, "persona", "Quiroga, Pedro");
		ObjectProvider<CatalogoDeHerramientas> proveedor = mock(ObjectProvider.class);
		when(proveedor.getIfAvailable()).thenReturn(new CatalogoDeHerramientas(List.of(
				herramienta(ProponerAccionHerramienta.BUSCAR_PERSONA, List.of(pedro)),
				herramienta(ProponerAccionHerramienta.DATOS_PERSONA, List.of(pedro)))));
		ProponerAccionHerramienta proponer = new ProponerAccionHerramienta(
				new AsistenteAjustes(true, Duration.ofSeconds(5), false, true, Duration.ofMinutes(15)),
				mock(PermissionEvaluator.class), acciones, proveedor);

		RespuestaDelAsistente r = proponer.proponer(ACTOR, CTX, "Pedro Quiroga pagó 15.000 en efectivo",
				Map.of("tipo", "PAGO", "persona", "Pedro Quiroga", "monto", 15000, "medio", "EFECTIVO"));

		assertThat(r.resultado()).isEqualTo(Resultado.PROPUESTA);
		ArgumentCaptor<PedidoDeAccion> pedido = ArgumentCaptor.forClass(PedidoDeAccion.class);
		verify(acciones).proponerPedido(eq(ACTOR), eq(CTX.zona()), pedido.capture());
		assertThat(pedido.getValue().personaId()).isEqualTo(42L);
		assertThat(pedido.getValue().personaNombre()).isEqualTo("Quiroga, Pedro");
	}

	@Test
	@SuppressWarnings("unchecked")
	void un_alta_con_todo_en_persona_vuelve_al_modelo_para_separar_los_datos() {
		AccionesDelAsistente acciones = mock(AccionesDelAsistente.class);
		ProponerAccionHerramienta proponer = new ProponerAccionHerramienta(
				new AsistenteAjustes(true, Duration.ofSeconds(5), false, true, Duration.ofMinutes(15)),
				mock(PermissionEvaluator.class), acciones, mock(ObjectProvider.class));

		org.assertj.core.api.Assertions.assertThatThrownBy(() -> proponer.proponer(ACTOR, CTX,
				"nuevo paciente Carlos Ruiz DNI 30111222",
				Map.of("tipo", "PACIENTE_ALTA", "persona", "Carlos Ruiz DNI 30111222")))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("'datos'");
		org.mockito.Mockito.verifyNoInteractions(acciones);
	}

	@Test
	@SuppressWarnings("unchecked")
	void un_turno_lleva_servicio_profesional_dia_y_hora_tal_como_se_dijeron() {
		AccionesDelAsistente acciones = mock(AccionesDelAsistente.class);
		when(acciones.proponerPedido(any(), any(), any())).thenReturn(new RespuestaDelAsistente(
				AccionesDelAsistente.TEXTO_PROPUESTA, Interpretacion.FUERA_DE_ALCANCE, List.of(), List.of(), null,
				List.of(), Resultado.PROPUESTA));
		Map<String, Object> juan = Map.of("persona_id", 42L, "persona", "Strudel, Juan");
		ObjectProvider<CatalogoDeHerramientas> proveedor = mock(ObjectProvider.class);
		when(proveedor.getIfAvailable()).thenReturn(new CatalogoDeHerramientas(List.of(
				herramienta(ProponerAccionHerramienta.DATOS_PERSONA, List.of(juan)))));
		ProponerAccionHerramienta proponer = new ProponerAccionHerramienta(
				new AsistenteAjustes(true, Duration.ofSeconds(5), false, true, Duration.ofMinutes(15)),
				mock(PermissionEvaluator.class), acciones, proveedor);

		proponer.proponer(ACTOR, CTX, "Agendale a Juan Strudel kinesiología el martes a las 10 con Laura",
				Map.of("tipo", "TURNO", "persona_id", 42, "oferta", "kinesiología", "profesional", "Laura",
						"fecha", "2026-11-24", "hora", "10", "observaciones", "Primera vez"));

		ArgumentCaptor<PedidoDeAccion> pedido = ArgumentCaptor.forClass(PedidoDeAccion.class);
		verify(acciones).proponerPedido(eq(ACTOR), eq(CTX.zona()), pedido.capture());
		assertThat(pedido.getValue().tipo()).isEqualTo(com.akine.assistant.spi.TipoDeAccion.TURNO);
		assertThat(pedido.getValue().personaNombre()).isEqualTo("Strudel, Juan");
		assertThat(pedido.getValue().turno()).isEqualTo(new PedidoDeAccion.TurnoPedido("kinesiología", null, "Laura",
				null, LocalDate.of(2026, 11, 24), java.time.LocalTime.of(10, 0), "Primera vez"));
	}

	@Test
	void la_fecha_y_la_hora_se_leen_y_lo_que_no_se_dijo_queda_vacio() {
		LocalDate hoy = LocalDate.of(2026, 11, 23);

		assertThat(ProponerAccionHerramienta.turno(Map.of("fecha", "mañana", "hora", "9.15hs"), hoy))
				.satisfies(t -> {
					assertThat(t.fecha()).isEqualTo(hoy.plusDays(1));
					assertThat(t.hora()).isEqualTo(java.time.LocalTime.of(9, 15));
				});
		assertThat(ProponerAccionHerramienta.turno(Map.of("oferta", "kine"), hoy))
				.satisfies(t -> {
					assertThat(t.fecha()).as("nunca se completa").isNull();
					assertThat(t.hora()).isNull();
				});
		org.assertj.core.api.Assertions.assertThatThrownBy(() -> ProponerAccionHerramienta.turno(
				Map.of("hora", "25:00"), hoy)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("'hora'");
		org.assertj.core.api.Assertions.assertThatThrownBy(() -> ProponerAccionHerramienta.turno(
				Map.of("fecha", "el martes"), hoy)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("'fecha'");
		org.assertj.core.api.Assertions.assertThatThrownBy(() -> ProponerAccionHerramienta.turno(
				Map.of("observaciones", "x".repeat(501)), hoy)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@SuppressWarnings("unchecked")
	void el_esquema_ofrece_turno_y_dice_que_no_invente_fecha_ni_hora() throws Exception {
		ProponerAccionHerramienta proponer = new ProponerAccionHerramienta(
				new AsistenteAjustes(true, Duration.ofSeconds(5), false, true, Duration.ofMinutes(15)),
				mock(PermissionEvaluator.class), mock(AccionesDelAsistente.class), mock(ObjectProvider.class));

		var esquema = tools.jackson.databind.json.JsonMapper.builder().build().readTree(proponer.esquemaEntrada());

		assertThat(esquema.get("properties").get("tipo").get("enum").toString()).contains("\"TURNO\"")
				.doesNotContain("LLEGADA");
		assertThat(esquema.get("properties").get("observaciones").get("maxLength").asInt()).isEqualTo(500);
		for (String campo : List.of("oferta", "oferta_id", "profesional", "profesional_id", "fecha", "hora")) {
			assertThat(esquema.get("properties").has(campo)).as(campo).isTrue();
		}
		assertThat(proponer.descripcion()).contains("TURNO").contains("nunca las inventes");
	}
}
