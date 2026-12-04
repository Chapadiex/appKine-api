package com.akine.organization.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Lo que un centro marco en la plantilla de permisos de un rol (04/12/2026).
 *
 * <p>Guarda la lista completa de permisos configurables marcados; lo que rige se calcula con
 * {@link PlantillaDePermisos#aplicar}. Sin fila, rige la base de {@link RolePermissions}.
 */
@Entity
@Table(name = "rol_plantilla")
public class RolPlantilla extends TimestampedEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private Long organizationId;

	@Enumerated(EnumType.STRING)
	@Column(name = "role_code", nullable = false, length = 32, updatable = false)
	private RoleCode roleCode;

	@Column(name = "permisos", nullable = false, length = 2000)
	private String permisos = "";

	@Column(name = "actualizada_por_account_id", nullable = false)
	private Long actualizadaPorAccountId;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	protected RolPlantilla() {
		// Requerido por JPA.
	}

	public RolPlantilla(long organizationId, RoleCode roleCode, Collection<PermissionCode> marcados, long actor) {
		this.organizationId = organizationId;
		this.roleCode = Objects.requireNonNull(roleCode);
		reemplazar(marcados, actor);
	}

	public void reemplazar(Collection<PermissionCode> marcados, long actor) {
		this.permisos = marcados.stream().map(PermissionCode::code).sorted().collect(Collectors.joining(" "));
		this.actualizadaPorAccountId = actor;
	}

	/** Los codigos guardados que el catalogo reconoce. Uno desconocido se ignora: no concede nada. */
	public Set<PermissionCode> marcados() {
		Set<PermissionCode> marcados = EnumSet.noneOf(PermissionCode.class);
		Arrays.stream(permisos.split(" "))
				.map(PermissionCode::desde)
				.flatMap(Optional::stream)
				.forEach(marcados::add);
		return marcados;
	}

	public Long getOrganizationId() {
		return organizationId;
	}

	public RoleCode getRoleCode() {
		return roleCode;
	}

	public long getVersion() {
		return version;
	}
}
