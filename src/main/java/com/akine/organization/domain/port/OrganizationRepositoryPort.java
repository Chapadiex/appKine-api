package com.akine.organization.domain.port;

import com.akine.organization.domain.Organization;
import com.akine.organization.domain.OrganizationListing;
import com.akine.organization.domain.SubscriptionStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

/**
 * Acceso a la tabla {@code organization}, propiedad del modulo {@code organization}.
 *
 * <p>Es la unica entidad sin filtro por tenant: aca el id ES el tenant.
 */
public interface OrganizationRepositoryPort {

	Organization save(Organization organization);

	/**
	 * Incluye las dadas de baja. La necesita el calculo del estado operativo, que tiene que
	 * distinguir BAJA de CANCELADA, y la administracion de plataforma.
	 */
	Optional<Organization> findById(Long id);

	/**
	 * Organizacion vigente. Una dada de baja no se resuelve como contexto de trabajo, y para
	 * quien pregunta es indistinguible de una inexistente.
	 */
	Optional<Organization> findByIdAndActiveTrue(Long id);

	/**
	 * Varias organizaciones en una consulta. La firma es literalmente la de
	 * {@code ListCrudRepository#findAllById}: con otra, Spring Data la tomaria por consulta derivada
	 * y el contexto no arrancaria (la trampa del {@code saveAll} del 29/09).
	 */
	List<Organization> findAllById(Iterable<Long> ids);

	/**
	 * Chequeo previo de disponibilidad del slug.
	 *
	 * <p>No reemplaza a {@code uk_organization_slug}: entre este SELECT y el INSERT hay una
	 * ventana, y quien cierra la carrera es la restriccion. Sirve para dar un mensaje util, no
	 * para garantizar unicidad.
	 */
	boolean existsBySlug(String slug);

	/** La organizacion de un slug, vigente o no (09/12/2026: el slug es su subdominio). */
	Optional<Organization> findBySlug(String slug);

	/**
	 * Organizaciones vigentes con su suscripcion y su plan, para la administracion de
	 * plataforma, ordenadas por nombre y desempatadas por id.
	 *
	 * @param patron patron de {@code LIKE} con los comodines del cliente ya escapados, comparado
	 *               contra el nombre y el slug
	 * @param status estado de la suscripcion, o {@code null} para no filtrar
	 * @param plan   codigo del plan, o {@code null} para no filtrar
	 * @param ids    los unicos centros posibles, o {@code null} para no recortar
	 */
	Page<OrganizationListing> listForPlatform(String patron, SubscriptionStatus status, String plan,
			java.util.Collection<Long> ids, Pageable pageable);
}
