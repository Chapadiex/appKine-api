package com.akine.organization.application;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * {@code akine.ia.*} que no son del modelo: precios por modelo (USD por millon de tokens), cupo mensual por
 * defecto y umbral de aviso. Las otras claves de {@code akine.ia} las leen sus servicios con {@code @Value};
 * {@code modelo} y {@code modelosPermitidos} se leen aca solo para validarlos al arrancar.
 *
 * <p>Si el modelo del despliegue o alguno de los permitidos no tiene precio (entrada y salida), la aplicacion no
 * arranca: un consumo sin precio se registra con costo nulo y no suma al cupo, asi que el cupo dejaria de frenar.
 *
 * @param precios                  por nombre de modelo
 * @param cupoMensualUsdPorDefecto cupo de un centro con IA integrada al que la plataforma no le fijo uno; mayor a cero
 * @param avisoPorcentaje          porcentaje del cupo desde el que se avisa
 * @param modelo                   el modelo del despliegue ({@code akine.ia.modelo})
 * @param modelosPermitidos        los que la plataforma puede asignar ({@code akine.ia.modelos-permitidos})
 */
@ConfigurationProperties(prefix = "akine.ia")
public record IaProperties(
		Map<String, Precio> precios,
		@DefaultValue("20") BigDecimal cupoMensualUsdPorDefecto,
		@DefaultValue("80") int avisoPorcentaje,
		@DefaultValue("claude-sonnet-5-5") String modelo,
		@DefaultValue({"claude-sonnet-5-5", "claude-haiku-5-5"}) List<String> modelosPermitidos) {

	public IaProperties {
		precios = precios == null ? Map.of() : Map.copyOf(precios);
		modelosPermitidos = modelosPermitidos == null ? List.of() : List.copyOf(modelosPermitidos);
		if (cupoMensualUsdPorDefecto == null || cupoMensualUsdPorDefecto.signum() <= 0) {
			throw new IllegalStateException("akine.ia.cupo-mensual-usd-por-defecto tiene que ser mayor a cero (vale "
					+ cupoMensualUsdPorDefecto + ")");
		}
		Set<String> aValidar = new LinkedHashSet<>();
		if (modelo != null && !modelo.isBlank()) {
			aValidar.add(modelo.strip());
		}
		modelosPermitidos.stream().filter(m -> m != null && !m.isBlank()).map(String::strip).forEach(aValidar::add);
		List<String> sinPrecio = new ArrayList<>();
		for (String m : aValidar) {
			Precio p = precios.get(m);
			if (p == null || p.entrada() == null || p.salida() == null) {
				sinPrecio.add(m);
			}
		}
		if (!sinPrecio.isEmpty()) {
			throw new IllegalStateException("Modelos de IA sin precio en akine.ia.precios (entrada y salida): "
					+ sinPrecio + ". Sin precio el consumo no suma al cupo; cargalo antes de arrancar.");
		}
	}

	/** USD por millon de tokens. {@code cacheEscrita} y {@code cacheLeida} sin configurar: 1,25 x y 0,10 x la entrada. */
	public record Precio(BigDecimal entrada, BigDecimal salida, BigDecimal cacheLeida, BigDecimal cacheEscrita) {
	}
}
