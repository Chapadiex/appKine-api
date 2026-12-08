package com.akine.billing.application;

import com.akine.billing.domain.MovimientoCaja;
import com.akine.billing.domain.port.MovimientoCajaRepositoryPort;
import com.akine.contracting.spi.CoberturaCatalogoDirectory;
import com.akine.contracting.spi.FinanciadorSnapshot;
import com.akine.person.spi.PacienteDirectory;
import com.akine.person.spi.PacienteSnapshot;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resuelve la contraparte de una pagina de movimientos sin N+1: una consulta de ids dentro de
 * {@code billing}, una para todos los pacientes y una por financiador distinto (son pocos: las
 * obras sociales de la sede).
 *
 * <p>Un movimiento sin contraparte —manual, o cuyo origen ya no se puede resolver— simplemente no
 * esta en el mapa: la fila se lista igual.
 */
@Component
class ContraparteDeMovimientos {

	private final MovimientoCajaRepositoryPort movimientos;
	private final PacienteDirectory pacientes;
	private final CoberturaCatalogoDirectory financiadores;

	ContraparteDeMovimientos(
			MovimientoCajaRepositoryPort movimientos,
			PacienteDirectory pacientes,
			CoberturaCatalogoDirectory financiadores) {

		this.movimientos = movimientos;
		this.pacientes = pacientes;
		this.financiadores = financiadores;
	}

	Map<Long, ContraparteDeMovimiento> resolver(long organizationId, List<MovimientoCaja> pagina) {
		if (pagina.isEmpty()) {
			return Map.of();
		}
		List<Object[]> filas = movimientos.contrapartes(
				organizationId, pagina.stream().map(MovimientoCaja::getId).toList());

		Set<Long> personaIds = new HashSet<>();
		Set<Long> financiadorIds = new HashSet<>();
		for (Object[] fila : filas) {
			if (fila[1] != null) {
				personaIds.add(numero(fila[1]));
			}
			if (fila[2] != null) {
				financiadorIds.add(numero(fila[2]));
			}
		}
		Map<Long, PacienteSnapshot> porPersona = personaIds.isEmpty()
				? Map.of()
				: pacientes.findAll(organizationId, personaIds);
		Map<Long, String> porFinanciador = new HashMap<>();
		for (Long id : financiadorIds) {
			financiadores.findFinanciador(organizationId, id)
					.map(FinanciadorSnapshot::nombre)
					.ifPresent(nombre -> porFinanciador.put(id, nombre));
		}

		Map<Long, ContraparteDeMovimiento> resultado = new HashMap<>();
		for (Object[] fila : filas) {
			long movimientoId = numero(fila[0]);
			if (fila[1] != null) {
				long personaId = numero(fila[1]);
				PacienteSnapshot paciente = porPersona.get(personaId);
				if (paciente != null) {
					resultado.put(movimientoId, new ContraparteDeMovimiento(
							ContraparteDeMovimiento.PACIENTE, personaId,
							paciente.apellido() + ", " + paciente.nombre()));
				}
			} else if (fila[2] != null) {
				long financiadorId = numero(fila[2]);
				String nombre = porFinanciador.get(financiadorId);
				if (nombre != null) {
					resultado.put(movimientoId, new ContraparteDeMovimiento(
							ContraparteDeMovimiento.FINANCIADOR, financiadorId, nombre));
				}
			} else if (fila[3] != null) {
				resultado.put(movimientoId, new ContraparteDeMovimiento(
						ContraparteDeMovimiento.EGRESO, numero(fila[3]), (String) fila[4]));
			}
		}
		return resultado;
	}

	private static long numero(Object valor) {
		return ((Number) valor).longValue();
	}
}
