package com.akine.platform.infrastructure.cifrado;

import com.akine.platform.spi.cifrado.CifradorDeSecretos;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CifradorAesGcmTest {

	private static final String TOKEN = "1234567890:AAHfakeTokenSoloParaTests_0123456789ab";

	@Test
	void cifra_y_descifra_sin_dejar_el_token_a_la_vista() {
		CifradorAesGcm cifrador = new CifradorAesGcm("una clave larga de despliegue", "akine-telegram");

		String guardado = cifrador.cifrar(TOKEN);

		assertThat(guardado).doesNotContain("AAH").startsWith("v1:");
		assertThat(cifrador.cifrar(TOKEN)).isNotEqualTo(guardado);
		assertThat(cifrador.descifrar(guardado)).isEqualTo(TOKEN);
	}

	@Test
	void con_otra_clave_no_se_descifra() {
		String guardado = new CifradorAesGcm("clave A", "akine-telegram").cifrar(TOKEN);

		assertThatThrownBy(() -> new CifradorAesGcm("clave B", "akine-telegram").descifrar(guardado))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void con_otro_proposito_no_se_descifra_aunque_la_clave_del_despliegue_sea_la_misma() {
		String guardado = new CifradorAesGcm("misma clave", "akine-asistente-clave-anthropic").cifrar(TOKEN);

		assertThatThrownBy(() -> new CifradorAesGcm("misma clave", "akine-telegram").descifrar(guardado))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void con_dato_asociado_solo_se_descifra_con_el_mismo_dato() {
		CifradorAesGcm cifrador = new CifradorAesGcm("una clave larga", "proposito");

		String guardado = cifrador.cifrar(TOKEN, "organizacion:1");

		assertThat(cifrador.descifrar(guardado, "organizacion:1")).isEqualTo(TOKEN);
		assertThatThrownBy(() -> cifrador.descifrar(guardado, "organizacion:2"))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> cifrador.descifrar(guardado)).isInstanceOf(IllegalArgumentException.class);
	}

	/**
	 * Un token cifrado el 07/12/2026 con el CifradorDeTokens que vivia en assistant (proposito
	 * "akine-telegram", sin dato asociado): mover el cifrado a platform no puede dejar sin descifrar los
	 * tokens de los bots que ya estan guardados.
	 */
	@Test
	void descifra_un_token_de_telegram_guardado_antes_de_mover_el_cifrado_a_platform() {
		String guardadoAntes = "v1:FmtHpqL3uyfauLk2:hTWIeVKIx68t78GkynBHfdXuHLcevXxEsBGnwf1Dl1C5fZqrD4b0/vFGENkt8bvSBuHSlptbD4JnSJAOYCTmgyM=";

		CifradorDeSecretos cifrador = new CifradoDeSecretosConfig().fabricaDeCifradores()
				.para("clave-de-despliegue-de-prueba", "akine-telegram");

		assertThat(cifrador.descifrar(guardadoAntes)).isEqualTo(TOKEN);
	}

	@Test
	void el_cifrador_inutilizable_se_niega_a_cifrar_y_a_descifrar() {
		CifradorDeSecretos cifrador = new CifradoDeSecretosConfig().fabricaDeCifradores().inutilizable();

		assertThatThrownBy(() -> cifrador.cifrar(TOKEN)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> cifrador.descifrar("v1:a:b")).isInstanceOf(IllegalStateException.class);
	}
}
