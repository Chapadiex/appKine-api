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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Reglas del servicio de la plantilla por rol: version, validacion, restablecer y auditoria. Lo que
 * rige para cada rol lo prueba {@code PlantillaDePermisosTest}.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PlantillaDeRolServiceTest {

	private static final long ORG = Fixtures.ORG_ID;

	@Mock
	private OrganizationRepositoryPort organizationRepository;

	@Mock
	private RolPlantillaRepositoryPort plantillaRepository;

	@Mock
	private AuditTrail auditTrail;

	private PlantillaDeRolService servicio;

	@BeforeEach
	void setUp() {
		servicio = new PlantillaDeRolService(organizationRepository, plantillaRepository, auditTrail);
		given(organizationRepository.findByIdAndActiveTrue(ORG)).willReturn(Optional.of(Fixtures.organizacion()));
		given(plantillaRepository.saveAndFlush(any())).willAnswer(inv -> inv.getArgument(0));
	}

	@Test
	@DisplayName("Sin fila guardada responde la plantilla por defecto con version 0")
	void ver_sin_fila_es_por_defecto() {
		given(plantillaRepository.findByOrganizationIdAndRoleCode(ORG, RoleCode.ADMINISTRATIVO))
				.willReturn(Optional.empty());

		PlantillaDeRolView vista = servicio.ver(ORG, "ADMINISTRATIVO");

		assertThat(vista.personalizada()).isFalse();
		assertThat(vista.version()).isZero();
		assertThat(vista.permisos()).allSatisfy(p -> assertThat(p.marcado()).isEqualTo(p.porDefecto()));
	}

	@Test
	@DisplayName("Un rol sin plantilla es 400 y una organizacion dada de baja es 404")
	void rol_u_organizacion_invalidos() {
		assertThatThrownBy(() -> servicio.ver(ORG, "ORG_ADMIN")).isInstanceOf(PlantillaDeRolInvalidaException.class);
		assertThatThrownBy(() -> servicio.ver(ORG, "NO_EXISTE")).isInstanceOf(PlantillaDeRolInvalidaException.class);

		given(organizationRepository.findByIdAndActiveTrue(ORG)).willReturn(Optional.empty());
		assertThatThrownBy(() -> servicio.ver(ORG, "PROFESIONAL")).isInstanceOf(OrganizationNotFoundException.class);
	}

	@Test
	@DisplayName("El primer guardado crea la fila y audita la lista anterior y la nueva")
	void primer_guardado_crea_y_audita() {
		given(plantillaRepository.findByOrganizationIdAndRoleCode(ORG, RoleCode.ADMINISTRATIVO))
				.willReturn(Optional.empty());

		PlantillaDeRolView vista = servicio.guardar(ORG, "ADMINISTRATIVO", List.of("turno:read"), 0L, 7L);

		assertThat(vista.personalizada()).isTrue();
		assertThat(vista.permisos()).filteredOn(PlantillaDeRolView.Permiso::marcado)
				.extracting(PlantillaDeRolView.Permiso::codigo).containsExactly("turno:read");
		ArgumentCaptor<AuditEntry> auditoria = ArgumentCaptor.forClass(AuditEntry.class);
		verify(auditTrail).record(auditoria.capture());
		assertThat(auditoria.getValue().eventType()).isEqualTo(AuditEvents.ROL_PLANTILLA_UPDATED);
		assertThat(auditoria.getValue().details()).containsEntry("permisos", "turno:read").containsKey("permisosAnteriores");
	}

	@Test
	@DisplayName("Una version vieja es 409 y no guarda")
	void version_vieja_es_409() {
		given(plantillaRepository.findByOrganizationIdAndRoleCode(ORG, RoleCode.PROFESIONAL))
				.willReturn(Optional.of(new RolPlantilla(ORG, RoleCode.PROFESIONAL, Set.of(), 7L)));

		assertThatThrownBy(() -> servicio.guardar(ORG, "PROFESIONAL", List.of(), 3L, 7L))
				.isInstanceOf(OptimisticLockingFailureException.class);
		verify(plantillaRepository, never()).saveAndFlush(any());
	}

	@Test
	@DisplayName("Un permiso inexistente o sin su requisito es 400 con cada problema")
	void seleccion_invalida_es_400() {
		assertThatThrownBy(() -> servicio.guardar(
				ORG, "ADMINISTRATIVO", List.of("no:existe", "turno:manage"), 0L, 7L))
				.isInstanceOfSatisfying(PlantillaDeRolInvalidaException.class, e -> assertThat(e.getProblemas())
						.hasSize(2).anyMatch(p -> p.contains("no:existe")));
	}

	@Test
	@DisplayName("Dos primeros guardados a la vez: el que choca contra el unique es 409")
	void carrera_del_primer_guardado_es_409() {
		given(plantillaRepository.findByOrganizationIdAndRoleCode(ORG, RoleCode.ADMINISTRATIVO))
				.willReturn(Optional.empty());
		given(plantillaRepository.saveAndFlush(any())).willThrow(new DataIntegrityViolationException("uk"));

		assertThatThrownBy(() -> servicio.guardar(ORG, "ADMINISTRATIVO", List.of(), 0L, 7L))
				.isInstanceOf(OptimisticLockingFailureException.class);
	}

	@Test
	@DisplayName("Restablecer borra la fila y audita; sin fila no hace nada")
	void restablecer() {
		RolPlantilla guardada = new RolPlantilla(ORG, RoleCode.ADMINISTRATIVO,
				Set.of(PermissionCode.TURNO_READ), 7L);
		given(plantillaRepository.findByOrganizationIdAndRoleCode(ORG, RoleCode.ADMINISTRATIVO))
				.willReturn(Optional.of(guardada));

		PlantillaDeRolView vista = servicio.restablecer(ORG, "ADMINISTRATIVO", 7L);

		assertThat(vista.personalizada()).isFalse();
		assertThat(vista.permisos()).filteredOn(PlantillaDeRolView.Permiso::marcado).hasSize(
				PlantillaDePermisos.porDefecto(RoleCode.ADMINISTRATIVO).size());
		verify(plantillaRepository).delete(guardada);
		verify(auditTrail).record(any());

		given(plantillaRepository.findByOrganizationIdAndRoleCode(ORG, RoleCode.PROFESIONAL))
				.willReturn(Optional.empty());
		servicio.restablecer(ORG, "PROFESIONAL", 7L);
		verify(plantillaRepository, never()).delete(new RolPlantilla(ORG, RoleCode.PROFESIONAL, Set.of(), 7L));
	}
}
