package com.akine.assistant.application;

import com.akine.assistant.domain.ProveedorDelCentro;
import com.akine.assistant.domain.port.ProveedoresDeLosCentros;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Los proveedores segun lo que eligio cada centro en Organizacion → Inteligencia artificial. Con Claude,
 * responde solo Claude con la clave del centro, sin respaldo (decision del 06/12/2026): si no responde
 * (clave revocada, sin credito, caido), la consulta termina en 503 asistente-no-disponible. Sin
 * eleccion, o con una clave que no se descifra, los del servidor.
 *
 * <p>El cliente de Claude de cada centro se arma una vez y se reusa mientras no cambie la version de su
 * fila; al cambiar (otra clave, borrada, otra eleccion) se cierra el viejo.
 */
public class ProveedoresElegidosPorCentro implements ProveedoresPorCentro {

	private final ProveedoresDelAgente delServidor;
	private final ProveedoresDeLosCentros centros;
	private final FabricaDeClaude claude;
	private final Map<Long, ClaudeDelCentro> clientes = new ConcurrentHashMap<>();

	private record ClaudeDelCentro(long version, FabricaDeClaude.ProveedorDeAgenteConCierre proveedor) {
	}

	public ProveedoresElegidosPorCentro(ProveedoresDelAgente delServidor, ProveedoresDeLosCentros centros,
			FabricaDeClaude claude) {
		this.delServidor = Objects.requireNonNull(delServidor, "delServidor");
		this.centros = Objects.requireNonNull(centros, "centros");
		this.claude = Objects.requireNonNull(claude, "claude");
	}

	@Override
	public ProveedoresDelAgente para(Long organizationId) {
		if (organizationId == null) {
			return delServidor;
		}
		ProveedorDelCentro elegido = centros.buscar(organizationId).orElse(null);
		if (elegido == null || !elegido.usaClaude()) {
			descartar(organizationId);
			return delServidor;
		}
		ClaudeDelCentro actual = clientes.compute(organizationId, (id, previo) -> {
			if (previo != null && previo.version() == elegido.version()) {
				return previo;
			}
			if (previo != null) {
				previo.proveedor().close();
			}
			return new ClaudeDelCentro(elegido.version(), claude.conClave(elegido.claveAnthropic()));
		});
		return new ProveedoresDelAgente(actual.proveedor(), null);
	}

	/** Cierra el cliente de un centro que dejo de usar Claude. */
	void descartar(long organizationId) {
		ClaudeDelCentro previo = clientes.remove(organizationId);
		if (previo != null) {
			previo.proveedor().close();
		}
	}
}
