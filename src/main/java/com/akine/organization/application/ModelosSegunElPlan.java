package com.akine.organization.application;

import com.akine.organization.spi.CredencialDeIa;
import com.akine.organization.spi.IaCupoAgotadoException;
import com.akine.organization.spi.IaDelCentro;
import com.akine.platform.spi.modelo.FabricaDeModelos;
import com.akine.platform.spi.modelo.FuncionDeIa;
import com.akine.platform.spi.modelo.FabricaDeModelos.ModeloDeLenguajeConCierre;
import com.akine.platform.spi.modelo.ConsumoDeIa;
import com.akine.platform.spi.modelo.ModeloDeLenguaje;
import com.akine.platform.spi.modelo.ObservadorDeConsumoDeIa;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import com.akine.platform.spi.modelo.ModeloSinServicioException;
import com.akine.platform.spi.modelo.ModeloSinServicioException.Motivo;
import com.akine.platform.spi.modelo.ModelosPorCentro;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * El modelo de lenguaje de cada centro segun su plan (docs/diseno/AKINE-ia-con-key-propia.md): Claude con la
 * credencial que resuelve {@link IaDelCentro} (la de plataforma si la IA esta incluida, la del centro si es de
 * cuenta propia). Sin IA, sin credencial utilizable o con el cupo del mes agotado,
 * {@link ModeloSinServicioException}. Sin respaldo.
 *
 * <p>El cliente de cada centro se arma una vez y se reusa mientras no cambie la version de su credencial (o su
 * modelo o effort); al cambiar, o al quedar el centro sin credencial, se cierra el viejo.
 *
 * <p>Cerrar el cliente viejo no corta los pedidos que siguen en curso con el (revisado en el SDK de Anthropic 3.17
 * sobre OkHttp 4.12): {@code close()} apaga el executor del dispatcher, que solo usan las llamadas asincronas, y
 * {@code ConnectionPool.evictAll()} cierra solo las conexiones sin llamadas activas. Una llamada sincrona en vuelo
 * (incluido un stream que se esta leyendo) termina normalmente, asi que no hace falta cerrarlo en diferido.
 */
@Service
@ConditionalOnProperty(name = "akine.ia.modelo-de-prueba", havingValue = "false", matchIfMissing = true)
public class ModelosSegunElPlan implements ModelosPorCentro {

	private static final Logger log = LoggerFactory.getLogger(ModelosSegunElPlan.class);

	private final IaDelCentro ia;
	private final FabricaDeModelos fabrica;
	private final Map<Long, ClienteDelCentro> clientes = new ConcurrentHashMap<>();

	private record ClienteDelCentro(long version, String modelo, String effort, ModeloDeLenguajeConCierre cliente) {
	}

	private final ObjectProvider<ObservadorDeConsumoDeIa> observador;

	@Autowired
	public ModelosSegunElPlan(IaDelCentro ia, FabricaDeModelos fabrica,
			ObjectProvider<ObservadorDeConsumoDeIa> observador) {
		this.ia = Objects.requireNonNull(ia, "ia");
		this.fabrica = Objects.requireNonNull(fabrica, "fabrica");
		this.observador = observador;
	}

	public ModelosSegunElPlan(IaDelCentro ia, FabricaDeModelos fabrica) {
		this(ia, fabrica, null);
	}

	@Override
	public ModeloDeLenguaje para(Long organizationId, FuncionDeIa funcion) {
		ModeloDeLenguaje modelo = para(organizationId);
		return modelo.observado(consumo -> avisar(organizationId, funcion, consumo, true));
	}

	@Override
	public ModeloDeLenguaje paraPasoPrevio(Long organizationId, FuncionDeIa funcion) {
		ModeloDeLenguaje modelo = para(organizationId);
		return modelo.observado(consumo -> avisar(organizationId, funcion, consumo, false));
	}

	private void avisar(long organizationId, FuncionDeIa funcion, ConsumoDeIa c, boolean cuentaConsulta) {
		try {
			ObservadorDeConsumoDeIa o = observador == null ? null : observador.getIfAvailable();
			if (o == null) {
				return;
			}
			if (cuentaConsulta) {
				o.registrar(organizationId, funcion, c.modelo(), c.tokensEntrada(), c.tokensSalida(),
						c.tokensCacheLeida(), c.tokensCacheEscrita());
			}
			else {
				o.registrarPasoPrevio(organizationId, funcion, c.modelo(), c.tokensEntrada(), c.tokensSalida(),
						c.tokensCacheLeida(), c.tokensCacheEscrita());
			}
		}
		catch (RuntimeException e) {
			// Contar el consumo no puede romper una respuesta que ya se pago.
			log.warn("No se pudo registrar el consumo de IA del centro {} ({}): {}", organizationId, funcion,
					e.getClass().getSimpleName());
		}
	}

	@Override
	public ModeloDeLenguaje para(Long organizationId) {
		if (organizationId == null) {
			throw sinServicio(null, Motivo.SIN_ORGANIZACION);
		}
		CredencialDeIa credencial;
		try {
			credencial = ia.resolver(organizationId);
		}
		catch (IaCupoAgotadoException e) {
			throw sinServicio(organizationId, Motivo.CUPO_AGOTADO);
		}
		if (!credencial.utilizable()) {
			descartar(organizationId);
			throw sinServicio(organizationId, switch (credencial.estado()) {
				case SIN_IA -> Motivo.SIN_IA;
				case CREDENCIAL_INUTILIZABLE -> Motivo.CREDENCIAL_INUTILIZABLE;
				default -> Motivo.SIN_CREDENCIAL;
			});
		}
		return clientes.compute(organizationId, (id, previo) -> {
			if (previo != null && previo.version() == credencial.version()
					&& previo.modelo().equals(credencial.modelo()) && previo.effort().equals(credencial.effort())) {
				return previo;
			}
			if (previo != null) {
				previo.cliente().close();
			}
			return new ClienteDelCentro(credencial.version(), credencial.modelo(), credencial.effort(),
					fabrica.conClave(credencial.clave(), credencial.modelo(), credencial.effort()));
		}).cliente();
	}

	private static ModeloSinServicioException sinServicio(Long organizationId, Motivo motivo) {
		// El motivo va al log: al usuario le llega el mismo mensaje generico para todos.
		log.warn("IA sin servicio para el centro {}: {}", organizationId, motivo);
		return new ModeloSinServicioException(motivo);
	}

	private void descartar(long organizationId) {
		ClienteDelCentro previo = clientes.remove(organizationId);
		if (previo != null) {
			previo.cliente().close();
		}
	}
}
