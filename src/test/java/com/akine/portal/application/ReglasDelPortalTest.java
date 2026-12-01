package com.akine.portal.application;

import com.akine.clinical.spi.ContextoClinicoDeAgenda.CasoAgendable;
import com.akine.clinical.spi.ContextoClinicoDeAgenda.ItemAgendable;
import com.akine.clinical.spi.ContextoClinicoDeAgenda.PlanAgendable;
import com.akine.portal.domain.PortalPolitica;
import com.akine.portal.domain.exception.ReglaDelPortalException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReglasDelPortalTest {

	private static final PortalPolitica POLITICA = PortalPolitica.porDefecto(7L); // 2 h, 24 h, 3, 30 dias
	private static final Instant AHORA = Instant.parse("2026-12-01T15:00:00Z");

	@Test
	@DisplayName("un turno a las 00:30 del dia siguiente (hora de Cordoba) se cancela hasta 24 h antes, en instantes")
	void plazo_de_cancelacion_cerca_de_medianoche() {
		Instant inicio = Instant.parse("2026-12-02T03:30:00Z"); // 02/12 00:30 en Cordoba (UTC-3)
		assertThat(ReglasDelPortal.cancelableHasta(inicio, POLITICA)).isEqualTo(Instant.parse("2026-12-01T03:30:00Z"));
		assertThat(ReglasDelPortal.cancelable(inicio, AHORA, POLITICA)).isFalse();
		assertThat(ReglasDelPortal.cancelable(inicio, Instant.parse("2026-12-01T03:29:59Z"), POLITICA)).isTrue();
	}

	@Test
	@DisplayName("la anticipacion minima es un borde inclusivo")
	void borde_de_anticipacion() {
		assertThatCode(() -> ReglasDelPortal.exigirVentana(AHORA.plusSeconds(7200), AHORA, POLITICA))
				.doesNotThrowAnyException();
		assertThatThrownBy(() -> ReglasDelPortal.exigirVentana(AHORA.plusSeconds(7199), AHORA, POLITICA))
				.isInstanceOf(ReglaDelPortalException.class)
				.extracting(e -> ((ReglaDelPortalException) e).tipo().value())
				.asString().endsWith("portal-fuera-de-ventana");
		assertThatThrownBy(() -> ReglasDelPortal.exigirVentana(AHORA.plusSeconds(31L * 86400), AHORA, POLITICA))
				.isInstanceOf(ReglaDelPortalException.class);
	}

	private static CasoAgendable caso(long casoId, long planId, long ofertaId) {
		PlanAgendable plan = new PlanAgendable(planId, casoId, 1L, 1, "ACTIVO", 2, 5,
				List.of(new ItemAgendable(ofertaId, 3L, "Kinesiologia", 10, 4)));
		return new CasoAgendable(casoId, 1L, 1, ofertaId, true, null, List.of(plan));
	}

	@Test
	@DisplayName("caso compatible: exactamente uno; con dos o ninguno no se adivina")
	void caso_compatible() {
		assertThat(ReglasDelPortal.casoCompatible(List.of(caso(1, 10, 50)), 50))
				.contains(new ReglasDelPortal.CasoParaReservar(1, 10));
		assertThat(ReglasDelPortal.casoCompatible(List.of(caso(1, 10, 50), caso(2, 20, 50)), 50)).isEmpty();
		assertThat(ReglasDelPortal.casoCompatible(List.of(caso(1, 10, 51)), 50)).isEmpty();
	}
}
