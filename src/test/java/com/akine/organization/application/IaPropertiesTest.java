package com.akine.organization.application;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IaPropertiesTest {

	private static final Map<String, IaProperties.Precio> PRECIOS = Map.of(
			"claude-sonnet-5-5", new IaProperties.Precio(new BigDecimal("2"), new BigDecimal("10"), null, null),
			"claude-haiku-5-5", new IaProperties.Precio(new BigDecimal("0.1"), new BigDecimal("0.5"), null, null));

	@Test
	void con_precio_para_el_modelo_y_los_permitidos_arranca() {
		assertThatCode(() -> new IaProperties(PRECIOS, new BigDecimal("20"), 80, "claude-sonnet-5-5",
				List.of("claude-sonnet-5-5", "claude-haiku-5-5"))).doesNotThrowAnyException();
	}

	@Test
	void un_modelo_permitido_sin_precio_no_deja_arrancar() {
		assertThatThrownBy(() -> new IaProperties(PRECIOS, new BigDecimal("20"), 80, "claude-sonnet-5-5",
				List.of("claude-sonnet-5-5", "claude-opus-5-5")))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("[claude-opus-5-5]");
	}

	@Test
	void el_modelo_del_despliegue_sin_precio_no_deja_arrancar() {
		assertThatThrownBy(() -> new IaProperties(PRECIOS, new BigDecimal("20"), 80, "claude-fable-5-2", List.of()))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("claude-fable-5-2");
	}

	@Test
	void un_precio_sin_salida_cuenta_como_sin_precio() {
		var incompleto = Map.of("m", new IaProperties.Precio(new BigDecimal("2"), null, null, null));
		assertThatThrownBy(() -> new IaProperties(incompleto, new BigDecimal("20"), 80, "m", List.of()))
				.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void el_cupo_por_defecto_tiene_que_ser_mayor_a_cero() {
		assertThatThrownBy(() -> new IaProperties(PRECIOS, BigDecimal.ZERO, 80, null, null))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("cupo-mensual-usd-por-defecto");
	}
}
