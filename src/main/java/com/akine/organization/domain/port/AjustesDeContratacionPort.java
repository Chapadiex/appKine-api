package com.akine.organization.domain.port;

import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.Servicio;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Cambios de contratacion programados y cargos de ajuste de la suscripcion (01/12/2026, V68). SQL
 * plano: las filas no tienen comportamiento ni version.
 */
public interface AjustesDeContratacionPort {

	/** Un cambio que rige desde una fecha futura. */
	record CambioProgramado(long id, long organizationId, String planCode, Set<Servicio> servicios,
			Set<Adicional> adicionales, Instant rigeDesde, BigDecimal costo, long creadoPor) {
	}

	/** Un cargo de ajuste: PENDIENTE, PAGADO o ANULADO. */
	record Cargo(long id, long organizationId, String concepto, BigDecimal importe, String moneda,
			String estado, Instant creadoEn, Instant resueltoEn, String nota) {
	}

	Optional<CambioProgramado> pendienteDe(long organizationId);

	/** Cancela el pendiente que hubiera y guarda el nuevo. */
	void programar(long organizationId, String planCode, Set<Servicio> servicios, Set<Adicional> adicionales,
			Instant rigeDesde, BigDecimal costo, long creadoPor, Instant ahora);

	/** Cancela el pendiente; {@code false} si no habia. */
	boolean cancelarPendiente(long organizationId, Instant ahora);

	/** Los pendientes que ya deberian regir. */
	List<CambioProgramado> pendientesHasta(Instant ahora);

	void marcarAplicado(long id, Instant ahora);

	void registrarCargo(long organizationId, String concepto, BigDecimal importe, long creadoPor, Instant ahora);

	List<Cargo> cargosDe(long organizationId);

	/** Pasa un cargo PENDIENTE a {@code estado}; {@code false} si no existe o ya no esta pendiente. */
	boolean resolverCargo(long organizationId, long cargoId, String estado, String nota, Instant ahora);
}
