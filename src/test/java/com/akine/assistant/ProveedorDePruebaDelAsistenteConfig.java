package com.akine.assistant;

import com.akine.assistant.application.ProveedoresDelAgente;
import com.akine.assistant.application.ProveedoresPorCentro;
import com.akine.platform.infrastructure.modelo.agente.ProveedorDeAgenteDePrueba;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Para los ITs del asistente que no prueban la IA por plan: todos los centros responden con el proveedor de
 * prueba, sin pedir una credencial de Anthropic. Hace falta {@code akine.asistente.agente.proveedor=prueba},
 * que es lo que crea ese bean. La resolucion por plan, sin respaldo, la prueban sus propios tests.
 */
@TestConfiguration
public class ProveedorDePruebaDelAsistenteConfig {

	@Bean
	@Primary
	ProveedoresPorCentro proveedoresPorCentroDePrueba(ProveedorDeAgenteDePrueba proveedor) {
		return ProveedoresPorCentro.fijos(new ProveedoresDelAgente(proveedor));
	}
}
