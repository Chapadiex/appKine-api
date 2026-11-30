package com.akine.organization.domain;

import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.Servicio;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Las reglas del intento de pago que no dependen de Mercado Pago (27–28/11/2026): importes validos,
 * vencimiento a las 48 horas y la acreditacion unica de una compra directa.
 */
class IntentoDePagoTest {

	private static final Instant AHORA = Instant.parse("2026-11-28T15:00:00Z");
	private static final BigDecimal USD = new BigDecimal("30.00");
	private static final BigDecimal CAMBIO = new BigDecimal("1000.00");
	private static final BigDecimal ARS = new BigDecimal("30000.00");

	@Test
	@DisplayName("Un intento nace con total, total en dolares y tipo de cambio mayores a cero")
	void importes_mayores_a_cero() {
		assertThatThrownBy(() -> delCentro(USD, CAMBIO, BigDecimal.ZERO))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("mayor a cero");
		assertThatThrownBy(() -> delCentro(USD, CAMBIO, null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> delCentro(BigDecimal.ZERO, CAMBIO, ARS))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("tipo de cambio");
		assertThatThrownBy(() -> delCentro(null, CAMBIO, ARS)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> delCentro(USD, null, ARS)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> delCentro(USD, new BigDecimal("-1"), ARS))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("Un intento del centro guarda lo cotizado y nace CREADO, en pesos, con 48 horas de vigencia")
	void del_centro() {
		IntentoDePago intento = delCentro(USD, CAMBIO, ARS);

		assertThat(intento.esCompra()).isFalse();
		assertThat(intento.getOrigen()).isEqualTo(OrigenDeIntento.CENTRO);
		assertThat(intento.getOrganizationId()).isEqualTo(10L);
		assertThat(intento.getSubscriptionId()).isEqualTo(20L);
		assertThat(intento.getServicios()).containsExactly(Servicio.ACTIVIDADES);
		assertThat(intento.getAdicionales()).isEmpty();
		assertThat(intento.getMoneda()).isEqualTo(IntentoDePago.MONEDA);
		assertThat(intento.getEstado()).isEqualTo(EstadoDeIntento.CREADO);
		assertThat(intento.getIdempotencyKey()).isEqualTo("clave-centro");
		assertThat(intento.getCreadoPor()).isEqualTo(5L);
		assertThat(intento.getExpiraEn()).isEqualTo(AHORA.plus(IntentoDePago.VIGENCIA));
		assertThat(intento.getVersion()).isZero();
	}

	@Test
	@DisplayName("Un intento CREADO vence a las 48 horas; uno con un pago ya informado, no")
	void vence_solo_si_sigue_creado() {
		IntentoDePago intento = delCentro(USD, CAMBIO, ARS);
		Instant limite = AHORA.plus(IntentoDePago.VIGENCIA);

		assertThat(intento.estadoEfectivo(limite.minusSeconds(1))).isEqualTo(EstadoDeIntento.CREADO);
		assertThat(intento.estadoEfectivo(limite)).isEqualTo(EstadoDeIntento.VENCIDO);

		intento.pendiente("123", "in_process", "pending_contingency");

		assertThat(intento.estadoEfectivo(limite.plusSeconds(3600))).isEqualTo(EstadoDeIntento.PENDIENTE);
	}

	@Test
	@DisplayName("Una compra directa necesita el hash del pedido y nace sin centro")
	void compra_directa_sin_centro() {
		assertThatThrownBy(() -> deCompra(" "))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("hash");
		assertThatThrownBy(() -> deCompra(null)).isInstanceOf(IllegalArgumentException.class);

		IntentoDePago compra = deCompra("hash-del-pedido");

		assertThat(compra.esCompra()).isTrue();
		assertThat(compra.getOrganizationId()).isNull();
		assertThat(compra.getSubscriptionId()).isNull();
		assertThat(compra.getRequestHash()).isEqualTo("hash-del-pedido");
		assertThat(compra.getAdicionales()).containsExactly(Adicional.IA);
	}

	@Test
	@DisplayName("Solo una compra directa se acredita, y una sola vez: ahi recibe su centro y su cobro")
	void se_acredita_una_sola_vez() {
		IntentoDePago compra = deCompra("hash-del-pedido");

		compra.acreditado(10L, 20L, 30L, AHORA);

		assertThat(compra.getEstado()).isEqualTo(EstadoDeIntento.APROBADO);
		assertThat(compra.getOrganizationId()).isEqualTo(10L);
		assertThat(compra.getSubscriptionId()).isEqualTo(20L);
		assertThat(compra.getCobroId()).isEqualTo(30L);
		assertThat(compra.getResueltoEn()).isEqualTo(AHORA);
		assertThatThrownBy(() -> compra.acreditado(11L, 21L, 31L, AHORA))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("una vez");
		assertThatThrownBy(() -> delCentro(USD, CAMBIO, ARS).acreditado(10L, 20L, 30L, AHORA))
				.isInstanceOf(IllegalStateException.class);
	}

	@Test
	@DisplayName("Lo que informa Mercado Pago se guarda recortado al ancho de sus columnas")
	void lo_informado_se_recorta() {
		IntentoDePago intento = delCentro(USD, CAMBIO, ARS);

		intento.rechazado("123", "e".repeat(60), "d".repeat(300), AHORA);

		assertThat(intento.getEstado()).isEqualTo(EstadoDeIntento.RECHAZADO);
		assertThat(intento.getPagoMpId()).isEqualTo("123");
		assertThat(intento.getEstadoMp()).hasSize(40);
		assertThat(intento.getDetalleEstadoMp()).hasSize(200);
	}

	private static IntentoDePago delCentro(BigDecimal totalUsd, BigDecimal arsPorUsd, BigDecimal total) {
		return new IntentoDePago(10L, 20L, "BASE", Set.of(Servicio.ACTIVIDADES), EnumSet.noneOf(Adicional.class), 1,
				USD, BigDecimal.ZERO, totalUsd, arsPorUsd, total, "clave-centro", 5L, AHORA);
	}

	private static IntentoDePago deCompra(String hash) {
		return IntentoDePago.paraCompra("BASE", Set.of(Servicio.KINESIOLOGIA), EnumSet.of(Adicional.IA), 1, USD,
				BigDecimal.ZERO, USD, CAMBIO, ARS, "clave-compra", hash, 99L, AHORA);
	}
}
