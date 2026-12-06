package com.akine.assistant.infrastructure.telegram;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CifradorDeTokensTest {

	private static final String TOKEN = "1234567890:AAHfakeTokenSoloParaTests_0123456789ab";

	@Test
	void cifra_y_descifra_sin_dejar_el_token_a_la_vista() {
		CifradorDeTokens cifrador = new CifradorDeTokens("una clave larga de despliegue");

		String guardado = cifrador.cifrar(TOKEN);

		assertThat(guardado).doesNotContain("AAH").startsWith("v1:");
		assertThat(cifrador.cifrar(TOKEN)).isNotEqualTo(guardado);
		assertThat(cifrador.descifrar(guardado)).isEqualTo(TOKEN);
	}

	@Test
	void con_otra_clave_no_se_descifra() {
		String guardado = new CifradorDeTokens("clave A").cifrar(TOKEN);

		assertThatThrownBy(() -> new CifradorDeTokens("clave B").descifrar(guardado))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void con_otro_proposito_no_se_descifra_aunque_la_clave_del_despliegue_sea_la_misma() {
		String guardado = new CifradorDeTokens("misma clave", "akine-asistente-clave-anthropic").cifrar(TOKEN);

		assertThatThrownBy(() -> new CifradorDeTokens("misma clave").descifrar(guardado))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void con_dato_asociado_solo_se_descifra_con_el_mismo_dato() {
		CifradorDeTokens cifrador = new CifradorDeTokens("una clave larga", "proposito");

		String guardado = cifrador.cifrar(TOKEN, "organizacion:1");

		assertThat(cifrador.descifrar(guardado, "organizacion:1")).isEqualTo(TOKEN);
		assertThatThrownBy(() -> cifrador.descifrar(guardado, "organizacion:2"))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> cifrador.descifrar(guardado)).isInstanceOf(IllegalArgumentException.class);
	}
}
