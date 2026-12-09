package com.akine.organization.application;

import com.akine.organization.spi.Adicional;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Despues del commit del cambio de adicionales, solo salir de IA integrada limpia la credencial de plataforma. */
class IaAlCambiarElPlanTest {

	private final IaDePlataformaService servicio = mock(IaDePlataformaService.class);
	private final IaAlCambiarElPlan listener = new IaAlCambiarElPlan(servicio);

	@Test
	void dejar_la_ia_incluida_limpia_la_credencial() {
		listener.alCambiarLosAdicionales(new AdicionalesCambiados(7L, Set.of(Adicional.IA), Set.of()));
		listener.alCambiarLosAdicionales(
				new AdicionalesCambiados(8L, Set.of(Adicional.IA), Set.of(Adicional.IA_PROPIA)));

		verify(servicio).alDejarDeSerIncluida(7L);
		verify(servicio).alDejarDeSerIncluida(8L);
	}

	@Test
	void seguir_con_ia_incluida_o_no_haberla_tenido_no_toca_nada() {
		listener.alCambiarLosAdicionales(new AdicionalesCambiados(7L, Set.of(Adicional.IA), Set.of(Adicional.IA)));
		listener.alCambiarLosAdicionales(new AdicionalesCambiados(7L, Set.of(), Set.of(Adicional.IA)));
		listener.alCambiarLosAdicionales(new AdicionalesCambiados(7L, Set.of(Adicional.IA_PROPIA), Set.of()));

		verify(servicio, never()).alDejarDeSerIncluida(7L);
	}
}
