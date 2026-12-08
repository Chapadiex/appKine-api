package com.akine.assistant.application;

import com.akine.assistant.domain.exception.AsistenteSinServicioException;
import com.akine.assistant.domain.exception.AsistenteSinServicioException.Motivo;
import com.akine.organization.spi.CredencialDeIa;
import com.akine.organization.spi.CredencialDeIa.Estado;
import com.akine.organization.spi.IaDelCentro;
import com.akine.organization.spi.NivelIa;
import com.akine.platform.spi.modelo.ModeloNoDisponibleException;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude.ProveedorDeAgenteConCierre;
import com.akine.platform.spi.modelo.agente.PedidoAlAgente;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Claude con la credencial que corresponde al plan, sin respaldo; un cliente por version de la credencial. */
class ProveedoresSegunElPlanTest {

	private static final long ORG = 5L;

	private final IaDelCentro ia = mock(IaDelCentro.class);
	private final FabricaDeClaude fabrica = mock(FabricaDeClaude.class);
	private final ProveedoresSegunElPlan segunElPlan = new ProveedoresSegunElPlan(ia, fabrica);

	private void disponible(NivelIa nivelIa, String clave, String modelo, long version) {
		when(ia.resolver(ORG)).thenReturn(new CredencialDeIa(nivelIa, Estado.DISPONIBLE, "ANTHROPIC", clave, modelo,
				"medium", version));
	}

	private static PedidoAlAgente pedido() {
		return new PedidoAlAgente("system", List.of(), List.of(), Duration.ofSeconds(5));
	}

	@Test
	void con_credencial_responde_solo_claude_con_su_clave_modelo_y_effort_sin_alternativo() {
		ProveedorDeAgenteConCierre claude = mock(ProveedorDeAgenteConCierre.class);
		when(fabrica.conClave("sk-ant-api03-x", "claude-sonnet-5-5", "medium")).thenReturn(claude);
		disponible(NivelIa.INTEGRADA, "sk-ant-api03-x", "claude-sonnet-5-5", 1);

		ProveedoresDelAgente proveedores = segunElPlan.para(ORG);

		assertThat(proveedores.principal()).isSameAs(claude);
		// ProveedoresDelAgente ya no tiene alternativo: sin respaldo nunca, desde el tipo.
		assertThat(ProveedoresDelAgente.class.getRecordComponents()).hasSize(1);
	}

	@Test
	void sin_ia_sin_credencial_o_con_una_inutilizable_la_consulta_falla_con_el_motivo_para_el_log() {
		when(ia.resolver(ORG)).thenReturn(CredencialDeIa.sinIa());
		assertThat(motivoDe(ORG)).isEqualTo(Motivo.SIN_IA);

		when(ia.resolver(ORG)).thenReturn(new CredencialDeIa(NivelIa.INTEGRADA, Estado.SIN_CREDENCIAL, null, null,
				null, null, -1));
		assertThat(motivoDe(ORG)).isEqualTo(Motivo.SIN_CREDENCIAL);

		when(ia.resolver(ORG)).thenReturn(new CredencialDeIa(NivelIa.PROPIA, Estado.CREDENCIAL_INUTILIZABLE,
				"ANTHROPIC", null, null, null, 3));
		assertThat(motivoDe(ORG)).isEqualTo(Motivo.CREDENCIAL_INUTILIZABLE);

		assertThat(motivoDe(null)).isEqualTo(Motivo.SIN_ORGANIZACION);
		verify(fabrica, never()).conClave(any(), any(), any());
	}

	private Motivo motivoDe(Long org) {
		try {
			segunElPlan.para(org);
			throw new AssertionError("tendria que haber fallado");
		}
		catch (AsistenteSinServicioException e) {
			// Al usuario le llega lo mismo, sea cual sea el motivo.
			assertThat(e.getMessage()).isEqualTo("El asistente no está disponible en este momento. Avisale a quien administra el centro.");
			return e.getMotivo();
		}
	}

	@Test
	void si_claude_no_responde_con_la_clave_del_centro_la_consulta_falla_y_no_cae_a_otro_modelo() {
		ProveedorDeAgenteConCierre claude = mock(ProveedorDeAgenteConCierre.class);
		when(claude.responder(any())).thenThrow(new ModeloNoDisponibleException(new IllegalStateException("sin credito")));
		when(fabrica.conClave(any(), any(), any())).thenReturn(claude);
		disponible(NivelIa.PROPIA, "sk-ant-api03-x", "claude-sonnet-5-5", 1);

		ProveedoresDelAgente.Conversacion conversacion = segunElPlan.para(ORG).conversacion();

		assertThatThrownBy(() -> conversacion.responder(pedido()))
				.isInstanceOf(AsistenteSinServicioException.class)
				.satisfies(e -> assertThat(((AsistenteSinServicioException) e).getMotivo()).isEqualTo(Motivo.CLAUDE_NO_RESPONDE));
		verify(claude, times(1)).responder(any());
	}

	@Test
	void reusa_el_cliente_mientras_no_cambie_la_version_y_cierra_el_viejo_al_cambiar() {
		ProveedorDeAgenteConCierre primero = mock(ProveedorDeAgenteConCierre.class);
		ProveedorDeAgenteConCierre segundo = mock(ProveedorDeAgenteConCierre.class);
		when(fabrica.conClave("sk-ant-api03-x", "claude-sonnet-5-5", "medium")).thenReturn(primero);
		when(fabrica.conClave("sk-ant-api03-y", "claude-sonnet-5-5", "medium")).thenReturn(segundo);

		disponible(NivelIa.PROPIA, "sk-ant-api03-x", "claude-sonnet-5-5", 1);
		segunElPlan.para(ORG);
		segunElPlan.para(ORG);
		verify(fabrica, times(1)).conClave("sk-ant-api03-x", "claude-sonnet-5-5", "medium");

		disponible(NivelIa.PROPIA, "sk-ant-api03-y", "claude-sonnet-5-5", 2);
		assertThat(segunElPlan.para(ORG).principal()).isSameAs(segundo);
		verify(primero).close();
	}

	@Test
	void al_quedar_sin_credencial_cierra_el_cliente_y_la_clave_borrada_deja_de_usarse() {
		ProveedorDeAgenteConCierre claude = mock(ProveedorDeAgenteConCierre.class);
		when(fabrica.conClave(any(), any(), any())).thenReturn(claude);
		disponible(NivelIa.INTEGRADA, "sk-ant-api03-x", "claude-sonnet-5-5", 1);
		segunElPlan.para(ORG);

		when(ia.resolver(ORG)).thenReturn(new CredencialDeIa(NivelIa.INTEGRADA, Estado.SIN_CREDENCIAL, null, null,
				null, null, -1));

		assertThatThrownBy(() -> segunElPlan.para(ORG)).isInstanceOf(AsistenteSinServicioException.class);
		verify(claude).close();
	}

	@Test
	void con_el_cupo_agotado_no_se_arma_cliente_ni_se_llama_a_claude_y_el_error_es_el_del_cupo() {
		when(ia.resolver(ORG)).thenThrow(new com.akine.organization.spi.IaCupoAgotadoException(ORG));

		assertThatThrownBy(() -> segunElPlan.para(ORG))
				.isInstanceOf(com.akine.assistant.domain.exception.AsistenteCupoAgotadoException.class)
				.hasMessage("El asistente llegó al cupo de este mes y no puede responder. Avisale a quien administra el centro.");
		org.mockito.Mockito.verifyNoInteractions(fabrica);
	}
}
