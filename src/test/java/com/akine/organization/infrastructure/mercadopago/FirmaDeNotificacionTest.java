package com.akine.organization.infrastructure.mercadopago;

import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

class FirmaDeNotificacionTest {

	private static final String SECRETO = "test-secret";
	private static final Instant AHORA = Instant.parse("2026-11-27T15:00:00Z");
	private static final String PAGO = "123456789";
	private static final String REQUEST = "req-0001";

	private final FirmaDeNotificacion firma = new FirmaDeNotificacion(SECRETO);

	@Test
	void firmaCorrecta() throws Exception {
		long ts = AHORA.getEpochSecond();
		assertThat(firma.valida("ts=" + ts + ",v1=" + hmac(ts), REQUEST, PAGO, AHORA)).isTrue();
	}

	@Test
	void unByteCambiadoNoValida() throws Exception {
		long ts = AHORA.getEpochSecond();
		String v1 = hmac(ts);
		String cambiada = (v1.charAt(0) == 'a' ? 'b' : 'a') + v1.substring(1);
		assertThat(firma.valida("ts=" + ts + ",v1=" + cambiada, REQUEST, PAGO, AHORA)).isFalse();
	}

	@Test
	void tsDeHaceSeisMinutosNoValida() throws Exception {
		long ts = AHORA.minusSeconds(6 * 60).getEpochSecond();
		assertThat(firma.valida("ts=" + ts + ",v1=" + hmac(ts), REQUEST, PAGO, AHORA)).isFalse();
	}

	/** El vector se calcula aca, con el manifiesto que documenta Mercado Pago. */
	private static String hmac(long ts) throws Exception {
		Mac mac = Mac.getInstance("HmacSHA256");
		mac.init(new SecretKeySpec(SECRETO.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
		String manifiesto = "id:" + PAGO + ";request-id:" + REQUEST + ";ts:" + ts + ";";
		return HexFormat.of().formatHex(mac.doFinal(manifiesto.getBytes(StandardCharsets.UTF_8)));
	}
}
