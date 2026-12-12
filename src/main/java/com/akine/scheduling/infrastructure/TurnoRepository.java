package com.akine.scheduling.infrastructure;

import com.akine.scheduling.domain.OcupacionDeTurno;
import com.akine.scheduling.domain.Turno;
import com.akine.scheduling.domain.port.SchedulingRepositoryPorts.TurnoRepositoryPort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import jakarta.persistence.QueryHint;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Persistencia de turnos.
 *
 * <p>Las dos consultas de solapamiento son el corazon de la correctitud de la etapa y estan
 * escritas en JPQL a la vista, no derivadas del nombre del metodo: el predicado
 * {@code inicio < :fin AND :inicio < fin} es la definicion de "dos intervalos se cruzan" y quien
 * lea esta clase tiene que poder verificarlo sin reconstruirlo mentalmente desde un nombre de
 * cuarenta caracteres.
 */
public interface TurnoRepository extends JpaRepository<Turno, Long>, TurnoRepositoryPort {

	@Override
	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.consultorioId = :consultorioId
			   AND t.id = :turnoId
			""")
	Optional<Turno> findByIdInScope(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("turnoId") long turnoId);

	@Override
	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.id IN :turnoIds
			""")
	List<Turno> findTodosPorId(
			@Param("organizationId") long organizationId,
			@Param("turnoIds") Collection<Long> turnoIds);

	/**
	 * <p>Sin filtro de baja logica, y a proposito: los turnos cancelados del dia forman parte de
	 * lo que la recepcion necesita ver. Es la unica consulta de esta clase que los incluye.
	 */
	@Override
	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.consultorioId = :consultorioId
			   AND t.inicio >= :desde
			   AND t.inicio < :hasta
			 ORDER BY t.inicio ASC, t.id ASC
			""")
	List<Turno> findDeLaSedeEnVentana(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta);

	@Override
	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.consultorioId = :consultorioId
			   AND t.profesionalMembershipId IN :profesionalMembershipIds
			   AND t.inicio >= :desde
			   AND t.inicio < :hasta
			""")
	List<Turno> findDeProfesionalesEnSedeEnVentana(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("profesionalMembershipIds") Collection<Long> profesionalMembershipIds,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta);

	@Override
	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.consultorioId = :consultorioId
			   AND t.estado = com.akine.scheduling.domain.EstadoTurno.CANCELADO
			   AND t.inicio >= :desde
			   AND t.inicio < :hasta
			 ORDER BY t.inicio ASC, t.id ASC
			""")
	List<Turno> findCanceladosDeLaSedeEnVentana(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta);

	/**
	 * <p>Cuentan RESERVADO y CONFIRMADO (un turno con el paciente en la recepcion sigue en uno de los dos) con {@code deletedAt IS NULL}; CANCELADO y
	 * AUSENTE quedan afuera.
	 */
	@Query("""
			SELECT COUNT(t) > 0 FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.consultorioId = :consultorioId
			   AND t.profesionalMembershipId = :profesionalMembershipId
			   AND t.personaId = :personaId
			   AND t.deletedAt IS NULL
			   AND t.estado IN (
			       com.akine.scheduling.domain.EstadoTurno.RESERVADO,
			       com.akine.scheduling.domain.EstadoTurno.CONFIRMADO)
			""")
	boolean existeTurnoVivoDeProfesionalConPersona(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("profesionalMembershipId") long profesionalMembershipId,
			@Param("personaId") long personaId);

	@Override
	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.idempotencyKey = :idempotencyKey
			""")
	Optional<Turno> findByIdempotencyKey(
			@Param("organizationId") long organizationId,
			@Param("idempotencyKey") String idempotencyKey);

	/**
	 * <p>{@code deletedAt IS NULL} y no un filtro posterior en memoria: un turno cancelado libera
	 * su lugar, y traerlo para descartarlo despues haria que la consulta crezca con la historia de
	 * la sede en vez de con su ocupacion.
	 *
	 * <p>Los dos extremos superiores son EXCLUSIVOS, en las dos puntas de la comparacion. Un turno
	 * que termina exactamente cuando empieza el otro <b>no</b> se cruza con el: es el caso normal
	 * de dos turnos consecutivos, y tratarlo como conflicto dejaria media agenda sin reservar.
	 */
	@Override
	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.profesionalMembershipId = :profesionalMembershipId
			   AND t.deletedAt IS NULL
			   AND t.inicio < :fin
			   AND :inicio < t.fin
			""")
	List<Turno> findVivosDeProfesionalQueCruzan(
			@Param("organizationId") long organizationId,
			@Param("profesionalMembershipId") long profesionalMembershipId,
			@Param("inicio") Instant inicio,
			@Param("fin") Instant fin);

	@Override
	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.profesionalMembershipId IN :profesionalMembershipIds
			   AND t.deletedAt IS NULL
			   AND t.inicio < :fin
			   AND :inicio < t.fin
			""")
	List<Turno> findVivosDeProfesionalesQueCruzan(
			@Param("organizationId") long organizationId,
			@Param("profesionalMembershipIds") Collection<Long> profesionalMembershipIds,
			@Param("inicio") Instant inicio,
			@Param("fin") Instant fin);

	@Override
	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.espacioId = :espacioId
			   AND t.deletedAt IS NULL
			   AND t.inicio < :fin
			   AND :inicio < t.fin
			""")
	List<Turno> findVivosDeEspacioQueCruzan(
			@Param("organizationId") long organizationId,
			@Param("espacioId") long espacioId,
			@Param("inicio") Instant inicio,
			@Param("fin") Instant fin);

	/**
	 * <p>Compara {@code inicio} por IGUALDAD, y aca si corresponde: el cupo es de un slot concreto
	 * de una oferta concreta, y dos turnos de la misma oferta que empiezan a la misma hora son por
	 * definicion el mismo slot. El solapamiento —que es otra pregunta— lo cubren las dos consultas
	 * de arriba.
	 */
	@Override
	@Query("""
			SELECT COUNT(t) FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.ofertaId = :ofertaId
			   AND t.inicio = :inicio
			   AND t.deletedAt IS NULL
			""")
	long contarVivosEnSlot(
			@Param("organizationId") long organizationId,
			@Param("ofertaId") long ofertaId,
			@Param("inicio") Instant inicio);

	@Override
	@Query("""
			SELECT COUNT(t) FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.ofertaId = :ofertaId
			   AND t.profesionalMembershipId = :profesionalMembershipId
			   AND t.inicio = :inicio
			   AND t.deletedAt IS NULL
			""")
	long contarVivosEnSlotDelProfesional(
			@Param("organizationId") long organizationId,
			@Param("ofertaId") long ofertaId,
			@Param("profesionalMembershipId") long profesionalMembershipId,
			@Param("inicio") Instant inicio);

	@Override
	@Query("""
			SELECT COUNT(t) FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.consultorioId = :consultorioId
			   AND t.sobreturno = true
			   AND t.deletedAt IS NULL
			   AND t.inicio < :fin
			   AND t.fin > :inicio
			   AND ((:profesionalMembershipId = -1L AND t.ofertaId = :ofertaId)
			        OR t.profesionalMembershipId = :profesionalMembershipId)
			   AND t.id <> :turnoExcluidoId
			""")
	long contarSobreturnosQueCruzan(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("ofertaId") long ofertaId,
			@Param("profesionalMembershipId") long profesionalMembershipId,
			@Param("inicio") Instant inicio,
			@Param("fin") Instant fin,
			@Param("turnoExcluidoId") long turnoExcluidoId);

	/** Por solapamiento y sin filtrar por sede: un profesional no se desdobla entre dos sedes. */
	@Override
	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.deletedAt IS NULL
			   AND (t.profesionalMembershipId IN :profesionalIds OR t.espacioId IN :espacioIds)
			   AND t.inicio < :hasta
			   AND t.fin > :desde
			""")
	List<Turno> findVivosDeRecursosEnVentana(
			@Param("organizationId") long organizationId,
			@Param("profesionalIds") Collection<Long> profesionalIds,
			@Param("espacioIds") Collection<Long> espacioIds,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta);

	@Override
	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.planId IN :planIds
			 ORDER BY t.inicio ASC, t.id ASC
			""")
	List<Turno> findDeLosPlanes(
			@Param("organizationId") long organizationId,
			@Param("planIds") Collection<Long> planIds);

	/**
	 * Los turnos de un caso, <b>con</b> los cancelados (M31): cancelar sella {@code deleted_at} y
	 * filtrarlo borraria justo lo que mide la adherencia.
	 */
	@QueryHints(@QueryHint(name = org.hibernate.jpa.HibernateHints.HINT_READ_ONLY, value = "true"))
	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.casoId = :casoId
			 ORDER BY t.inicio ASC, t.id ASC
			""")
	List<Turno> findDelCasoConCancelados(
			@Param("organizationId") long organizationId,
			@Param("casoId") long casoId);

	/** Los turnos de varios casos, con los cancelados, en una consulta (seguimiento del asistente). */
	@QueryHints(@QueryHint(name = org.hibernate.jpa.HibernateHints.HINT_READ_ONLY, value = "true"))
	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.casoId IN :casoIds
			 ORDER BY t.inicio ASC, t.id ASC
			""")
	List<Turno> findDeCasosConCancelados(
			@Param("organizationId") long organizationId,
			@Param("casoIds") java.util.Collection<Long> casoIds);

	@Override
	@Query("SELECT t FROM Turno t WHERE t.organizationId = :organizationId AND t.id = :turnoId")
	java.util.Optional<Turno> findByIdEnOrganizacion(
			@Param("organizationId") long organizationId, @Param("turnoId") long turnoId);

	@Override
	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.personaId = :personaId
			   AND t.inicio >= :desde AND t.inicio < :hasta
			 ORDER BY t.inicio ASC, t.id ASC
			""")
	List<Turno> findDeLaPersonaEnOrganizacion(
			@Param("organizationId") long organizationId,
			@Param("personaId") long personaId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta);

	@Override
	@Query("""
			SELECT COUNT(t) FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.personaId = :personaId
			   AND t.origen = :origen
			   AND t.deletedAt IS NULL
			   AND t.estado IN (com.akine.scheduling.domain.EstadoTurno.RESERVADO,
			                    com.akine.scheduling.domain.EstadoTurno.CONFIRMADO)
			   AND t.inicio >= :ahora
			""")
	long contarFuturosDeLaPersonaPorOrigen(
			@Param("organizationId") long organizationId,
			@Param("personaId") long personaId,
			@Param("origen") com.akine.scheduling.domain.OrigenDeTurno origen,
			@Param("ahora") Instant ahora);

	@Override
	default List<Turno> findDeLaPersonaEnSede(
			long organizationId, long consultorioId, long personaId, boolean soloFuturos, Instant ahora,
			int pagina, int tamano) {
		org.springframework.data.domain.PageRequest pedido =
				org.springframework.data.domain.PageRequest.of(pagina, tamano);
		// Lo que viene se lee del mas cercano al mas lejano; el historial, del mas nuevo al mas viejo.
		// Con un solo orden, pedir "los proximos cinco" devolvia los cinco mas lejanos.
		return soloFuturos
				? proximosDeLaPersonaEnSede(organizationId, consultorioId, personaId, ahora, pedido)
				: paginaDeLaPersonaEnSede(organizationId, consultorioId, personaId, pedido);
	}

	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.consultorioId = :consultorioId
			   AND t.personaId = :personaId
			   AND t.deletedAt IS NULL
			   AND t.inicio >= :ahora
			 ORDER BY t.inicio ASC, t.id ASC
			""")
	List<Turno> proximosDeLaPersonaEnSede(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("personaId") long personaId,
			@Param("ahora") Instant ahora,
			org.springframework.data.domain.Pageable pagina);

	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.consultorioId = :consultorioId
			   AND t.personaId = :personaId
			 ORDER BY t.inicio DESC, t.id DESC
			""")
	List<Turno> paginaDeLaPersonaEnSede(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("personaId") long personaId,
			org.springframework.data.domain.Pageable pagina);

	@Override
	@Query("""
			SELECT COUNT(t) FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.consultorioId = :consultorioId
			   AND t.personaId = :personaId
			   AND (:soloFuturos = FALSE OR (t.deletedAt IS NULL AND t.inicio >= :ahora))
			""")
	long contarDeLaPersonaEnSede(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("personaId") long personaId,
			@Param("soloFuturos") boolean soloFuturos,
			@Param("ahora") Instant ahora);

	/**
	 * <p>Se filtra por {@code inicio} dentro de la ventana y no por solapamiento: lo que el motor
	 * necesita es el cupo consumido de cada SLOT, y un slot se identifica por su instante de inicio.
	 * Un turno que empieza antes de la ventana y se mete adentro no ocupa ningun slot de esta oferta
	 * — ocupa al profesional, y de eso se encarga la consulta de solapamiento.
	 */
	@Override
	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.ofertaId = :ofertaId
			   AND t.deletedAt IS NULL
			   AND t.inicio >= :desde
			   AND t.inicio < :hasta
			""")
	List<Turno> findVivosDeLaOfertaEnVentana(
			@Param("organizationId") long organizationId,
			@Param("ofertaId") long ofertaId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta);

	/** La misma ventana que {@link #findVivosDeLaOfertaEnVentana}, sin cargar las entidades. */
	@Override
	@Query("""
			SELECT new com.akine.scheduling.domain.OcupacionDeTurno(
			       t.inicio, t.profesionalMembershipId, t.espacioId)
			  FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.ofertaId = :ofertaId
			   AND t.deletedAt IS NULL
			   AND t.inicio >= :desde
			   AND t.inicio < :hasta
			""")
	List<OcupacionDeTurno> findOcupacionDeLaOfertaEnVentana(
			@Param("organizationId") long organizationId,
			@Param("ofertaId") long ofertaId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta);

	/**
	 * Nativa y no JPQL por el {@code LIMIT}: JPQL no lo tiene y la alternativa —{@code Pageable}—
	 * obligaria a que el puerto del dominio conociera un tipo de Spring Data.
	 */
	@Override
	@Query(value = """
			SELECT * FROM turno t
			 WHERE t.organization_id = :organizationId
			   AND t.persona_id = :personaId
			 ORDER BY t.inicio DESC, t.id DESC
			 LIMIT :limite
			""", nativeQuery = true)
	List<Turno> findDeLaPersona(
			@Param("organizationId") long organizationId,
			@Param("personaId") long personaId,
			@Param("limite") int limite);

	@Override
	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.serieId = :serieId
			 ORDER BY t.inicio ASC, t.id ASC
			""")
	List<Turno> findDeLaSerie(
			@Param("organizationId") long organizationId,
			@Param("serieId") long serieId);

	@Override
	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.serieId IN :serieIds
			 ORDER BY t.inicio ASC, t.id ASC
			""")
	List<Turno> findDeLasSeries(
			@Param("organizationId") long organizationId,
			@Param("serieIds") Collection<Long> serieIds);

	// =================================================================================
	// Sondas de impacto de F2 (paquete E-1)
	// =================================================================================
	//
	// Las cuatro comparten el mismo predicado de "pendiente", repetido a la vista en cada una
	// en vez de derivado: deletedAt IS NULL, estado comprometido y fin > :at. Ver el javadoc
	// del puerto para por que AUSENTE no cuenta y el turno en curso si.

	@Override
	@Query("""
			SELECT COUNT(t) FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.consultorioId = :consultorioId
			   AND t.deletedAt IS NULL
			   AND t.estado IN (
			       com.akine.scheduling.domain.EstadoTurno.RESERVADO,
			       com.akine.scheduling.domain.EstadoTurno.CONFIRMADO)
			   AND t.fin > :at
			""")
	long contarPendientesDeLaSede(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("at") Instant at);

	@Override
	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.espacioId = :espacioId
			   AND t.deletedAt IS NULL
			   AND t.estado IN (
			       com.akine.scheduling.domain.EstadoTurno.RESERVADO,
			       com.akine.scheduling.domain.EstadoTurno.CONFIRMADO)
			   AND t.fin > :at
			 ORDER BY t.inicio ASC, t.id ASC
			""")
	List<Turno> findPendientesDelEspacio(
			@Param("organizationId") long organizationId,
			@Param("espacioId") long espacioId,
			@Param("at") Instant at);

	@Override
	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.profesionalMembershipId = :profesionalMembershipId
			   AND t.deletedAt IS NULL
			   AND t.estado IN (
			       com.akine.scheduling.domain.EstadoTurno.RESERVADO,
			       com.akine.scheduling.domain.EstadoTurno.CONFIRMADO)
			   AND t.fin > :at
			 ORDER BY t.inicio ASC, t.id ASC
			""")
	List<Turno> findPendientesDelProfesional(
			@Param("organizationId") long organizationId,
			@Param("profesionalMembershipId") long profesionalMembershipId,
			@Param("at") Instant at);

	@Override
	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.consultorioId = :consultorioId
			   AND t.profesionalMembershipId = :profesionalMembershipId
			   AND t.deletedAt IS NULL
			   AND t.estado IN (
			       com.akine.scheduling.domain.EstadoTurno.RESERVADO,
			       com.akine.scheduling.domain.EstadoTurno.CONFIRMADO)
			   AND t.inicio >= :desde
			   AND t.inicio < :hasta
			 ORDER BY t.inicio ASC, t.id ASC
			""")
	List<Turno> findPendientesDelProfesionalEnLaSede(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("profesionalMembershipId") long profesionalMembershipId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta);

	@Override
	@Query("""
			SELECT t FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.consultorioId = :consultorioId
			   AND t.deletedAt IS NULL
			   AND t.estado IN (
			       com.akine.scheduling.domain.EstadoTurno.RESERVADO,
			       com.akine.scheduling.domain.EstadoTurno.CONFIRMADO)
			   AND t.inicio >= :desde
			   AND t.inicio < :hasta
			 ORDER BY t.inicio ASC, t.id ASC
			""")
	List<Turno> findPendientesEnLaSede(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta);

	// =================================================================================
	// M23 — agregaciones de reporte (AKINE-07.06)
	// =================================================================================

	/**
	 * Turnos por dia y por estado en el periodo (RF-M23-002).
	 *
	 * <p><b>Se calcula al leer y no se materializa.</b> No existe ninguna tabla de resumen de
	 * turnos, por la misma razon por la que la disponibilidad efectiva se calcula al leer: una
	 * segunda copia se desincroniza el dia que alguien escribe por otro camino.
	 *
	 * <p>Nativa por dos motivos: el {@code LIMIT} —que JPQL no tiene— y {@code CONVERT_TZ}, que
	 * es lo que agrupa por el <b>dia de la sede</b> y no por el del servidor. Sin esa conversion
	 * un turno de las 21:30 en Ushuaia cae en la fila del dia siguiente, y el reporte no falla:
	 * da otro numero.
	 *
	 * <p>{@code CONVERT_TZ} devuelve {@code NULL} si la base no tiene cargadas las tablas de zonas
	 * horarias; el {@code IFNULL} degrada al instante UTC en vez de perder la fila entera, porque
	 * un turno que desaparece del conteo es peor que uno imputado al dia de al lado.
	 *
	 * <p>Agrupa por el <b>texto</b> de {@code estado} y no por un enum: un estado nuevo tiene que
	 * seguir contando en vez de romper el reporte.
	 *
	 * <p><b>Los cancelados cuentan.</b> Cancelar sella {@code deleted_at} para liberar el lugar
	 * (RN-M12-002), asi que filtrar solo por {@code deleted_at IS NULL} dejaba el indicador de
	 * cancelados siempre en cero. La baja logica entra <b>solo</b> con estado {@code CANCELADO}:
	 * hoy es el unico camino que sella {@code deleted_at} en un turno, y si aparece otro, sus filas
	 * siguen fuera del reporte.
	 *
	 * <p><b>Actividad propia (G-1, DP-15).</b> Con {@code recortar} en verdadero cuenta solo los
	 * turnos cuyo profesional es una de {@code memberships}: es el reporte "Limitado" del
	 * {@code PROFESIONAL}. Un turno sin profesional —oferta que no lo requiere— no es actividad de
	 * nadie y queda afuera. Es la MISMA consulta con un filtro mas, no una segunda formula.
	 */
	@Query(value = """
			SELECT CAST(t.inicio AT TIME ZONE :zona AS date) AS dia,
			       t.estado AS estado,
			       COUNT(*) AS cantidad
			  FROM turno t
			 WHERE t.organization_id = :organizationId
			   AND t.consultorio_id = :consultorioId
			   AND (t.deleted_at IS NULL OR t.estado = 'CANCELADO')
			   AND t.inicio >= :desde
			   AND t.inicio < :hasta
			   AND (:recortar = FALSE OR t.profesional_membership_id IN (:memberships))
			 GROUP BY dia, t.estado
			 ORDER BY dia, t.estado
			 LIMIT :limite
			""", nativeQuery = true)
	List<Object[]> contarPorDiaYEstadoEnElReporte(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta,
			@Param("zona") String zona,
			@Param("limite") int limite,
			@Param("recortar") boolean recortar,
			@Param("memberships") Collection<Long> memberships);

	/**
	 * Los totales por estado del periodo, <b>sin tope</b>: el mismo universo y el mismo recorte que
	 * {@link #contarPorDiaYEstadoEnElReporte}, sin abrir por dia. El {@code LIMIT} de aquella es
	 * solo para las filas de detalle (RNF-M23-004); los indicadores no pueden depender de el, o un
	 * periodo con mas de 500 grupos dia por estado cuenta de menos (D3).
	 */
	@Query(value = """
			SELECT t.estado AS estado,
			       COUNT(*) AS cantidad
			  FROM turno t
			 WHERE t.organization_id = :organizationId
			   AND t.consultorio_id = :consultorioId
			   AND (t.deleted_at IS NULL OR t.estado = 'CANCELADO')
			   AND t.inicio >= :desde
			   AND t.inicio < :hasta
			   AND (:recortar = FALSE OR t.profesional_membership_id IN (:memberships))
			 GROUP BY t.estado
			""", nativeQuery = true)
	List<Object[]> contarPorEstadoEnElReporte(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta,
			@Param("recortar") boolean recortar,
			@Param("memberships") Collection<Long> memberships);

	/**
	 * Turnos del periodo que fueron reprogramados alguna vez (RF-M23-002).
	 *
	 * <p>Se cuenta por {@code reprogramado_en} y <b>no por {@code turno_evento}</b>: es una columna
	 * del propio turno, cae dentro del rango que {@code ix_turno_sede_dia} ya cubre, y contarla
	 * desde el append-only pediria un indice nuevo sobre una tabla que crece sin techo para
	 * responder exactamente lo mismo.
	 *
	 * <p>Mismo universo que {@link #contarPorDiaYEstadoEnElReporte}: un turno reprogramado y
	 * despues cancelado fue reprogramado igual.
	 *
	 * <p>{@code recortar} y {@code memberships}: ver {@link #contarPorDiaYEstadoEnElReporte}.
	 */
	@Query("""
			SELECT COUNT(t) FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.consultorioId = :consultorioId
			   AND (t.deletedAt IS NULL
			        OR t.estado = com.akine.scheduling.domain.EstadoTurno.CANCELADO)
			   AND t.reprogramadoEn IS NOT NULL
			   AND t.inicio >= :desde
			   AND t.inicio < :hasta
			   AND (:recortar = false OR t.profesionalMembershipId IN :memberships)
			""")
	long contarReprogramadosEnElReporte(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta,
			@Param("recortar") boolean recortar,
			@Param("memberships") Collection<Long> memberships);

	/**
	 * Turnos del periodo cuya recepcion vigente esta EN_ESPERA (E-4, DP-16).
	 *
	 * <p>Desde E-4 la espera es un estado de la Recepcion y no del Turno, asi que contarla por
	 * {@code turno.estado} daria siempre cero. Mismo recorte por actividad propia que el resto.
	 */
	@Query("""
			SELECT COUNT(t) FROM Turno t
			 WHERE t.organizationId = :organizationId
			   AND t.consultorioId = :consultorioId
			   AND t.deletedAt IS NULL
			   AND t.inicio >= :desde
			   AND t.inicio < :hasta
			   AND (:recortar = false OR t.profesionalMembershipId IN :memberships)
			   AND EXISTS (SELECT 1 FROM Recepcion r
			                WHERE r.organizationId = t.organizationId
			                  AND r.turnoId = t.id
			                  AND r.estado = com.akine.scheduling.domain.EstadoRecepcion.EN_ESPERA)
			""")
	long contarEnEsperaEnElReporte(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta,
			@Param("recortar") boolean recortar,
			@Param("memberships") Collection<Long> memberships);
}
