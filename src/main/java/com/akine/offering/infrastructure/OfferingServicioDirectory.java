package com.akine.offering.infrastructure;

import com.akine.offering.domain.Servicio;
import com.akine.offering.spi.ServicioDirectory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/** Adaptador de {@link ServicioDirectory} sobre {@code servicio}: globales (dueño 0) y propios. */
@Component
public class OfferingServicioDirectory implements ServicioDirectory {

	private static final long GLOBAL = 0L;
	private static final String TODOS = "%";
	private static final int SOLO_ACTIVOS = 1;

	private final ServicioRepository servicios;

	public OfferingServicioDirectory(ServicioRepository servicios) {
		this.servicios = servicios;
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<ServicioSnapshot> find(long organizationId, long servicioId) {
		return servicios.findVisible(servicioId, List.of(GLOBAL, organizationId))
				.map(OfferingServicioDirectory::snapshot);
	}

	@Override
	@Transactional(readOnly = true)
	public List<ServicioSnapshot> activos(long organizationId) {
		return servicios.buscarVisibles(List.of(GLOBAL, organizationId), TODOS, SOLO_ACTIVOS).stream()
				.map(OfferingServicioDirectory::snapshot)
				.toList();
	}

	private static ServicioSnapshot snapshot(Servicio servicio) {
		return new ServicioSnapshot(
				servicio.getId(), servicio.getCodigo(), servicio.getNombre(), servicio.isActive());
	}
}
