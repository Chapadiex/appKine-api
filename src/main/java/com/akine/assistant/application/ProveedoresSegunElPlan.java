package com.akine.assistant.application;

import com.akine.assistant.domain.exception.AsistenteCupoAgotadoException;
import com.akine.assistant.domain.exception.AsistenteSinServicioException;
import com.akine.assistant.domain.exception.AsistenteSinServicioException.Motivo;
import com.akine.organization.spi.CredencialDeIa;
import com.akine.organization.spi.IaCupoAgotadoException;
import com.akine.organization.spi.IaDelCentro;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * El proveedor del asistente de cada centro, segun su plan (docs/diseno/AKINE-ia-con-key-propia.md): con credencial
 * (la de plataforma si la IA esta incluida, la del centro si es de cuenta propia), Claude con esa clave y el
 * modelo y el effort que resuelve {@link IaDelCentro}. Sin credencial, o sin IA, la consulta falla con
 * {@link AsistenteSinServicioException}. Sin respaldo a otro modelo: el despliegue ya no elige proveedor
 * del asistente.
 *
 * <p>El cliente de Claude de cada centro se arma una vez y se reusa mientras no cambie la version de su
 * credencial (o su modelo o effort); al cambiar, o al quedar el centro sin credencial, se cierra el viejo: una
 * clave borrada o cambiada deja de usarse en la consulta siguiente.
 *
 * <p>Cerrar el cliente viejo no corta los pedidos que siguen en curso con el (revisado en el SDK de Anthropic 3.17
 * sobre OkHttp 4.12): {@code close()} apaga el executor del dispatcher, que solo usan las llamadas asincronas, y
 * {@code ConnectionPool.evictAll()} cierra solo las conexiones sin llamadas activas. Una llamada sincrona en vuelo
 * (incluido un stream que se esta leyendo) termina normalmente, asi que no hace falta cerrarlo en diferido.
 */
public class ProveedoresSegunElPlan implements ProveedoresPorCentro {

	private static final Logger log = LoggerFactory.getLogger(ProveedoresSegunElPlan.class);

	private final IaDelCentro ia;
	private final FabricaDeClaude claude;
	private final Map<Long, ClaudeDelCentro> clientes = new ConcurrentHashMap<>();

	private record ClaudeDelCentro(long version, String modelo, String effort,
			FabricaDeClaude.ProveedorDeAgenteConCierre proveedor) {
	}

	public ProveedoresSegunElPlan(IaDelCentro ia, FabricaDeClaude claude) {
		this.ia = Objects.requireNonNull(ia, "ia");
		this.claude = Objects.requireNonNull(claude, "claude");
	}

	@Override
	public ProveedoresDelAgente para(Long organizationId) {
		if (organizationId == null) {
			throw sinServicio(null, Motivo.SIN_ORGANIZACION);
		}
		CredencialDeIa credencial;
		try {
			// El cupo se controla en resolver (punto unico para toda funcion de IA): sin llamada a Claude.
			credencial = ia.resolver(organizationId);
		}
		catch (IaCupoAgotadoException e) {
			log.warn("Asistente detenido para el centro {}: llego al cupo mensual de IA", organizationId);
			throw new AsistenteCupoAgotadoException(e);
		}
		if (!credencial.utilizable()) {
			descartar(organizationId);
			throw sinServicio(organizationId, switch (credencial.estado()) {
				case SIN_IA -> Motivo.SIN_IA;
				case CREDENCIAL_INUTILIZABLE -> Motivo.CREDENCIAL_INUTILIZABLE;
				default -> Motivo.SIN_CREDENCIAL;
			});
		}
		ClaudeDelCentro actual = clientes.compute(organizationId, (id, previo) -> {
			if (previo != null && previo.version() == credencial.version()
					&& previo.modelo().equals(credencial.modelo()) && previo.effort().equals(credencial.effort())) {
				return previo;
			}
			if (previo != null) {
				previo.proveedor().close();
			}
			return new ClaudeDelCentro(credencial.version(), credencial.modelo(), credencial.effort(),
					claude.conClave(credencial.clave(), credencial.modelo(), credencial.effort()));
		});
		return new ProveedoresDelAgente(actual.proveedor());
	}

	private static AsistenteSinServicioException sinServicio(Long organizationId, Motivo motivo) {
		// El motivo va al log: al usuario le llega el mismo mensaje generico para todos.
		log.warn("Asistente sin servicio para el centro {}: {}", organizationId, motivo);
		return new AsistenteSinServicioException(motivo);
	}

	/** Cierra el cliente de un centro que quedo sin credencial. */
	void descartar(long organizationId) {
		ClaudeDelCentro previo = clientes.remove(organizationId);
		if (previo != null) {
			previo.proveedor().close();
		}
	}
}
