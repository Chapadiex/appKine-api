package com.akine.organization.infrastructure.mercadopago;

import com.akine.organization.application.VerificadorDeNotificacion;
import com.akine.organization.application.VerificadorDeNotificacion.Resultado;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Firma de las notificaciones de Mercado Pago (27/11/2026, spec §6.2 paso 1).
 *
 * <p>{@code x-signature} trae {@code ts=<ts>,v1=<hmac>}; el HMAC-SHA256 se calcula con el secreto
 * del webhook sobre el manifiesto {@code id:<data.id>;request-id:<x-request-id>;ts:<ts>;}. Como
 * indica Mercado Pago, un valor que falta se saca del manifiesto, y un {@code data.id}
 * alfanumerico va en minusculas. La comparacion es en tiempo constante. Un HMAC correcto con un
 * {@code ts} a mas de 5 minutos de {@code ahora} es {@link Resultado#VENCIDA} y no invalida: Mercado
 * Pago reintenta con el {@code ts} original, y la proteccion real es volver a consultar el pago.
 */
public final class FirmaDeNotificacion implements VerificadorDeNotificacion {

	static final Duration TOLERANCIA = Duration.ofMinutes(5);

	/** Debajo de esto el ts esta en segundos; arriba, en milisegundos. */
	private static final long UMBRAL_MILISEGUNDOS = 100_000_000_000L;

	private final String secreto;

	public FirmaDeNotificacion(String secreto) {
		this.secreto = secreto == null || secreto.isBlank() ? null : secreto;
	}

	@Override
	public boolean configurado() {
		return secreto != null;
	}

	@Override
	public Resultado verificar(String xSignature, String xRequestId, String dataId, Instant ahora) {
		if (secreto == null || xSignature == null) {
			return Resultado.INVALIDA;
		}
		String ts = null;
		String v1 = null;
		for (String parte : xSignature.split(",")) {
			int igual = parte.indexOf('=');
			if (igual < 0) {
				continue;
			}
			String clave = parte.substring(0, igual).trim();
			String valor = parte.substring(igual + 1).trim();
			if ("ts".equals(clave)) {
				ts = valor;
			} else if ("v1".equals(clave)) {
				v1 = valor;
			}
		}
		if (ts == null || v1 == null) {
			return Resultado.INVALIDA;
		}
		StringBuilder manifiesto = new StringBuilder();
		if (dataId != null && !dataId.isBlank()) {
			manifiesto.append("id:").append(dataId.toLowerCase(Locale.ROOT)).append(';');
		}
		if (xRequestId != null && !xRequestId.isBlank()) {
			manifiesto.append("request-id:").append(xRequestId).append(';');
		}
		manifiesto.append("ts:").append(ts).append(';');
		byte[] esperada = hmac(manifiesto.toString());
		byte[] recibida = v1.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII);
		if (!MessageDigest.isEqual(HexFormat.of().formatHex(esperada).getBytes(StandardCharsets.US_ASCII),
				recibida)) {
			return Resultado.INVALIDA;
		}
		return dentroDeLaTolerancia(ts, ahora) ? Resultado.VALIDA : Resultado.VENCIDA;
	}

	private static boolean dentroDeLaTolerancia(String ts, Instant ahora) {
		long valor;
		try {
			valor = Long.parseLong(ts);
		} catch (NumberFormatException e) {
			return false;
		}
		Instant emitida = valor < UMBRAL_MILISEGUNDOS ? Instant.ofEpochSecond(valor) : Instant.ofEpochMilli(valor);
		return Duration.between(emitida, ahora).abs().compareTo(TOLERANCIA) <= 0;
	}

	private byte[] hmac(String manifiesto) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secreto.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			return mac.doFinal(manifiesto.getBytes(StandardCharsets.UTF_8));
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException("HmacSHA256 no disponible", e);
		}
	}
}
