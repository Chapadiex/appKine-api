package com.akine.organization.application;

import com.akine.organization.spi.CredencialDeIa;
import com.akine.organization.spi.CredencialDeIa.Estado;
import com.akine.organization.spi.IaDelCentro;
import com.akine.organization.spi.NivelIa;
import com.akine.platform.spi.modelo.ConsumoDeIa;
import com.akine.platform.spi.modelo.FabricaDeModelos;
import com.akine.platform.spi.modelo.ObservadorDeConsumoDeIa;
import com.akine.platform.spi.modelo.FabricaDeModelos.ModeloDeLenguajeConCierre;
import com.akine.platform.spi.modelo.ModeloSinServicioException;
import com.akine.platform.spi.modelo.ModeloSinServicioException.Motivo;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** El modelo de cada centro segun su plan: su credencial, un cliente por version, sin respaldo. */
class ModelosSegunElPlanTest {

	private final IaDelCentro ia = mock(IaDelCentro.class);
	private final FabricaDeModelos fabrica = mock(FabricaDeModelos.class);
	private final ModelosSegunElPlan modelos = new ModelosSegunElPlan(ia, fabrica);

	private void disponible(long org, NivelIa nivelIa, String clave, String modelo, long version) {
		when(ia.resolver(org)).thenReturn(new CredencialDeIa(nivelIa, Estado.DISPONIBLE, "ANTHROPIC", clave, modelo,
				"medium", version));
	}

	@Test
	void cada_centro_atiende_con_su_propia_clave_modelo_y_effort() {
		ModeloDeLenguajeConCierre delA = mock(ModeloDeLenguajeConCierre.class);
		ModeloDeLenguajeConCierre delB = mock(ModeloDeLenguajeConCierre.class);
		when(fabrica.conClave("sk-ant-api03-a", "claude-sonnet-5-5", "medium")).thenReturn(delA);
		when(fabrica.conClave("sk-ant-api03-b", "claude-opus-5-5", "medium")).thenReturn(delB);
		disponible(1, NivelIa.INTEGRADA, "sk-ant-api03-a", "claude-sonnet-5-5", 1);
		disponible(2, NivelIa.PROPIA, "sk-ant-api03-b", "claude-opus-5-5", 1);

		assertThat(modelos.para(1L)).isSameAs(delA);
		assertThat(modelos.para(2L)).isSameAs(delB);
	}

	@Test
	void reusa_el_cliente_mientras_no_cambie_la_version_y_lo_cierra_al_cambiar() {
		ModeloDeLenguajeConCierre v1 = mock(ModeloDeLenguajeConCierre.class);
		ModeloDeLenguajeConCierre v2 = mock(ModeloDeLenguajeConCierre.class);
		when(fabrica.conClave("clave-1", "claude-sonnet-5-5", "medium")).thenReturn(v1);
		when(fabrica.conClave("clave-2", "claude-sonnet-5-5", "medium")).thenReturn(v2);
		disponible(1, NivelIa.PROPIA, "clave-1", "claude-sonnet-5-5", 1);

		assertThat(modelos.para(1L)).isSameAs(v1);
		assertThat(modelos.para(1L)).isSameAs(v1);
		verify(fabrica, times(1)).conClave(any(), any(), any());

		disponible(1, NivelIa.PROPIA, "clave-2", "claude-sonnet-5-5", 2);
		assertThat(modelos.para(1L)).isSameAs(v2);
		verify(v1).close();
	}

	@Test
	void sin_ia_sin_credencial_o_inutilizable_falla_con_el_mensaje_generico_y_cierra_el_cliente_viejo() {
		ModeloDeLenguajeConCierre cliente = mock(ModeloDeLenguajeConCierre.class);
		when(fabrica.conClave(any(), any(), any())).thenReturn(cliente);
		disponible(1, NivelIa.INTEGRADA, "clave", "claude-sonnet-5-5", 1);
		modelos.para(1L);

		when(ia.resolver(1L)).thenReturn(CredencialDeIa.sinIa());
		assertThat(motivoDe(1L)).isEqualTo(Motivo.SIN_IA);
		verify(cliente).close();

		when(ia.resolver(1L)).thenReturn(new CredencialDeIa(NivelIa.INTEGRADA, Estado.SIN_CREDENCIAL, null, null,
				null, null, -1));
		assertThat(motivoDe(1L)).isEqualTo(Motivo.SIN_CREDENCIAL);

		when(ia.resolver(1L)).thenReturn(new CredencialDeIa(NivelIa.PROPIA,
				Estado.CREDENCIAL_INUTILIZABLE, "ANTHROPIC", null, null, null, 3));
		assertThat(motivoDe(1L)).isEqualTo(Motivo.CREDENCIAL_INUTILIZABLE);

		assertThat(motivoDe(null)).isEqualTo(Motivo.SIN_ORGANIZACION);
		assertThatThrownBy(() -> modelos.para(null)).hasMessage(ModeloSinServicioException.MENSAJE_AL_USUARIO);
	}

	@Test
	void un_centro_sin_servicio_no_arma_ningun_cliente() {
		when(ia.resolver(9L)).thenReturn(CredencialDeIa.sinIa());

		assertThatThrownBy(() -> modelos.para(9L)).isInstanceOf(ModeloSinServicioException.class);

		verify(fabrica, never()).conClave(any(), any(), any());
	}

	@Test
	void informa_el_consumo_del_centro_con_la_funcion_que_pidio_el_modelo_y_una_falla_no_rompe() {
		ModeloDeLenguajeConCierre base = mock(ModeloDeLenguajeConCierre.class);
		when(fabrica.conClave(any(), any(), any())).thenReturn(base);
		ModeloDeLenguajeConCierre observadoPorElModelo = mock(ModeloDeLenguajeConCierre.class);
		java.util.concurrent.atomic.AtomicReference<java.util.function.Consumer<ConsumoDeIa>> aviso =
				new java.util.concurrent.atomic.AtomicReference<>();
		when(base.observado(any())).thenAnswer(inv -> {
			aviso.set(inv.getArgument(0));
			return observadoPorElModelo;
		});
		disponible(7, NivelIa.INTEGRADA, "clave", "claude-sonnet-5-5", 1);
		java.util.List<String> registros = new java.util.ArrayList<>();
		ObservadorDeConsumoDeIa observador = (org, funcion, modelo, e, s, cl, ce) ->
				registros.add(org + "/" + funcion.codigo() + "/" + modelo + "/" + e + "/" + s + "/" + cl + "/" + ce);
		ModelosSegunElPlan conObservador = new ModelosSegunElPlan(ia, fabrica, proveedor(observador));

		assertThat(conObservador.para(7L, com.akine.platform.spi.modelo.FuncionDeIa.SUGERENCIAS)).isSameAs(observadoPorElModelo);
		aviso.get().accept(new ConsumoDeIa("claude-sonnet-5-5", 10, 4, 3, 2));
		assertThat(registros).containsExactly("7/sugerencias/claude-sonnet-5-5/10/4/3/2");

		ModelosSegunElPlan roto = new ModelosSegunElPlan(ia, fabrica, proveedor((o, f, m, e, s, cl, ce) -> {
			throw new IllegalStateException("base caida");
		}));
		roto.para(7L, com.akine.platform.spi.modelo.FuncionDeIa.DICTADO);
		aviso.get().accept(new ConsumoDeIa("claude-sonnet-5-5", 1, 1, 0, 0));
	}

	@Test
	void el_paso_previo_informa_el_consumo_sin_contar_una_consulta() {
		ModeloDeLenguajeConCierre base = mock(ModeloDeLenguajeConCierre.class);
		when(fabrica.conClave(any(), any(), any())).thenReturn(base);
		java.util.concurrent.atomic.AtomicReference<java.util.function.Consumer<ConsumoDeIa>> aviso =
				new java.util.concurrent.atomic.AtomicReference<>();
		when(base.observado(any())).thenAnswer(inv -> {
			aviso.set(inv.getArgument(0));
			return base;
		});
		disponible(7, NivelIa.INTEGRADA, "clave", "claude-sonnet-5-5", 1);
		ObservadorDeConsumoDeIa observador = mock(ObservadorDeConsumoDeIa.class);
		ModelosSegunElPlan conObservador = new ModelosSegunElPlan(ia, fabrica, proveedor(observador));

		conObservador.paraPasoPrevio(7L, com.akine.platform.spi.modelo.FuncionDeIa.BIBLIOTECA);
		aviso.get().accept(new ConsumoDeIa("claude-sonnet-5-5", 10, 4, 0, 0));

		verify(observador).registrarPasoPrevio(7L, com.akine.platform.spi.modelo.FuncionDeIa.BIBLIOTECA,
				"claude-sonnet-5-5", 10, 4, 0, 0);
		verify(observador, never()).registrar(org.mockito.ArgumentMatchers.anyLong(), any(), any(),
				org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyLong(),
				org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyLong());
	}

	@SuppressWarnings("unchecked")
	private static org.springframework.beans.factory.ObjectProvider<ObservadorDeConsumoDeIa> proveedor(
			ObservadorDeConsumoDeIa observador) {
		org.springframework.beans.factory.ObjectProvider<ObservadorDeConsumoDeIa> p =
				mock(org.springframework.beans.factory.ObjectProvider.class);
		when(p.getIfAvailable()).thenReturn(observador);
		return p;
	}

	private Motivo motivoDe(Long org) {
		try {
			modelos.para(org);
			throw new AssertionError("tendria que haber fallado");
		}
		catch (ModeloSinServicioException e) {
			return e.getMotivo();
		}
	}

	@Test
	void con_el_cupo_agotado_falla_con_la_excepcion_del_spi_y_su_motivo_sin_armar_cliente() {
		when(ia.resolver(1L)).thenThrow(new com.akine.organization.spi.IaCupoAgotadoException(1L));

		assertThatThrownBy(() -> modelos.para(1L, com.akine.platform.spi.modelo.FuncionDeIa.BIBLIOTECA))
				.isInstanceOfSatisfying(ModeloSinServicioException.class,
						e -> assertThat(e.getMotivo()).isEqualTo(Motivo.CUPO_AGOTADO));
		verify(fabrica, never()).conClave(any(), any(), any());
	}
}
