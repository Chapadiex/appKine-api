package com.akine.platform.spi.cifrado;

/**
 * Cifrado de los secretos que un modulo guarda por centro: tokens de bots, claves de API. AES-256-GCM
 * con IV aleatorio. Un cifrador se arma para un proposito ({@link FabricaDeCifradores}): lo cifrado
 * para uno no se descifra con otro. Con un dato asociado (por ejemplo, la organizacion) el cifrado solo
 * se descifra con el mismo dato: copiado a otra fila, falla.
 *
 * <p>Un secreto alterado, cifrado con otra clave, otro proposito u otro dato asociado no se descifra:
 * {@link #descifrar} lanza {@link IllegalArgumentException}.
 */
public interface CifradorDeSecretos {

	String cifrar(String texto);

	/** @param asociado dato que no se cifra pero que hay que repetir para descifrar; {@code null}, ninguno */
	String cifrar(String texto, String asociado);

	String descifrar(String guardado);

	/** @param asociado el mismo dato asociado con el que se cifro */
	String descifrar(String guardado, String asociado);
}
