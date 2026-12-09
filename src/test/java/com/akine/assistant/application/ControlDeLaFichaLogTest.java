package com.akine.assistant.application;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** El diagnostico de lo que el control descarta: solo con el nivel DEBUG, que esta apagado por defecto. */
class ControlDeLaFichaLogTest {

	private final Logger logger = (Logger) LoggerFactory.getLogger(ControlDeLaFicha.class);
	private final ListAppender<ILoggingEvent> anotaciones = new ListAppender<>();
	private Level nivelOriginal;

	@BeforeEach
	void escuchar() {
		nivelOriginal = logger.getLevel();
		anotaciones.start();
		logger.addAppender(anotaciones);
	}

	@AfterEach
	void soltar() {
		logger.detachAppender(anotaciones);
		logger.setLevel(nivelOriginal);
	}

	private void controlar() {
		ControlDeLaFicha.controlar("Tiene diabetes.", List.of(
				new ItemDeFicha(CampoDeFicha.CONDICION, null, "HIPERTENSION", null, null, "tiene hipertensión", OrigenDeItemDeFicha.MODELO),
				new ItemDeFicha(CampoDeFicha.CONDICION, null, "CARDIOPATIA", null, null, "tiene diabetes", OrigenDeItemDeFicha.MODELO)), 2026);
	}

	@Test
	void en_debug_anota_campo_motivo_valor_y_cita_de_cada_item_descartado() {
		logger.setLevel(Level.DEBUG);

		controlar();

		assertThat(anotaciones.list).extracting(ILoggingEvent::getFormattedMessage).anySatisfy(m -> assertThat(m)
				.contains("campo=CONDICION", "motivo=la cita no esta en el dictado", "HIPERTENSION", "tiene hipertensión"))
				.anySatisfy(m -> assertThat(m).contains("motivo=la cita no nombra la condicion CARDIOPATIA", "tiene diabetes"));
	}

	@Test
	void en_info_no_anota_nada() {
		logger.setLevel(Level.INFO);

		controlar();

		assertThat(anotaciones.list).isEmpty();
	}
}
