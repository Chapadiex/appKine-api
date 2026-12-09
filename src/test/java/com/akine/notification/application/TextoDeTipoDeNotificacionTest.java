package com.akine.notification.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.akine.notification.spi.NotificationType;
import com.akine.platform.spi.listado.TextoDeBusqueda;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** La busqueda de notificaciones encuentra el tipo por el texto que la tabla muestra. */
class TextoDeTipoDeNotificacionTest {

	@Test
	@DisplayName("todo tipo de notificacion tiene el texto que muestra la tabla")
	void todos_los_tipos_tienen_texto() {
		for (NotificationType tipo : NotificationType.values()) {
			assertThat(ConsultaDeNotificacionesService.TEXTO_DE_TIPO).as(tipo.name()).containsKey(tipo);
		}
	}

	@Test
	@DisplayName("el texto en espanol se encuentra sin distinguir mayusculas ni acentos")
	void se_encuentra_por_el_texto_visible() {
		String texto = ConsultaDeNotificacionesService.TEXTO_DE_TIPO.get(NotificationType.CUENTA_YA_REGISTRADA);

		assertThat(TextoDeBusqueda.contiene(texto, "AVISO DE CUENTA")).isTrue();
		assertThat(TextoDeBusqueda.contiene(
				ConsultaDeNotificacionesService.TEXTO_DE_TIPO.get(NotificationType.ACTIVACION_CUENTA),
				"activacion")).isTrue();
	}
}
