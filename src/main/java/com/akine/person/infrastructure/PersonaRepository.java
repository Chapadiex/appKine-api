package com.akine.person.infrastructure;

import com.akine.person.domain.Persona;
import com.akine.person.domain.TipoDocumento;
import com.akine.person.domain.port.PersonRepositoryPorts.PersonaRepositoryPort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Acceso al padron de personas. <b>Toda consulta filtra por {@code organizationId}</b>: una
 * persona de otro tenant no debe resolver nunca, ni siquiera para contarla. Ver la cabecera de
 * {@code PersonRepositoryPorts}.
 *
 * <p>{@code save} y {@code saveAndFlush} los satisface {@link JpaRepository} tal cual.
 */
public interface PersonaRepository extends JpaRepository<Persona, Long>, PersonaRepositoryPort {

	@Override
	Optional<Persona> findByIdAndOrganizationId(Long id, Long organizationId);

	/**
	 * «Mi paciente» del actor en la sede, sobre la persona {@code p}: con historia clinica vigente
	 * en la organizacion y, en esa sede, una sesion suya (por vinculo o iniciada por su cuenta) o un
	 * turno reservado o confirmado con uno de sus vinculos.
	 *
	 * <p><b>Es la misma regla que {@code EncounterRelacionAsistencialProbe}</b> (con
	 * {@code SesionRepository.existeSesionDelActor} y
	 * {@code TurnoRepository.existeTurnoVivoDeProfesionalConPersona}), escrita en SQL para filtrar y
	 * paginar. <b>Tienen que cambiar juntas</b>: si divergen, el listado marca como propia a quien el
	 * acceso clinico le pide justificacion, o al reves.
	 *
	 * <p>{@code :vinculos} nunca puede llegar vacia: {@code IN ()} es un error de sintaxis.
	 */
	String ES_MI_PACIENTE = " " + """
			EXISTS (SELECT 1 FROM historia_clinica mhc
			         WHERE mhc.persona_id = p.id
			           AND mhc.organization_id = p.organization_id
			           AND mhc.deleted_at IS NULL
			           AND (EXISTS (SELECT 1 FROM sesion ms
			                         WHERE ms.organization_id = mhc.organization_id
			                           AND ms.consultorio_id = :consultorioId
			                           AND ms.historia_clinica_id = mhc.id
			                           AND ms.deleted_at IS NULL
			                           AND (ms.profesional_membership_id IN (:vinculos)
			                                OR ms.iniciada_por_cuenta_id = :actorAccountId))
			                OR EXISTS (SELECT 1 FROM turno mt
			                            WHERE mt.organization_id = mhc.organization_id
			                              AND mt.consultorio_id = :consultorioId
			                              AND mt.persona_id = p.id
			                              AND mt.profesional_membership_id IN (:vinculos)
			                              AND mt.deleted_at IS NULL
			                              AND mt.estado IN ('RESERVADO', 'CONFIRMADO'))))
			""";

	/**
	 * Busqueda paginada del padron (RF-M07-001).
	 *
	 * <p>Nativa por dos motivos que se suman. El primero es el de siempre: los centinelas
	 * {@code -1} se comparan contra columnas {@code TINYINT} y en JPQL un campo {@code boolean}
	 * no se compara contra un entero. El segundo es el {@code EXISTS} contra
	 * {@code perfil_paciente}, que en JPQL exigiria una relacion JPA entre las dos entidades —y
	 * esa relacion es exactamente lo que {@code PerfilPaciente} evita a proposito, para que nadie
	 * navegue de una persona a su perfil sin quererlo.
	 *
	 * <p>Tambien encuentra por numero de afiliado: un {@code EXISTS} (no un JOIN, para que una
	 * persona con varias coberturas que matchean salga una sola vez) contra las coberturas no
	 * dadas de baja de la misma organizacion, de cualquier vigencia. El numero se guarda tal como
	 * se tipeo, asi que se le quitan los separadores en la consulta —todo lo que no sea letra o
	 * digito ASCII, igual que {@code ClaveDeBusqueda.deDocumento}— y se compara contra
	 * {@code patronClave}. Sin migracion: no hay columna de clave materializada.
	 *
	 * <p>{@code :actividadFiltro} (10/11/2026) mira dos tablas de {@code activity} con el mismo
	 * criterio con el que se lee {@code cobertura_paciente}: un {@code EXISTS} en la misma consulta,
	 * porque filtrar despues rompe el paginado. Hace actividades quien tiene una inscripcion
	 * reservada o confirmada a una clase que no termino, o un pase o abono {@code ACTIVO} vigente
	 * en {@code :hoy}, el dia de la organizacion.
	 *
	 * <p>Y por correo, contra {@code patronNombre}: la clave de nombre conserva {@code @} y
	 * {@code .} y viene en mayusculas, asi que el {@code UPPER} del email la hace comparable sin
	 * depender de la colacion. Sin indice, como el resto: el patron ya es {@code %texto%}.
	 *
	 * <p>El {@code LIMIT/OFFSET} esta en la consulta y no se recorta en memoria: el padron es la
	 * primera tabla del sistema con volumen real (RNF-M07-004).
	 *
	 * <p><b>El orden es determinista a proposito</b> — apellido, nombre, id. Sin el {@code id}
	 * final, dos personas homonimas pueden salir en distinto orden entre la pagina 1 y la 2 y una
	 * de ellas aparece dos veces mientras otra no aparece nunca. Es un bug de paginado clasico y
	 * silencioso.
	 *
	 * <p>DP-45: {@code :orden} elige otro campo primero con un {@code CASE} por valor de la lista
	 * blanca; los que no coinciden valen {@code NULL} para todas las filas y no ordenan nada. El
	 * cliente nunca escribe SQL: {@code :orden} solo se compara contra literales. Detras queda
	 * siempre el orden de siempre, que termina en el id y hace estable el paginado.
	 */
	@Override
	@Query(value = """
			SELECT * FROM persona p
			 WHERE p.organization_id = :organizationId
			   AND (:activoFiltro = -1 OR p.active = (:activoFiltro = 1))
			   AND (:perfilFiltro = -1
			        OR (:perfilFiltro = 1 AND EXISTS (SELECT 1 FROM perfil_paciente pp
			                                           WHERE pp.persona_id = p.id
			                                             AND pp.organization_id = p.organization_id
			                                             AND pp.active = true))
			        OR (:perfilFiltro = 0 AND NOT EXISTS (SELECT 1 FROM perfil_paciente pp
			                                               WHERE pp.persona_id = p.id
			                                                 AND pp.organization_id = p.organization_id
			                                                 AND pp.active = true)))
			   AND (:actividadFiltro = -1
			        OR (:actividadFiltro = 1) = (
			             EXISTS (SELECT 1 FROM inscripcion_clase ic
			                       JOIN clase_programada c ON c.id = ic.clase_id
			                      WHERE ic.persona_id = p.id
			                        AND ic.organization_id = p.organization_id
			                        AND ic.deleted_at IS NULL
			                        AND ic.estado IN ('RESERVADA', 'CONFIRMADA')
			                        AND c.deleted_at IS NULL
			                        AND c.estado <> 'CANCELADA'
			                        AND c.fin > CURRENT_TIMESTAMP)
			             OR EXISTS (SELECT 1 FROM pase_servicio ps
			                         WHERE ps.persona_id = p.id
			                           AND ps.organization_id = p.organization_id
			                           AND ps.estado = 'ACTIVO'
			                           AND ps.vigencia_desde <= :hoy
			                           AND ps.vigencia_hasta >= :hoy)))
			   AND (:historiaFiltro = -1
			        OR (:historiaFiltro = 1) = EXISTS (SELECT 1 FROM historia_clinica hc
			                                            WHERE hc.persona_id = p.id
			                                              AND hc.organization_id = p.organization_id
			                                              AND hc.deleted_at IS NULL))
			   AND (:soloMios = false OR """ + ES_MI_PACIENTE + """
			       )
			   AND (p.documento_clave LIKE :patronClave
			        OR p.apellido_clave LIKE :patronNombre
			        OR p.nombre_clave LIKE :patronNombre
			        OR (p.apellido_clave || ' ' || p.nombre_clave) LIKE :patronNombre
			        OR (p.nombre_clave || ' ' || p.apellido_clave) LIKE :patronNombre
			        OR p.telefono_clave LIKE :patronClave
			        OR UPPER(p.email) LIKE :patronNombre
			        OR EXISTS (SELECT 1 FROM cobertura_paciente cp
			                    WHERE cp.persona_id = p.id
			                      AND cp.organization_id = p.organization_id
			                      AND cp.active = true
			                      AND REGEXP_REPLACE(UPPER(cp.numero_afiliado) COLLATE "C", '[^A-Z0-9]', '', 'g')
			                          LIKE :patronClave))
			 ORDER BY
			   CASE WHEN :orden = 'apellido,desc' THEN p.apellido_clave END DESC,
			   CASE WHEN :orden = 'nombre,asc' THEN p.nombre_clave END ASC,
			   CASE WHEN :orden = 'nombre,desc' THEN p.nombre_clave END DESC,
			   CASE WHEN :orden = 'documento,asc' THEN p.documento_clave END ASC,
			   CASE WHEN :orden = 'documento,desc' THEN p.documento_clave END DESC,
			   CASE WHEN :orden = 'nacimiento,asc' THEN p.fecha_nacimiento END ASC,
			   CASE WHEN :orden = 'nacimiento,desc' THEN p.fecha_nacimiento END DESC,
			   CASE WHEN :orden = 'alta,asc' THEN p.created_at END ASC,
			   CASE WHEN :orden = 'alta,desc' THEN p.created_at END DESC,
			   p.apellido_clave ASC, p.nombre_clave ASC, p.id ASC
			 LIMIT :limite OFFSET :offset
			""", nativeQuery = true)
	List<Persona> buscar(
			@Param("organizationId") Long organizationId,
			@Param("patronNombre") String patronNombre,
			@Param("patronClave") String patronClave,
			@Param("activoFiltro") int activoFiltro,
			@Param("perfilFiltro") int perfilFiltro,
			@Param("actividadFiltro") int actividadFiltro,
			@Param("historiaFiltro") int historiaFiltro,
			@Param("hoy") LocalDate hoy,
			@Param("soloMios") boolean soloMios,
			@Param("consultorioId") long consultorioId,
			@Param("vinculos") List<Long> vinculos,
			@Param("actorAccountId") long actorAccountId,
			@Param("orden") String orden,
			@Param("offset") int offset,
			@Param("limite") int limite);

	/** El total del mismo filtro. Misma clausula {@code WHERE}, palabra por palabra. */
	@Override
	@Query(value = """
			SELECT COUNT(*) FROM persona p
			 WHERE p.organization_id = :organizationId
			   AND (:activoFiltro = -1 OR p.active = (:activoFiltro = 1))
			   AND (:perfilFiltro = -1
			        OR (:perfilFiltro = 1 AND EXISTS (SELECT 1 FROM perfil_paciente pp
			                                           WHERE pp.persona_id = p.id
			                                             AND pp.organization_id = p.organization_id
			                                             AND pp.active = true))
			        OR (:perfilFiltro = 0 AND NOT EXISTS (SELECT 1 FROM perfil_paciente pp
			                                               WHERE pp.persona_id = p.id
			                                                 AND pp.organization_id = p.organization_id
			                                                 AND pp.active = true)))
			   AND (:actividadFiltro = -1
			        OR (:actividadFiltro = 1) = (
			             EXISTS (SELECT 1 FROM inscripcion_clase ic
			                       JOIN clase_programada c ON c.id = ic.clase_id
			                      WHERE ic.persona_id = p.id
			                        AND ic.organization_id = p.organization_id
			                        AND ic.deleted_at IS NULL
			                        AND ic.estado IN ('RESERVADA', 'CONFIRMADA')
			                        AND c.deleted_at IS NULL
			                        AND c.estado <> 'CANCELADA'
			                        AND c.fin > CURRENT_TIMESTAMP)
			             OR EXISTS (SELECT 1 FROM pase_servicio ps
			                         WHERE ps.persona_id = p.id
			                           AND ps.organization_id = p.organization_id
			                           AND ps.estado = 'ACTIVO'
			                           AND ps.vigencia_desde <= :hoy
			                           AND ps.vigencia_hasta >= :hoy)))
			   AND (:historiaFiltro = -1
			        OR (:historiaFiltro = 1) = EXISTS (SELECT 1 FROM historia_clinica hc
			                                            WHERE hc.persona_id = p.id
			                                              AND hc.organization_id = p.organization_id
			                                              AND hc.deleted_at IS NULL))
			   AND (:soloMios = false OR """ + ES_MI_PACIENTE + """
			       )
			   AND (p.documento_clave LIKE :patronClave
			        OR p.apellido_clave LIKE :patronNombre
			        OR p.nombre_clave LIKE :patronNombre
			        OR (p.apellido_clave || ' ' || p.nombre_clave) LIKE :patronNombre
			        OR (p.nombre_clave || ' ' || p.apellido_clave) LIKE :patronNombre
			        OR p.telefono_clave LIKE :patronClave
			        OR UPPER(p.email) LIKE :patronNombre
			        OR EXISTS (SELECT 1 FROM cobertura_paciente cp
			                    WHERE cp.persona_id = p.id
			                      AND cp.organization_id = p.organization_id
			                      AND cp.active = true
			                      AND REGEXP_REPLACE(UPPER(cp.numero_afiliado) COLLATE "C", '[^A-Z0-9]', '', 'g')
			                          LIKE :patronClave))
			""", nativeQuery = true)
	long contar(
			@Param("organizationId") Long organizationId,
			@Param("patronNombre") String patronNombre,
			@Param("patronClave") String patronClave,
			@Param("activoFiltro") int activoFiltro,
			@Param("perfilFiltro") int perfilFiltro,
			@Param("actividadFiltro") int actividadFiltro,
			@Param("historiaFiltro") int historiaFiltro,
			@Param("hoy") LocalDate hoy,
			@Param("soloMios") boolean soloMios,
			@Param("consultorioId") long consultorioId,
			@Param("vinculos") List<Long> vinculos,
			@Param("actorAccountId") long actorAccountId);

	/**
	 * Las personas de la lista con historia clinica vigente (13/11/2026). Lee la tabla de
	 * {@code clinical} con SQL nativo, como el filtro de actividades lee las de {@code activity}:
	 * sin dependencia de modulo, y en una sola consulta por pagina.
	 */
	@Override
	@Query(value = """
			SELECT hc.persona_id FROM historia_clinica hc
			 WHERE hc.organization_id = :organizationId
			   AND hc.persona_id IN (:personaIds)
			   AND hc.deleted_at IS NULL
			""", nativeQuery = true)
	List<Long> conHistoriaClinica(
			@Param("organizationId") Long organizationId,
			@Param("personaIds") List<Long> personaIds);

	/** De las personas de la pagina, las que son «mis pacientes» del actor. Ver {@link #ES_MI_PACIENTE}. */
	@Override
	@Query(value = """
			SELECT p.id FROM persona p
			 WHERE p.organization_id = :organizationId
			   AND p.id IN (:personaIds)
			   AND """ + ES_MI_PACIENTE, nativeQuery = true)
	List<Long> misPacientes(
			@Param("organizationId") Long organizationId,
			@Param("personaIds") List<Long> personaIds,
			@Param("consultorioId") long consultorioId,
			@Param("vinculos") List<Long> vinculos,
			@Param("actorAccountId") long actorAccountId);

	/**
	 * La persona vigente que ya tiene ese documento. Es la que se le muestra al operador cuando
	 * el unique rechaza un alta.
	 */
	@Override
	@Query("""
			SELECT p FROM Persona p
			 WHERE p.organizationId = :organizationId
			   AND p.tipoDocumento = :tipoDocumento
			   AND p.documentoClave = :documentoClave
			   AND p.active = true
			""")
	Optional<Persona> buscarVigentePorDocumento(
			@Param("organizationId") Long organizationId,
			@Param("tipoDocumento") TipoDocumento tipoDocumento,
			@Param("documentoClave") String documentoClave);

	/**
	 * Coincidencias exactas por nombre completo o por telefono (RN-M07-001).
	 *
	 * <p>{@code telefonoClave} puede llegar {@code null} y la condicion lo contempla: sin
	 * telefono, esa mitad no aporta ninguna fila en vez de traer a todas las personas sin
	 * telefono de la organizacion, que es lo que haria un {@code = NULL} mal escrito.
	 *
	 * <p>JPQL y no nativa: no hay centinela ni {@code EXISTS} que lo impida, y el parametro nulo
	 * lleva tipo declarado por la firma del metodo.
	 */
	@Override
	@Query("""
			SELECT p FROM Persona p
			 WHERE p.organizationId = :organizationId
			   AND p.active = true
			   AND ((p.apellidoClave = :apellidoClave AND p.nombreClave = :nombreClave)
			        OR (:telefonoClave IS NOT NULL AND p.telefonoClave = :telefonoClave))
			 ORDER BY p.id ASC
			""")
	List<Persona> buscarCoincidencias(
			@Param("organizationId") Long organizationId,
			@Param("apellidoClave") String apellidoClave,
			@Param("nombreClave") String nombreClave,
			@Param("telefonoClave") String telefonoClave);
}
