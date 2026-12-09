package com.akine.platform.spi.cifrado;

/** Arma {@link CifradorDeSecretos} a partir de la clave del despliegue y un proposito. */
public interface FabricaDeCifradores {

	/**
	 * @param claveDelDespliegue el secreto del que se deriva la clave de AES
	 * @param proposito          separa las claves derivadas: lo cifrado para uno no se descifra con otro
	 */
	CifradorDeSecretos para(String claveDelDespliegue, String proposito);

	/** Existe para cablear cuando no hay clave: se niega a cifrar y a descifrar con {@link IllegalStateException}. */
	CifradorDeSecretos inutilizable();
}
