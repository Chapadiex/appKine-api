package com.akine.organization.infrastructure.mercadopago;

import com.akine.organization.application.VerificadorDeNotificacion.Resultado;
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
		assertThat(firma.verificar("ts=" + ts + ",v1=" + hmac(ts), REQUEST, PAGO, AHORA)).isEqualTo(Resultado.VALIDA);
	}

	@Test
	void unByteCambiadoNoValida() throws Exception {
		long ts = AHORA.getEpochSecond();
		String v1 = hmac(ts);
		String cambiada = (v1.charAt(0) == 'a' ? 'b' : 'a') + v1.substring(1);
		assertThat(firma.verificar("ts=" + ts + ",v1=" + cambiada, REQUEST, PAGO, AHORA)).isEqualTo(Resultado.INVALIDA);
	}

	@Test
	/** Un reintento de Mercado Pago conserva el ts original: no es 401, se trata como sin firma (spec §15.2). */
	void tsDeHaceSeisMinutosConHmacCorrectoEstaVencida() throws Exception {
		long ts = AHORA.minusSeconds(6 * 60).getEpochSecond();
		assertThat(firma.verificar("ts=" + ts + ",v1=" + hmac(ts), REQUEST, PAGO, AHORA)).isEqualTo(Resultado.VENCIDA);
	}

	@Test
	void tsViejoConHmacIncorrectoEsInvalida() {
		long ts = AHORA.minusSeconds(6 * 60).getEpochSecond();
		assertThat(firma.verificar("ts=" + ts + ",v1=00ff", REQUEST, PAGO, AHORA)).isEqualTo(Resultado.INVALIDA);
	}

	@Test
	void firmasQueNoSeVerifican() throws Exception {
		long ts = AHORA.getEpochSecond();
		assertThat(new FirmaDeNotificacion(" ").configurado()).isFalse();
		assertThat(new FirmaDeNotificacion(null).verificar("ts=" + ts + ",v1=" + hmac(ts), REQUEST, PAGO, AHORA))
				.isEqualTo(Resultado.INVALIDA);
		assertThat(firma.verificar("basura,ts=" + ts, REQUEST, PAGO, AHORA)).isEqualTo(Resultado.INVALIDA);
		assertThat(firma.verificar(null, REQUEST, PAGO, AHORA)).isEqualTo(Resultado.INVALIDA);
	}

	@Test
	void tsEnMilisegundosOQueNoEsNumero() throws Exception {
		long ms = AHORA.toEpochMilli();
		assertThat(firma.verificar("ts=" + ms + ",v1=" + hmac(ms), REQUEST, PAGO, AHORA)).isEqualTo(Resultado.VALIDA);
		assertThat(firma.verificar("ts=abc,v1=" + hmac("abc"), REQUEST, PAGO, AHORA)).isEqualTo(Resultado.VENCIDA);
	}

	/** El vector se calcula aca, con el manifiesto que documenta Mercado Pago. */
	private static String hmac(long ts) throws Exception {
		return hmac(String.valueOf(ts));
	}

	private static String hmac(String ts) throws Exception {
		Mac mac = Mac.getInstance("HmacSHA256");
		mac.init(new SecretKeySpec(SECRETO.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
		String manifiesto = "id:" + PAGO + ";request-id:" + REQUEST + ";ts:" + ts + ";";
		return HexFormat.of().formatHex(mac.doFinal(manifiesto.getBytes(StandardCharsets.UTF_8)));
	}
}
