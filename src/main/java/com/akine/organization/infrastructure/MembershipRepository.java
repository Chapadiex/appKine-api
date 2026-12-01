package com.akine.organization.infrastructure;

import com.akine.organization.domain.LecturaDeContexto;
import com.akine.organization.domain.Membership;
import com.akine.organization.domain.port.MembershipRepositoryPort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

/**
 * Acceso a las memberships. Es el repositorio mas caliente del sistema: la resolucion de
 * contexto lo consulta en CADA request, sin cache.
 *
 * <p>Por que sin cache: cachear la vigencia de una membership abre una ventana en la que un
 * acceso revocado sigue funcionando. El indice {@code ix_membership_account} hace que la
 * consulta sea un seek, y ese costo es preferible a una ventana de revocacion.
 *
 * <p>La vigencia temporal ({@code valid_from} / {@code valid_until}) NO se filtra en SQL: se
 * evalua con {@code Membership.isValidAt(Instant)}. Asi la regla vive en un solo lugar,
 * testeable sin base, y la consulta no depende del reloj del motor.
 */
public interface MembershipRepository extends JpaRepository<Membership, Long>, MembershipRepositoryPort {

	/**
	 * Memberships activas de una cuenta, en cualquier organizacion.
	 *
	 * <p>Es cross-tenant a proposito y es la unica consulta que lo es: responde "a que
	 * contextos puede entrar esta persona", una pregunta que por definicion no ocurre dentro
	 * de un tenant. El llamador filtra despues por vigencia.
	 */
	List<Membership> findAllByAccountIdAndActiveTrue(Long accountId);

	/** Memberships activas de una cuenta en un tenant concreto. Ver el puerto: desde V10 pueden ser varias. */
	List<Membership> findAllByOrganizationIdAndAccountIdAndActiveTrueOrderByIdAsc(
			Long organizationId, Long accountId);

	/** Todas las memberships de una cuenta en un tenant, vigentes o dadas de baja: el historial de agenda. */
	List<Membership> findAllByOrganizationIdAndAccountIdOrderByIdAsc(Long organizationId, Long accountId);

	/**
	 * Ver el puerto. Los {@code LEFT JOIN} no dependen de la membership: cada uno trae a lo sumo
	 * una fila (la sede por su id, la organizacion por su id y la suscripcion por
	 * {@code uk_subscription_organization}), asi que hay exactamente una fila por membership.
	 */
	@Override
	@Query("""
			select new com.akine.organization.domain.LecturaDeContexto(m, c.id, o.id, s.status, s.pruebaHasta, s.pagadoHasta)
			  from Membership m
			  left join Consultorio c
			         on c.id = :consultorioId and c.organizationId = :organizationId and c.active = true
			  left join Organization o
			         on o.id = :organizationId and o.active = true
			  left join Subscription s
			         on s.organizationId = :organizationId
			 where m.organizationId = :organizationId
			   and m.accountId = :accountId
			   and m.active = true
			 order by m.id asc
			""")
	List<LecturaDeContexto> leerContextoDeAcceso(
			@Param("organizationId") Long organizationId,
			@Param("accountId") Long accountId,
			@Param("consultorioId") Long consultorioId);

	List<Membership> findAllByOrganizationIdAndActiveTrue(Long organizationId);

	/** Por id dentro del tenant, activas o no: para resolver nombres de una lista en una consulta. */
	List<Membership> findAllByOrganizationIdAndIdIn(Long organizationId, Collection<Long> ids);

	/**
	 * Conteo de uso para el limite MAX_MIEMBROS_ACTIVOS. Mismas condiciones que
	 * {@code ConsultorioRepository.countByOrganizationIdAndActiveTrue}: dentro de la
	 * transaccion y despues del bloqueo de la suscripcion.
	 */
	long countByOrganizationIdAndActiveTrue(Long organizationId);

	@Override
	@Query("""
			select count(m) from Membership m
			 where m.organizationId = :organizationId
			   and m.active = true
			   and m.roleCode <> com.akine.organization.domain.RoleCode.PACIENTE
			""")
	long contarMiembrosActivosSinPacientes(@Param("organizationId") Long organizationId);

	@Override
	@Query("""
			select count(distinct m.accountId) from Membership m
			 where m.organizationId = :organizationId
			   and m.active = true
			   and m.roleCode = com.akine.organization.domain.RoleCode.PROFESIONAL
			""")
	long contarProfesionalesActivos(@Param("organizationId") Long organizationId);

	@Override
	@Query("""
			select count(m) > 0 from Membership m
			 where m.organizationId = :organizationId
			   and m.accountId = :accountId
			   and m.active = true
			   and m.roleCode = com.akine.organization.domain.RoleCode.PROFESIONAL
			""")
	boolean esProfesionalActivo(@Param("organizationId") Long organizationId,
			@Param("accountId") Long accountId);

	/**
	 * Chequeo previo de pertenencia. Sin llamadores hoy.
	 *
	 * <p>Ya NO es el chequeo previo de un unique: desde V10 la restriccion es
	 * {@code uk_membership_org_account_scope} y una cuenta puede tener varias memberships en la
	 * misma organizacion, una por alcance. Responde "esta cuenta tiene alguna membership aca",
	 * que es otra pregunta.
	 */
	boolean existsByOrganizationIdAndAccountId(Long organizationId, Long accountId);

	/**
	 * Conteo de administradores vigentes del tenant con lock compartido sobre las filas
	 * contadas. La explicacion completa —y por que quitarle el {@code FOR SHARE} reintroduce el
	 * bug de las dos revocaciones simetricas— esta en el puerto.
	 *
	 * <p>Es una consulta NATIVA a proposito: {@code FOR SHARE} sobre un agregado no tiene
	 * equivalente confiable en JPQL, y {@code @Lock(PESSIMISTIC_READ)} sobre una consulta de
	 * agregacion no garantiza que Hibernate emita la clausula de bloqueo. Aca la sentencia es
	 * exactamente la que corre, y eso es justamente lo que hay que poder auditar.
	 *
	 * <p>{@code role_code} se compara contra el literal y no contra un parametro: es el unico
	 * rol que este invariante mira, y dejarlo escrito hace que un cambio de la matriz aparezca
	 * como diff en esta linea.
	 */
	@Query(value = """
			SELECT COUNT(*) FROM (SELECT 1 FROM membership
			 WHERE organization_id = :organizationId
			   AND role_code = 'ORG_ADMIN'
			   AND estado = 'ACTIVA'
			   AND active = true
			   AND valid_from <= :at
			   AND (valid_until IS NULL OR valid_until > :at)
			   AND id <> :excludedMembershipId
			 FOR SHARE) AS bloqueadas
			""", nativeQuery = true)
	long countActiveOrgAdminsForShare(
			@Param("organizationId") Long organizationId,
			@Param("at") Instant at,
			@Param("excludedMembershipId") Long excludedMembershipId);
}
