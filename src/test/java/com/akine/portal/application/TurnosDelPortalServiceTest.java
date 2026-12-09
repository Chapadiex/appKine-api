package com.akine.portal.application;

import com.akine.clinical.spi.ContextoClinicoDeAgenda;
import com.akine.offering.spi.OfertaDirectory;
import com.akine.offering.spi.OfertaSnapshot;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ConsultorioSnapshot;
import com.akine.person.spi.CoberturasAplicablesDirectory;
import com.akine.portal.application.TitularDelPortal.Titular;
import com.akine.portal.domain.PortalPolitica;
import com.akine.portal.domain.exception.ReglaDelPortalException;
import com.akine.scheduling.spi.AutogestionDeTurnos;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * El listado del portal ofrece todas las prácticas activas del centro, la del centro (V86) una vez
 * por sede activa, y nunca las actividades grupales.
 */
class TurnosDelPortalServiceTest {

	private static final long ORG = 7L;
	private static final LocalDate DESDE = LocalDate.of(2026, 1, 1);

	private final TitularDelPortal titular = mock(TitularDelPortal.class);
	private final OfertaDirectory ofertas = mock(OfertaDirectory.class);
	private final ConsultorioDirectory consultorios = mock(ConsultorioDirectory.class);
	private final ContextoClinicoDeAgenda contextoClinico = mock(ContextoClinicoDeAgenda.class);

	private final TurnosDelPortalService service = new TurnosDelPortalService(titular,
			mock(AutogestionDeTurnos.class), ofertas, consultorios, contextoClinico,
			mock(CoberturasAplicablesDirectory.class));

	private static final ConsultorioSnapshot SEDE =
			new ConsultorioSnapshot(3L, ORG, "Centro", "America/Argentina/Cordoba", true);

	private final OperatingActor actor = new OperatingActor(1L, false, ORG, null, "PACIENTE");

	@Test
	@DisplayName("La práctica del centro sale una vez por cada sede activa, con el nombre de la sede")
	void la_practica_del_centro_sale_una_vez_por_sede() {
		given(titular.exigir(any())).willReturn(new Titular(ORG, 1L, 2L, null, null));
		given(contextoClinico.casosActivosDe(ORG, 2L)).willReturn(List.of());
		given(ofertas.activasDeLaOrganizacion(ORG)).willReturn(List.of(practicaDelCentro(10L)));
		given(consultorios.activas(ORG)).willReturn(List.of(SEDE,
				new ConsultorioSnapshot(4L, ORG, "Norte", "America/Argentina/Cordoba", true)));

		List<TurnosDelPortalService.OfertaDelPortal> listado = service.ofertas(actor);

		assertThat(listado).extracting(TurnosDelPortalService.OfertaDelPortal::ofertaId).containsOnly(10L);
		assertThat(listado).extracting(TurnosDelPortalService.OfertaDelPortal::consultorioId)
				.containsExactly(3L, 4L);
		assertThat(listado).extracting(TurnosDelPortalService.OfertaDelPortal::consultorioNombre)
				.containsExactly("Centro", "Norte");
	}

	@Test
	@DisplayName("Con dos sedes, reservar una práctica del centro sin elegir la sede es 400")
	void la_practica_del_centro_exige_la_sede() {
		given(titular.exigir(any())).willReturn(new Titular(ORG, 1L, 2L, null, null));
		given(ofertas.activasDeLaOrganizacion(ORG)).willReturn(List.of(practicaDelCentro(10L)));
		given(consultorios.activas(ORG)).willReturn(List.of(SEDE,
				new ConsultorioSnapshot(4L, ORG, "Norte", "America/Argentina/Cordoba", true)));

		assertThatThrownBy(() -> service.disponibilidad(actor, 10L, null, null, null, null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("sede");
	}

	@Test
	@DisplayName("Una práctica dada de alta después de guardar la configuración del portal se ofrece y se reserva")
	void la_practica_nueva_se_ofrece_sin_volver_a_guardar() {
		// La configuración se guardó antes de crear la 11: no está en la lista guardada y igual sale.
		given(titular.exigir(any())).willReturn(new Titular(ORG, 1L, 2L, null, PortalPolitica.porDefecto(ORG)));
		given(contextoClinico.casosActivosDe(ORG, 2L)).willReturn(List.of());
		given(ofertas.activasDeLaOrganizacion(ORG)).willReturn(List.of(practicaDelCentro(10L), practicaDelCentro(11L)));
		given(consultorios.activas(ORG)).willReturn(List.of(SEDE));

		assertThat(service.ofertas(actor)).extracting(TurnosDelPortalService.OfertaDelPortal::ofertaId)
				.containsExactly(10L, 11L);
		// Reservable: con una sola sede no hay que elegirla y la disponibilidad no responde 409.
		assertThat(service.disponibilidad(actor, 11L, null, null, null, null)).isEmpty();
	}

	@Test
	@DisplayName("Las actividades grupales no se ofrecen ni se reservan desde el portal")
	void las_grupales_no_se_ofrecen() {
		given(titular.exigir(any())).willReturn(new Titular(ORG, 1L, 2L, null, null));
		given(contextoClinico.casosActivosDe(ORG, 2L)).willReturn(List.of());
		given(ofertas.activasDeLaOrganizacion(ORG)).willReturn(List.of(practicaDelCentro(10L), grupal(20L)));
		given(consultorios.activas(ORG)).willReturn(List.of(SEDE));

		assertThat(service.ofertas(actor)).extracting(TurnosDelPortalService.OfertaDelPortal::ofertaId)
				.containsExactly(10L);
		assertThatThrownBy(() -> service.disponibilidad(actor, 20L, null, null, null, null))
				.isInstanceOf(ReglaDelPortalException.class);
	}

	private static OfertaSnapshot grupal(long id) {
		return new OfertaSnapshot(id, ORG, 3L, 9L, "Pilates", 60, 8, true, true, false,
				false, true, DESDE, null, true, null);
	}

	private static OfertaSnapshot practicaDelCentro(long id) {
		return new OfertaSnapshot(id, ORG, null, null, "Sesión de kinesiología", 45, 1, false, true, false,
				false, true, DESDE, null, true, 5L);
	}
}
