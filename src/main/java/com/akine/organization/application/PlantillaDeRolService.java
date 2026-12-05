package com.akine.organization.application;

import com.akine.organization.domain.PermissionCode;
import com.akine.organization.domain.PlantillaDePermisos;
import com.akine.organization.domain.RoleCode;
import com.akine.organization.domain.RolPlantilla;
import com.akine.organization.domain.exception.OrganizationNotFoundException;
import com.akine.organization.domain.exception.PlantillaDeRolInvalidaException;
import com.akine.organization.domain.port.OrganizationRepositoryPort;
import com.akine.organization.domain.port.RolPlantillaRepositoryPort;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Plantilla de permisos por rol (04/12/2026): el ORG_ADMIN marca que puede hacer la secretaria y
 * el profesional en su centro. Lo que rige lo calcula {@link PlantillaDePermisos}; el evaluador
 * la lee en cada pedido, asi que un cambio vale desde el proximo pedido de cada persona.
 */
@Service
public class PlantillaDeRolService {

	private final OrganizationRepositoryPort organizationRepository;
	private final RolPlantillaRepositoryPort plantillaRepository;
	private final AuditTrail auditTrail;

	public PlantillaDeRolService(
			OrganizationRepositoryPort organizationRepository,
			RolPlantillaRepositoryPort plantillaRepository,
			AuditTrail auditTrail) {
		this.organizationRepository = organizationRepository;
		this.plantillaRepository = plantillaRepository;
		this.auditTrail = auditTrail;
	}

	@Transactional(readOnly = true)
	public PlantillaDeRolView ver(long organizationId, String roleCode) {
		RoleCode rol = rolConPlantilla(roleCode);
		exigirVigente(organizationId);
		return vista(rol, plantillaRepository.findByOrganizationIdAndRoleCode(organizationId, rol));
	}

	/**
	 * Reemplaza la seleccion entera.
	 *
	 * @param versionEsperada la leida; 0 si el centro nunca guardo la plantilla de ese rol
	 * @throws PlantillaDeRolInvalidaException     un permiso no configurable o sin el que necesita (400)
	 * @throws OptimisticLockingFailureException la version quedo vieja (409 concurrent-modification)
	 */
	@Transactional
	public PlantillaDeRolView guardar(
			long organizationId, String roleCode, Collection<String> codigos, long versionEsperada, long actor) {
		RoleCode rol = rolConPlantilla(roleCode);
		exigirVigente(organizationId);
		Set<PermissionCode> marcados = validar(rol, codigos);

		Optional<RolPlantilla> actual = plantillaRepository.findByOrganizationIdAndRoleCode(organizationId, rol);
		long versionActual = actual.map(RolPlantilla::getVersion).orElse(0L);
		if (versionActual != versionEsperada) {
			throw new OptimisticLockingFailureException("La plantilla del rol fue modificada por otra operacion");
		}
		Set<PermissionCode> anteriores = marcadosHoy(rol, actual);
		RolPlantilla plantilla = actual.orElseGet(() -> new RolPlantilla(organizationId, rol, marcados, actor));
		plantilla.reemplazar(marcados, actor);
		RolPlantilla guardada;
		try {
			guardada = plantillaRepository.saveAndFlush(plantilla);
		} catch (DataIntegrityViolationException carrera) {
			// Dos primeros guardados a la vez: el segundo choca contra el unique (organizacion, rol).
			throw new OptimisticLockingFailureException("La plantilla del rol fue creada por otra operacion", carrera);
		}
		auditar(organizationId, rol, anteriores, marcados, actor, AuditEvents.ROL_PLANTILLA_UPDATED);
		return vista(rol, Optional.of(guardada));
	}

	/** Vuelve a la plantilla por defecto. Sin efecto si el centro nunca la cambio. */
	@Transactional
	public PlantillaDeRolView restablecer(long organizationId, String roleCode, long actor) {
		RoleCode rol = rolConPlantilla(roleCode);
		exigirVigente(organizationId);
		plantillaRepository.findByOrganizationIdAndRoleCode(organizationId, rol).ifPresent(plantilla -> {
			Set<PermissionCode> anteriores = plantilla.marcados();
			plantillaRepository.delete(plantilla);
			auditar(organizationId, rol, anteriores, PlantillaDePermisos.porDefecto(rol), actor,
					AuditEvents.ROL_PLANTILLA_RESTABLECIDA);
		});
		return vista(rol, Optional.empty());
	}

	private static Set<PermissionCode> validar(RoleCode rol, Collection<String> codigos) {
		Set<PermissionCode> marcados = EnumSet.noneOf(PermissionCode.class);
		List<String> problemas = new ArrayList<>();
		for (String codigo : codigos) {
			PermissionCode.desde(codigo).ifPresentOrElse(marcados::add,
					() -> problemas.add("No existe el permiso " + codigo));
		}
		problemas.addAll(PlantillaDePermisos.problemas(rol, marcados));
		if (!problemas.isEmpty()) {
			throw new PlantillaDeRolInvalidaException(problemas);
		}
		return marcados;
	}

	private static Set<PermissionCode> marcadosHoy(RoleCode rol, Optional<RolPlantilla> plantilla) {
		return plantilla.map(RolPlantilla::marcados).orElseGet(() -> PlantillaDePermisos.porDefecto(rol));
	}

	private static PlantillaDeRolView vista(RoleCode rol, Optional<RolPlantilla> plantilla) {
		Set<PermissionCode> marcados = marcadosHoy(rol, plantilla);
		Set<PermissionCode> porDefecto = PlantillaDePermisos.porDefecto(rol);
		List<PlantillaDeRolView.Permiso> permisos = PlantillaDePermisos.itemsDe(rol).stream()
				.map(i -> new PlantillaDeRolView.Permiso(
						i.codigo().code(), i.grupo(), i.nombre(), PlantillaDePermisos.descripcion(rol, i),
						i.requiere().stream().map(PermissionCode::code).sorted().toList(),
						marcados.contains(i.codigo()), porDefecto.contains(i.codigo())))
				.toList();
		return new PlantillaDeRolView(rol, plantilla.isPresent(),
				plantilla.map(RolPlantilla::getVersion).orElse(0L), permisos);
	}

	private void auditar(
			long organizationId, RoleCode rol, Set<PermissionCode> anteriores, Set<PermissionCode> nuevos,
			long actor, String evento) {
		auditTrail.record(new AuditEntry(
				organizationId, null, actor, evento, AuditEvents.ENTITY_ORGANIZATION, organizationId, null, null,
				Map.of("rol", rol.name(), "permisosAnteriores", codigos(anteriores), "permisos", codigos(nuevos)),
				null, AuditEvents.correlationId(), Instant.now()));
	}

	private static String codigos(Set<PermissionCode> permisos) {
		return String.join(" ", permisos.stream().map(PermissionCode::code).sorted().toList());
	}

	private static RoleCode rolConPlantilla(String roleCode) {
		RoleCode rol = Arrays.stream(RoleCode.values())
				.filter(r -> r.name().equals(roleCode))
				.findFirst()
				.filter(PlantillaDePermisos::configurable)
				.orElseThrow(() -> new PlantillaDeRolInvalidaException(List.of(
						"Solo se configuran las plantillas de ADMINISTRATIVO y PROFESIONAL")));
		return rol;
	}

	private void exigirVigente(long organizationId) {
		if (organizationRepository.findByIdAndActiveTrue(organizationId).isEmpty()) {
			throw new OrganizationNotFoundException(organizationId);
		}
	}
}
