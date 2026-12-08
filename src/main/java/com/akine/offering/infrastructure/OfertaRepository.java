package com.akine.offering.infrastructure;

import com.akine.offering.domain.OfertaServicioConsultorio;
import com.akine.offering.domain.port.OfferingRepositoryPorts.OfertaRepositoryPort;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Acceso a las Ofertas de servicio de una sede. Toda consulta filtra por
 * {@code organizationId} y por {@code consultorioId}: un id de otro tenant o una actividad de
 * otra sede no debe resolver nunca. La práctica del centro (V86) no tiene sede y la ve toda sede
 * de su organización. No hay FK compuesta {@code (organization_id, consultorio_id)} en la
 * migracion V24 —mismo caso que {@code espacio}—, asi que esta garantia la sostienen
 * exclusivamente estas consultas, no el esquema. Ver el javadoc completo en
 * {@code OfertaRepositoryPort}.
 *
 * <p>{@code save} y {@code saveAndFlush} los satisface {@link JpaRepository} tal cual: las
 * firmas del puerto coinciden con las suyas. Las consultas por sede llevan JPQL desde V86 (la sede
 * o ninguna); un typo en ellas es un fallo de arranque, no un no-op silencioso.
 */
public interface OfertaRepository
		extends JpaRepository<OfertaServicioConsultorio, Long>, OfertaRepositoryPort {

	/**
	 * Lo que una sede ve: sus actividades y las prácticas del centro, que no tienen sede (V86).
	 * Mismo filtro en todas las consultas por sede de este repositorio.
	 */
	String DE_LA_SEDE = "o.organizationId = :organizationId "
			+ "AND (o.consultorioId = :consultorioId OR o.consultorioId IS NULL)";

	@Override
	@Query("SELECT o FROM OfertaServicioConsultorio o WHERE o.id = :id AND " + DE_LA_SEDE)
	Optional<OfertaServicioConsultorio> findByIdAndOrganizationIdAndConsultorioId(
			@Param("id") Long id,
			@Param("organizationId") Long organizationId,
			@Param("consultorioId") Long consultorioId);

	/**
	 * {@inheritDoc}
	 *
	 * <p>Es la MISMA consulta que la de arriba y lo unico que la distingue es el
	 * {@code OPTIMISTIC_FORCE_INCREMENT}: Hibernate le sube la version a la oferta al cerrar la
	 * transaccion aunque el reemplazo no haya tocado ninguna de sus columnas. Sin eso el control
	 * optimista de las habilitaciones no serializa nada. Ver el javadoc del puerto.
	 */
	@Override
	@Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
	@Query("SELECT o FROM OfertaServicioConsultorio o WHERE o.id = :id AND " + DE_LA_SEDE)
	Optional<OfertaServicioConsultorio> findWithLockByIdAndOrganizationIdAndConsultorioId(
			@Param("id") Long id,
			@Param("organizationId") Long organizationId,
			@Param("consultorioId") Long consultorioId);

	/** {@inheritDoc} Las tres columnas en el {@code WHERE}; la práctica del centro no tiene sede. */
	@Override
	@Query(value = """
			SELECT version FROM oferta_servicio_consultorio
			WHERE id = :id AND organization_id = :organizationId
			  AND (consultorio_id = :consultorioId OR consultorio_id IS NULL)
			FOR UPDATE
			""", nativeQuery = true)
	Optional<Long> bloquearParaConfigurar(
			@Param("id") Long id,
			@Param("organizationId") Long organizationId,
			@Param("consultorioId") Long consultorioId);

	@Override
	@Query("SELECT o FROM OfertaServicioConsultorio o WHERE o.id IN :ids AND " + DE_LA_SEDE)
	List<OfertaServicioConsultorio> findAllByOrganizationIdAndConsultorioIdAndIdIn(
			@Param("organizationId") Long organizationId,
			@Param("consultorioId") Long consultorioId,
			@Param("ids") Collection<Long> ids);

	@Override
	@Query("SELECT o FROM OfertaServicioConsultorio o WHERE " + DE_LA_SEDE
			+ " ORDER BY o.nombreComercial ASC, o.id ASC")
	List<OfertaServicioConsultorio> findAllByOrganizationIdAndConsultorioIdOrderByNombreComercialAsc(
			@Param("organizationId") Long organizationId,
			@Param("consultorioId") Long consultorioId);

	@Override
	List<OfertaServicioConsultorio> findAllByOrganizationIdAndActiveOrderByNombreComercialAsc(
			Long organizationId, boolean active);

	@Override
	@Query("SELECT o FROM OfertaServicioConsultorio o WHERE " + DE_LA_SEDE
			+ " AND o.active = :active ORDER BY o.nombreComercial ASC, o.id ASC")
	List<OfertaServicioConsultorio>
			findAllByOrganizationIdAndConsultorioIdAndActiveOrderByNombreComercialAsc(
					@Param("organizationId") Long organizationId,
					@Param("consultorioId") Long consultorioId,
					@Param("active") boolean active);

	/** Solo actividades: el servicio es de las grupales, que siempre tienen sede. */
	@Override
	List<OfertaServicioConsultorio>
			findAllByOrganizationIdAndConsultorioIdAndServicioIdOrderByNombreComercialAsc(
					Long organizationId, Long consultorioId, Long servicioId);

	/**
	 * Nativa y con {@code version = version + 1}: un UPDATE masivo que no mueve la version deja que
	 * una edicion concurrente de la oferta pise el cambio sin fallar (la regla de los UPDATE nativos
	 * del §7). {@code clearAutomatically} descarta las ofertas que este contexto tuviera cargadas.
	 */
	@Override
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query(value = """
			UPDATE oferta_servicio_consultorio
			   SET servicio_id = :servicioNuevoId,
			       version = version + 1,
			       updated_at = CURRENT_TIMESTAMP
			 WHERE organization_id = :organizationId
			   AND servicio_id = :servicioAnteriorId
			""", nativeQuery = true)
	int reapuntarServicio(
			@Param("organizationId") Long organizationId,
			@Param("servicioAnteriorId") Long servicioAnteriorId,
			@Param("servicioNuevoId") Long servicioNuevoId);
}
