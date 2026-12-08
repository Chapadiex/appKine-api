package com.akine.portal.application;

import com.akine.clinical.spi.ContextoClinicoDeAgenda;
import com.akine.offering.spi.OfertaDirectory;
import com.akine.offering.spi.OfertaSnapshot;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ConsultorioSnapshot;
import com.akine.person.spi.CoberturasAplicablesDirectory;
import com.akine.portal.application.TitularDelPortal.Titular;
import com.akine.portal.domain.port.PortalRepositoryPorts;
import com.akine.scheduling.spi.AutogestionDeTurnos;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/** El listado del portal ofrece la práctica del centro (V86) una vez por sede activa. */
class TurnosDelPortalServiceTest {

	private static final long ORG = 7L;
	private static final LocalDate DESDE = LocalDate.of(2026, 1, 1);

	private final TitularDelPortal titular = mock(TitularDelPortal.class);
	private final PortalRepositoryPorts.PoliticaPort politicas = mock(PortalRepositoryPorts.PoliticaPort.class);
	private final OfertaDirectory ofertas = mock(OfertaDirectory.class);
	private final ConsultorioDirectory consultorios = mock(ConsultorioDirectory.class);
	private final ContextoClinicoDeAgenda contextoClinico = mock(ContextoClinicoDeAgenda.class);

	private final TurnosDelPortalService service = new TurnosDelPortalService(titular,
			mock(AutogestionDeTurnos.class), politicas, ofertas, consultorios, contextoClinico,
			mock(CoberturasAplicablesDirectory.class));

	private final OperatingActor actor = new OperatingActor(1L, false, ORG, null, "PACIENTE");

	@Test
	@DisplayName("La práctica del centro sale una vez por cada sede activa, con el nombre de la sede")
	void la_practica_del_centro_sale_una_vez_por_sede() {
		given(titular.exigir(any())).willReturn(new Titular(ORG, 1L, 2L, null, null));
		given(politicas.ofertasReservables(ORG)).willReturn(Set.of(10L));
		given(contextoClinico.casosActivosDe(ORG, 2L)).willReturn(List.of());
		given(ofertas.activasDeLaOrganizacion(ORG)).willReturn(List.of(practicaDelCentro(10L)));
		given(consultorios.activas(ORG)).willReturn(List.of(
				new ConsultorioSnapshot(3L, ORG, "Centro", "America/Argentina/Cordoba", true),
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
		given(politicas.ofertasReservables(ORG)).willReturn(Set.of(10L));
		given(ofertas.activasDeLaOrganizacion(ORG)).willReturn(List.of(practicaDelCentro(10L)));
		given(consultorios.activas(ORG)).willReturn(List.of(
				new ConsultorioSnapshot(3L, ORG, "Centro", "America/Argentina/Cordoba", true),
				new ConsultorioSnapshot(4L, ORG, "Norte", "America/Argentina/Cordoba", true)));

		assertThatThrownBy(() -> service.disponibilidad(actor, 10L, null, null, null, null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("sede");
	}

	private static OfertaSnapshot practicaDelCentro(long id) {
		return new OfertaSnapshot(id, ORG, null, null, "Sesión de kinesiología", 45, 1, false, true, false,
				false, true, DESDE, null, true, 5L);
	}
}
