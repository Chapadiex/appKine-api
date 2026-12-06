package com.akine.assistant.application;

import com.akine.assistant.domain.ProveedorDelCentro;
import com.akine.assistant.domain.port.ProveedoresDeLosCentros;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude;
import com.akine.platform.spi.modelo.agente.ProveedorDeAgente;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Los proveedores segun lo que eligio cada centro en Organizacion → Inteligencia artificial. Claude con
 * la clave del centro va de principal y el modelo del servidor queda de alternativo: si Claude no
 * responde (clave revocada, sin credito, caido), la pregunta la contesta el servidor. Sin eleccion, o
 * con una clave que no se descifra, los del servidor.
 *
 * <p>El cliente de Claude de cada centro se arma una vez y se reusa mientras no cambie la version de su
 * fila; al cambiar (otra clave, borrada, otra eleccion) se cierra el viejo.
 */
public class ProveedoresElegidosPorCentro implements ProveedoresPorCentro {

	private final ProveedoresDelAgente delServidor;
	private final ProveedorDeAgente alternativoDelServidor;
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
		this.alternativoDelServidor = locales(delServidor);
	}

	/**
	 * El que responde si Claude del centro no lo hace: el principal del servidor, salvo que sea el Claude
	 * del despliegue (seria caer de un Claude a otro); en ese caso, su alternativo.
	 */
	private static ProveedorDeAgente locales(ProveedoresDelAgente servidor) {
		ProveedorDeAgente principal = servidor.principal();
		return principal != null && !"claude".equals(principal.nombre()) ? principal : servidor.alternativo();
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
		return new ProveedoresDelAgente(actual.proveedor(), alternativoDelServidor);
	}

	/** Cierra el cliente de un centro que dejo de usar Claude. */
	void descartar(long organizationId) {
		ClaudeDelCentro previo = clientes.remove(organizationId);
		if (previo != null) {
			previo.proveedor().close();
		}
	}
}
