package com.akine.organization.application;

import com.akine.organization.domain.port.IaConsumoRepositoryPort;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Costo estimado por modelo (con los precios del 07/12/2026) y registro que nunca hace fallar a quien consulta. */
class RegistroDeConsumoDeIaTest {

	private static final IaProperties.Precio SONNET = new IaProperties.Precio(new BigDecimal("2.00"),
			new BigDecimal("10.00"), new BigDecimal("0.10"), null);
	private static final IaProperties.Precio HAIKU = new IaProperties.Precio(new BigDecimal("0.10"),
			new BigDecimal("0.50"), new BigDecimal("0.01"), null);
	private final PreciosDeIa precios = new PreciosDeIa(new IaProperties(
			Map.of("claude-sonnet-5-5", SONNET, "claude-haiku-5-5", HAIKU), new BigDecimal("20"), 80, null, null));
	private final IaConsumoRepositoryPort consumo = mock(IaConsumoRepositoryPort.class);
	private final Clock reloj = Clock.fixed(Instant.parse("2026-12-07T23:30:00Z"), ZoneOffset.UTC);
	private final RegistroDeConsumoDeIa registro = new RegistroDeConsumoDeIa(consumo, precios, reloj);

	@Test
	void el_costo_de_sonnet_suma_entrada_salida_y_cache_leida_y_escrita_a_1_25_veces_la_entrada() {
		// 1M entrada = 2.00; 1M salida = 10.00; 1M cache leida = 0.10; 1M cache escrita = 2.50
		assertThat(precios.costo("claude-sonnet-5-5", 1_000_000, 1_000_000, 1_000_000, 1_000_000))
				.hasValueSatisfying(c -> assertThat(c).isEqualByComparingTo("14.60"));
		assertThat(precios.costo("claude-haiku-5-5", 1_000_000, 1_000_000, 1_000_000, 1_000_000))
				.hasValueSatisfying(c -> assertThat(c).isEqualByComparingTo("0.735"));
		assertThat(precios.costo("claude-sonnet-5-5", 12_345, 678, 0, 0))
				.hasValueSatisfying(c -> assertThat(c).isEqualByComparingTo("0.031470"));
	}

	@Test
	void la_cache_escrita_configurada_manda_sobre_el_factor() {
		var conPrecio = new PreciosDeIa(new IaProperties(Map.of("m", new IaProperties.Precio(new BigDecimal("2"),
				new BigDecimal("10"), null, new BigDecimal("4"))), new BigDecimal("20"), 80, null, null));

		assertThat(conPrecio.costo("m", 0, 0, 1_000_000, 1_000_000))
				.hasValueSatisfying(c -> assertThat(c).isEqualByComparingTo("4.20"));
	}

	@Test
	void la_cache_escrita_con_ttl_de_una_hora_se_cobra_al_doble_de_la_entrada() {
		// De 1M escrita, 400k a 1 hora (2 x 2.00) y 600k a 5 minutos (1,25 x 2.00).
		registro.registrar(7, com.akine.platform.spi.modelo.FuncionDeIa.ASISTENTE, "claude-sonnet-5-5", 0, 0, 0, 1_000_000, 400_000);

		var costo = ArgumentCaptor.forClass(BigDecimal.class);
		verify(consumo).sumar(eq(7L), any(), any(), any(), eq(1), eq(0L), eq(0L), eq(0L), eq(1_000_000L), costo.capture(), any());
		assertThat(costo.getValue()).isEqualByComparingTo("3.10");
	}

	@Test
	void registra_con_el_dia_utc_la_funcion_el_modelo_y_el_costo() {
		registro.registrar(7, com.akine.platform.spi.modelo.FuncionDeIa.ASISTENTE, "claude-haiku-5-5", 1_000_000, 0, 0, 0);

		var costo = ArgumentCaptor.forClass(BigDecimal.class);
		verify(consumo).sumar(eq(7L), eq(LocalDate.of(2026, 12, 7)), eq("asistente"), eq("claude-haiku-5-5"),
				eq(1), eq(1_000_000L), eq(0L), eq(0L), eq(0L), costo.capture(), any());
		assertThat(costo.getValue()).isEqualByComparingTo("0.10");
	}

	@Test
	void un_modelo_sin_precio_se_registra_con_costo_nulo() {
		registro.registrar(7, com.akine.platform.spi.modelo.FuncionDeIa.DICTADO, "modelo-que-nadie-cargo", 500, 100, 0, 0);

		verify(consumo).sumar(eq(7L), any(), eq("dictado"), eq("modelo-que-nadie-cargo"), eq(1), eq(500L), eq(100L), eq(0L),
				eq(0L), eq(null), any());
	}

	@Test
	void sin_tokens_no_es_una_consulta_que_cueste_y_si_la_base_falla_no_lanza() {
		registro.registrar(7, com.akine.platform.spi.modelo.FuncionDeIa.ASISTENTE, "claude-sonnet-5-5", 0, 0, 0, 0);
		verify(consumo, never()).sumar(anyLong(), any(), any(), any(), anyInt(), anyLong(), anyLong(), anyLong(), anyLong(), any(), any());

		doThrow(new IllegalStateException("base caida")).when(consumo).sumar(anyLong(), any(), any(), any(), anyInt(), anyLong(),
				anyLong(), anyLong(), anyLong(), any(), any());
		assertThatCode(() -> registro.registrar(7, com.akine.platform.spi.modelo.FuncionDeIa.ASISTENTE, "claude-sonnet-5-5", 10, 10, 0, 0)).doesNotThrowAnyException();
	}

	@Test
	void un_paso_previo_suma_tokens_y_costo_pero_no_una_consulta() {
		registro.registrarPasoPrevio(7, com.akine.platform.spi.modelo.FuncionDeIa.BIBLIOTECA, "claude-haiku-5-5",
				1_000_000, 0, 0, 0);

		var costo = ArgumentCaptor.forClass(BigDecimal.class);
		verify(consumo).sumar(eq(7L), any(), eq("biblioteca"), eq("claude-haiku-5-5"), eq(0), eq(1_000_000L), eq(0L),
				eq(0L), eq(0L), costo.capture(), any());
		assertThat(costo.getValue()).isEqualByComparingTo("0.10");
	}
}
