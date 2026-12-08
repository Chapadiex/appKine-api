package com.akine.platform.infrastructure.cifrado;

import com.akine.platform.spi.cifrado.CifradorDeSecretos;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * {@link CifradorDeSecretos} con AES-256-GCM. La clave es el SHA-256 del proposito y la clave del
 * despliegue; cada cifrado lleva su IV aleatorio delante ({@code v1:<iv>:<cifrado>}). Con un dato asociado
 * (por ejemplo, la organizacion), solo se descifra con el mismo dato. Este formato es el que ya hay guardado
 * (tokens de Telegram, claves de Anthropic): no se cambia.
 */
final class CifradorAesGcm implements CifradorDeSecretos {

	private static final String VERSION = "v1:";
	private static final String SEPARADOR = ":";
	private static final int IV_BYTES = 12;
	private static final int TAG_BITS = 128;

	private final SecretKeySpec clave;
	private final SecureRandom azar = new SecureRandom();

	CifradorAesGcm(String claveDelDespliegue, String proposito) {
		try {
			byte[] hash = MessageDigest.getInstance("SHA-256")
					.digest((proposito + ":" + claveDelDespliegue).getBytes(StandardCharsets.UTF_8));
			this.clave = new SecretKeySpec(hash, "AES");
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException("SHA-256 no disponible", e);
		}
	}

	/** Sin clave: se niega a cifrar y a descifrar. */
	private CifradorAesGcm() {
		this.clave = null;
	}

	static CifradorAesGcm inutilizable() {
		return new CifradorAesGcm();
	}

	@Override
	public String cifrar(String texto) {
		return cifrar(texto, null);
	}

	@Override
	public String cifrar(String texto, String asociado) {
		exigirClave();
		try {
			byte[] iv = new byte[IV_BYTES];
			azar.nextBytes(iv);
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.ENCRYPT_MODE, clave, new GCMParameterSpec(TAG_BITS, iv));
			asociar(cipher, asociado);
			byte[] cifrado = cipher.doFinal(texto.getBytes(StandardCharsets.UTF_8));
			Base64.Encoder base64 = Base64.getEncoder();
			return VERSION + base64.encodeToString(iv) + SEPARADOR + base64.encodeToString(cifrado);
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException("No se pudo cifrar el secreto", e);
		}
	}

	@Override
	public String descifrar(String guardado) {
		return descifrar(guardado, null);
	}

	@Override
	public String descifrar(String guardado, String asociado) {
		exigirClave();
		if (guardado == null || !guardado.startsWith(VERSION)) {
			throw new IllegalArgumentException("Secreto cifrado con un formato desconocido");
		}
		String[] partes = guardado.substring(VERSION.length()).split(SEPARADOR, -1);
		if (partes.length != 2) {
			throw new IllegalArgumentException("Secreto cifrado con un formato desconocido");
		}
		try {
			Base64.Decoder base64 = Base64.getDecoder();
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.DECRYPT_MODE, clave, new GCMParameterSpec(TAG_BITS, base64.decode(partes[0])));
			asociar(cipher, asociado);
			return new String(cipher.doFinal(base64.decode(partes[1])), StandardCharsets.UTF_8);
		}
		catch (GeneralSecurityException | IllegalArgumentException e) {
			throw new IllegalArgumentException("El secreto no se pudo descifrar con la clave del despliegue", e);
		}
	}

	private static void asociar(Cipher cipher, String asociado) {
		if (asociado != null) {
			cipher.updateAAD(asociado.getBytes(StandardCharsets.UTF_8));
		}
	}

	private void exigirClave() {
		if (clave == null) {
			throw new IllegalStateException("No hay clave del despliegue para cifrar secretos");
		}
	}
}
