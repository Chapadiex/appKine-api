package com.akine.assistant.application;

import com.akine.assistant.domain.EleccionDeProveedor;
import com.akine.assistant.domain.ProveedorDelCentro;
import com.akine.assistant.domain.port.ProveedoresDeLosCentros;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude.ProveedorDeAgenteConCierre;
import com.akine.platform.spi.modelo.agente.ProveedorDeAgente;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Claude del centro de principal y el servidor de alternativo; un cliente por version de la fila. */
class ProveedoresElegidosPorCentroTest {

	private static final long ORG = 5L;

	private final ProveedorDeAgente qwen = proveedor("compatible");
	private final ProveedoresDelAgente delServidor = new ProveedoresDelAgente(qwen, null);
	private final ProveedoresDeLosCentros centros = mock(ProveedoresDeLosCentros.class);
	private final FabricaDeClaude fabrica = mock(FabricaDeClaude.class);
	private final ProveedoresElegidosPorCentro porCentro = new ProveedoresElegidosPorCentro(delServidor, centros, fabrica);

	private static ProveedorDeAgente proveedor(String nombre) {
		ProveedorDeAgente p = mock(ProveedorDeAgente.class);
		when(p.nombre()).thenReturn(nombre);
		return p;
	}

	private void elegido(EleccionDeProveedor eleccion, String clave, long version) {
		when(centros.buscar(ORG)).thenReturn(Optional.of(new ProveedorDelCentro(ORG, eleccion, clave,
				clave == null ? null : "abcd", 1L, Instant.now(), version)));
	}

	@Test
	void sin_organizacion_sin_eleccion_o_con_el_servidor_elegido_responde_el_servidor() {
		when(centros.buscar(ORG)).thenReturn(Optional.empty());
		assertThat(porCentro.para(null)).isSameAs(delServidor);
		assertThat(porCentro.para(ORG)).isSameAs(delServidor);

		elegido(EleccionDeProveedor.SERVIDOR, "sk-ant-api03-x", 1);
		assertThat(porCentro.para(ORG)).isSameAs(delServidor);
		verify(fabrica, never()).conClave(org.mockito.ArgumentMatchers.anyString());
	}

	@Test
	void con_claude_elegido_responde_claude_con_la_clave_del_centro_y_cae_al_servidor() {
		ProveedorDeAgenteConCierre claude = mock(ProveedorDeAgenteConCierre.class);
		when(fabrica.conClave("sk-ant-api03-x")).thenReturn(claude);
		elegido(EleccionDeProveedor.CLAUDE, "sk-ant-api03-x", 1);

		ProveedoresDelAgente proveedores = porCentro.para(ORG);

		assertThat(proveedores.principal()).isSameAs(claude);
		assertThat(proveedores.alternativo()).isSameAs(qwen);
	}

	@Test
	void reusa_el_cliente_mientras_no_cambie_la_version_y_cierra_el_viejo_al_cambiar() {
		ProveedorDeAgenteConCierre primero = mock(ProveedorDeAgenteConCierre.class);
		ProveedorDeAgenteConCierre segundo = mock(ProveedorDeAgenteConCierre.class);
		when(fabrica.conClave("sk-ant-api03-x")).thenReturn(primero);
		when(fabrica.conClave("sk-ant-api03-y")).thenReturn(segundo);

		elegido(EleccionDeProveedor.CLAUDE, "sk-ant-api03-x", 1);
		porCentro.para(ORG);
		porCentro.para(ORG);
		verify(fabrica, times(1)).conClave("sk-ant-api03-x");

		elegido(EleccionDeProveedor.CLAUDE, "sk-ant-api03-y", 2);
		assertThat(porCentro.para(ORG).principal()).isSameAs(segundo);
		verify(primero).close();

		elegido(EleccionDeProveedor.SERVIDOR, null, 3);
		assertThat(porCentro.para(ORG)).isSameAs(delServidor);
		verify(segundo).close();
	}

	@Test
	void si_el_principal_del_servidor_es_claude_el_alternativo_del_centro_es_el_alternativo_del_servidor() {
		ProveedorDeAgente claudeDelDespliegue = proveedor("claude");
		ProveedoresElegidosPorCentro conClaudeEnElServidor = new ProveedoresElegidosPorCentro(
				new ProveedoresDelAgente(claudeDelDespliegue, qwen), centros, fabrica);
		when(fabrica.conClave("sk-ant-api03-x")).thenReturn(mock(ProveedorDeAgenteConCierre.class));
		elegido(EleccionDeProveedor.CLAUDE, "sk-ant-api03-x", 1);

		assertThat(conClaudeEnElServidor.para(ORG).alternativo()).isSameAs(qwen);
	}
}
