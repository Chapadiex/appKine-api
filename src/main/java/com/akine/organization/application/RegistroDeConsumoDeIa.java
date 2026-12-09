package com.akine.organization.application;

import com.akine.organization.domain.port.IaConsumoRepositoryPort;
import com.akine.platform.spi.modelo.FuncionDeIa;
import com.akine.platform.spi.modelo.ObservadorDeConsumoDeIa;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

/**
 * Suma el consumo de IA de cada centro (docs/diseno/AKINE-ia-consumo-y-cupo.md): una fila por centro, dia UTC,
 * funcion y modelo, con upsert atomico. Estima el costo con {@link PreciosDeIa}; un modelo sin precio queda con
 * costo {@code NULL} y un aviso en el log. Nunca lanza: perder un registro no hace fallar la consulta.
 */
@Service
public class RegistroDeConsumoDeIa implements ObservadorDeConsumoDeIa {

	private static final Logger log = LoggerFactory.getLogger(RegistroDeConsumoDeIa.class);

	private final IaConsumoRepositoryPort consumo;
	private final PreciosDeIa precios;
	private final Clock clock;

	@org.springframework.beans.factory.annotation.Autowired
	public RegistroDeConsumoDeIa(IaConsumoRepositoryPort consumo, PreciosDeIa precios) {
		this(consumo, precios, Clock.systemUTC());
	}

	RegistroDeConsumoDeIa(IaConsumoRepositoryPort consumo, PreciosDeIa precios, Clock clock) {
		this.consumo = consumo;
		this.precios = precios;
		this.clock = clock;
	}

	@Override
	public void registrar(long organizationId, FuncionDeIa funcion, String modelo, long tokensEntrada, long tokensSalida,
			long tokensCacheLeida, long tokensCacheEscrita) {
		registrar(organizationId, funcion, modelo, tokensEntrada, tokensSalida, tokensCacheLeida, tokensCacheEscrita, 0);
	}

	@Override
	public void registrar(long organizationId, FuncionDeIa funcion, String modelo, long tokensEntrada, long tokensSalida,
			long tokensCacheLeida, long tokensCacheEscrita, long tokensCacheEscrita1h) {
		sumar(organizationId, funcion, modelo, tokensEntrada, tokensSalida, tokensCacheLeida, tokensCacheEscrita,
				tokensCacheEscrita1h, 1);
	}

	@Override
	public void registrarPasoPrevio(long organizationId, FuncionDeIa funcion, String modelo, long tokensEntrada,
			long tokensSalida, long tokensCacheLeida, long tokensCacheEscrita) {
		sumar(organizationId, funcion, modelo, tokensEntrada, tokensSalida, tokensCacheLeida, tokensCacheEscrita, 0, 0);
	}

	private void sumar(long organizationId, FuncionDeIa funcion, String modelo, long tokensEntrada, long tokensSalida,
			long tokensCacheLeida, long tokensCacheEscrita, long tokensCacheEscrita1h, int consultas) {
		try {
			long ent = Math.max(0, tokensEntrada), sal = Math.max(0, tokensSalida);
			long leida = Math.max(0, tokensCacheLeida), escrita = Math.max(0, tokensCacheEscrita);
			if (ent + sal + leida + escrita == 0) {
				return; // no consumio nada: no es una consulta que cueste
			}
			String nombreModelo = modelo == null || modelo.isBlank() ? "desconocido" : modelo.strip();
			String nombreFuncion = funcion == null ? "desconocida" : funcion.codigo();
			Optional<BigDecimal> costo = precios.costo(nombreModelo, ent, sal, leida, escrita,
					Math.min(escrita, Math.max(0, tokensCacheEscrita1h)));
			if (costo.isEmpty()) {
				log.warn("Modelo sin precio configurado ({}): el consumo del centro {} se registra sin costo estimado. "
						+ "Cargalo en akine.ia.precios", nombreModelo, organizationId);
			}
			Instant ahora = Instant.now(clock);
			consumo.sumar(organizationId, LocalDate.ofInstant(ahora, ZoneOffset.UTC), nombreFuncion, nombreModelo,
					consultas, ent, sal, leida, escrita, costo.orElse(null), ahora);
		}
		catch (RuntimeException e) {
			log.warn("No se pudo registrar el consumo de IA del centro {}: {}", organizationId, e.toString());
		}
	}
}
