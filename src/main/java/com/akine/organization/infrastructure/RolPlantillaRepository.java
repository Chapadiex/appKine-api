package com.akine.organization.infrastructure;

import com.akine.organization.domain.RolPlantilla;
import com.akine.organization.domain.port.RolPlantillaRepositoryPort;
import org.springframework.data.jpa.repository.JpaRepository;

/** Acceso a {@code rol_plantilla}, propiedad del modulo {@code organization}. */
public interface RolPlantillaRepository
		extends JpaRepository<RolPlantilla, Long>, RolPlantillaRepositoryPort {
}
