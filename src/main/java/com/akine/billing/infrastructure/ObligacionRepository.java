package com.akine.billing.infrastructure;

import com.akine.billing.domain.Obligacion;
import com.akine.billing.domain.port.ObligacionRepositoryPort;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ObligacionRepository
		extends JpaRepository<Obligacion, Long>, ObligacionRepositoryPort {

	@Override
	@Query("""
			SELECT o FROM Obligacion o
			 WHERE o.organizationId = :organizationId
			   AND o.consultorioId = :consultorioId
			   AND o.id = :obligacionId
			""")
	Optional<Obligacion> findByIdInScope(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("obligacionId") long obligacionId);

	/**
	 * <p>Sin filtro por sede ni por organizacion a proposito: una sesion pertenece a UNA sede, asi
	 * que agregarlos no acota nada y abriria la puerta a que un llamador pase el ambito equivocado y
	 * reciba {@code empty} en vez de la obligacion que existe — con lo cual devengaria una segunda
	 * y chocaria contra el unique.
	 */
	@Override
	@Query("""
			SELECT o FROM Obligacion o
			 WHERE o.sesionId = :sesionId
			   AND o.deletedAt IS NULL
			 ORDER BY o.id
			""")
	List<Obligacion> findDeLaSesion(@Param("sesionId") long sesionId);

	@Override
	@Query("""
			SELECT COUNT(DISTINCT o.sesionId) FROM Obligacion o
			 WHERE o.organizationId = :organizationId
			   AND o.personaId = :personaId
			   AND o.concepto = com.akine.billing.domain.ConceptoObligacion.FINANCIADOR
			   AND o.snapshotPlanId = :planId
			   AND o.estado <> com.akine.billing.domain.EstadoObligacion.ANULADA
			   AND o.deletedAt IS NULL
			   AND o.devengadaEn >= :desde
			   AND o.devengadaEn < :hasta
			""")
	long contarSesionesCubiertas(
			@Param("organizationId") long organizationId,
			@Param("personaId") long personaId,
			@Param("planId") long planId,
			@Param("desde") java.time.Instant desde,
			@Param("hasta") java.time.Instant hasta);

	@Override
	@Query("""
			SELECT o FROM Obligacion o
			 WHERE o.organizationId = :organizationId
			   AND o.id IN :ids
			""")
	List<Obligacion> findAllDeLaOrganizacion(
			@Param("organizationId") long organizationId,
			@Param("ids") java.util.Collection<Long> ids);

	@Override
	@Query("""
			SELECT o FROM Obligacion o
			 WHERE o.organizationId = :organizationId
			   AND o.paseId = :paseId
			   AND o.deletedAt IS NULL
			""")
	Optional<Obligacion> findDeLaVenta(
			@Param("organizationId") long organizationId,
			@Param("paseId") long paseId);

	@Override
	@Query("""
			SELECT o FROM Obligacion o
			 WHERE o.organizationId = :organizationId
			   AND o.asistenciaId = :asistenciaId
			   AND o.deletedAt IS NULL
			   AND o.estado <> com.akine.billing.domain.EstadoObligacion.ANULADA
			""")
	Optional<Obligacion> findVivaDeLaAsistencia(
			@Param("organizationId") long organizationId,
			@Param("asistenciaId") long asistenciaId);

	@Override
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			SELECT o FROM Obligacion o
			 WHERE o.organizationId = :organizationId
			   AND o.asistenciaId = :asistenciaId
			   AND o.deletedAt IS NULL
			   AND o.estado <> com.akine.billing.domain.EstadoObligacion.ANULADA
			""")
	Optional<Obligacion> lockVivaDeLaAsistencia(
			@Param("organizationId") long organizationId,
			@Param("asistenciaId") long asistenciaId);

	@Override
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			SELECT o FROM Obligacion o
			 WHERE o.organizationId = :organizationId
			   AND o.claseId = :claseId
			   AND o.deletedAt IS NULL
			   AND o.estado <> com.akine.billing.domain.EstadoObligacion.ANULADA
			 ORDER BY o.id
			""")
	List<Obligacion> lockVivasDeLaClase(
			@Param("organizationId") long organizationId,
			@Param("claseId") long claseId);

	@Override
	@Query("""
			SELECT o.paseId FROM Obligacion o
			 WHERE o.organizationId = :organizationId
			   AND o.paseId IN :paseIds
			   AND o.deletedAt IS NULL
			   AND o.estado <> com.akine.billing.domain.EstadoObligacion.ANULADA
			   AND o.saldo <> o.importeOriginal
			""")
	List<Long> ventasConCobros(
			@Param("organizationId") long organizationId,
			@Param("paseIds") Collection<Long> paseIds);

	@Override
	@Query("""
			SELECT o FROM Obligacion o
			 WHERE o.organizationId = :organizationId
			   AND o.personaId = :personaId
			   AND o.responsable = com.akine.billing.domain.Responsable.PACIENTE
			   AND o.deletedAt IS NULL
			 ORDER BY o.devengadaEn DESC
			""")
	List<Obligacion> findDeLaPersona(
			@Param("organizationId") long organizationId,
			@Param("personaId") long personaId);

	@Override
	@Query("""
			SELECT new com.akine.billing.domain.port.DeudorDelPaciente(
			       o.personaId, SUM(o.saldo), COUNT(o), o.moneda)
			  FROM Obligacion o
			 WHERE o.organizationId = :organizationId
			   AND o.personaId IS NOT NULL
			   AND o.responsable = com.akine.billing.domain.Responsable.PACIENTE
			   AND o.deletedAt IS NULL
			   AND o.estado <> com.akine.billing.domain.EstadoObligacion.ANULADA
			   AND o.saldo > 0
			 GROUP BY o.personaId, o.moneda
			 ORDER BY o.moneda, SUM(o.saldo) DESC, o.personaId
			""")
	List<com.akine.billing.domain.port.DeudorDelPaciente> findDeudoresDelPaciente(
			@Param("organizationId") long organizationId);

	// Dos consultas en vez de ":consultorioId IS NULL OR ...": PostgreSQL no infiere el tipo de un parametro nulo.
	@Query("""
			SELECT new com.akine.billing.domain.port.DeudorDelPaciente(
			       o.personaId, SUM(o.saldo), COUNT(o), o.moneda, o.consultorioId)
			  FROM Obligacion o
			 WHERE o.organizationId = :organizationId
			   AND o.consultorioId = :consultorioId
			   AND o.personaId IS NOT NULL
			   AND o.responsable = com.akine.billing.domain.Responsable.PACIENTE
			   AND o.deletedAt IS NULL
			   AND o.estado <> com.akine.billing.domain.EstadoObligacion.ANULADA
			   AND o.saldo > 0
			 GROUP BY o.personaId, o.consultorioId, o.moneda
			 ORDER BY o.moneda, SUM(o.saldo) DESC, o.personaId, o.consultorioId
			""")
	List<com.akine.billing.domain.port.DeudorDelPaciente> findDeudoresDeLaSede(
			@Param("organizationId") long organizationId, @Param("consultorioId") long consultorioId);

	@Query("""
			SELECT new com.akine.billing.domain.port.DeudorDelPaciente(
			       o.personaId, SUM(o.saldo), COUNT(o), o.moneda, o.consultorioId)
			  FROM Obligacion o
			 WHERE o.organizationId = :organizationId
			   AND o.personaId IS NOT NULL
			   AND o.responsable = com.akine.billing.domain.Responsable.PACIENTE
			   AND o.deletedAt IS NULL
			   AND o.estado <> com.akine.billing.domain.EstadoObligacion.ANULADA
			   AND o.saldo > 0
			 GROUP BY o.personaId, o.consultorioId, o.moneda
			 ORDER BY o.moneda, SUM(o.saldo) DESC, o.personaId, o.consultorioId
			""")
	List<com.akine.billing.domain.port.DeudorDelPaciente> findDeudoresPorSedeDeLaOrganizacion(
			@Param("organizationId") long organizationId);

	@Override
	default List<com.akine.billing.domain.port.DeudorDelPaciente> findDeudoresPorSede(long organizationId, Long consultorioId) {
		return consultorioId == null ? findDeudoresPorSedeDeLaOrganizacion(organizationId) : findDeudoresDeLaSede(organizationId, consultorioId);
	}

	/**
	 * RF-M21-001. Nativo por la paginacion con {@code LIMIT/OFFSET} y por el {@code NOT EXISTS},
	 * que es lo que deja afuera las que ya estan vivas en otro lote sin volver a consultar fila por
	 * fila.
	 *
	 * <p>El {@code NOT EXISTS} espeja la columna generada {@code ocupa_marca} (V56, redefinida en
	 * V110) y no la usa
	 * directamente: la marca vale 1 o NULL, y un predicado sobre ella se leeria peor que los dos
	 * estados que la definen. Si algun dia divergen, el unique sigue siendo el que manda.
	 */
	@Override
	@Query(value = """
			SELECT o.* FROM obligacion o
			 WHERE o.organization_id = :organizationId
			   AND o.consultorio_id = :consultorioId
			   AND o.financiador_id = :financiadorId
			   AND o.responsable = 'FINANCIADOR'
			   AND o.estado IN ('PENDIENTE', 'PARCIAL')
			   AND o.saldo > 0
			   AND o.deleted_at IS NULL
			   AND (CAST(:desde AS timestamptz) IS NULL OR o.devengada_en >= :desde)
			   AND (CAST(:hasta AS timestamptz) IS NULL OR o.devengada_en < :hasta)
			   AND NOT EXISTS (SELECT 1 FROM presentacion_item i
			                    WHERE i.obligacion_id = o.id
			                      AND i.estado IN ('INCLUIDO', 'ACEPTADO', 'DEBITADO_PARCIAL'))
			 ORDER BY o.devengada_en ASC, o.id ASC
			 LIMIT :limite OFFSET :desplazamiento
			""", nativeQuery = true)
	List<Obligacion> findElegiblesParaPresentar(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("financiadorId") long financiadorId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta,
			@Param("limite") int limite,
			@Param("desplazamiento") int desplazamiento);

	// =================================================================================
	// M23 — agregaciones de reporte (AKINE-07.06)
	// =================================================================================
	//
	// Se calculan al leer. NO hay ninguna tabla de resumen economico, y la razon es la
	// misma que sostiene el resto del repositorio: una segunda copia se desincroniza el
	// dia que alguien escribe por otro camino. Aca ese dia esta anunciado —el devengado
	// de financiador se va a recablear— y con un agregado materializado el tablero no se
	// romperia: mentiria.
	//
	// Las tres suman DEUDA (M18). La deuda no es el cobro (M19) ni la caja (M20), y el
	// reporte no publica ningun total que las junte.

	/**
	 * Producido del periodo: lo que se devengo y sigue valiendo.
	 *
	 * <p>Excluye {@code ANULADA} y la baja logica. Lo anulado no desaparece del reporte —seria
	 * inauditable— sino que va en su propio indicador: ver {@link #sumarAnuladoEnElReporte}.
	 */
	@Query("""
			SELECT SUM(o.importeOriginal) FROM Obligacion o
			 WHERE o.organizationId = :organizationId
			   AND o.consultorioId = :consultorioId
			   AND o.estado <> com.akine.billing.domain.EstadoObligacion.ANULADA
			   AND o.deletedAt IS NULL
			   AND o.devengadaEn >= :desde
			   AND o.devengadaEn < :hasta
			""")
	BigDecimal sumarDevengadoEnElReporte(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta);

	/**
	 * Lo devengado y despues anulado, aparte.
	 *
	 * <p>Ni suma al producido ni desaparece. Es lo que responde el caso de QA "correcciones
	 * posteriores": alguien que ve el mes pasado con tres anulaciones entiende por que el total
	 * bajo, en vez de sospechar del reporte.
	 *
	 * <p>Anular no es dar de baja: {@code anular} no toca {@code deletedAt}. Por eso el filtro de
	 * baja logica va igual que en el producido; sin el, una fila dada de baja seguia sumando aca.
	 */
	@Query("""
			SELECT SUM(o.importeOriginal) FROM Obligacion o
			 WHERE o.organizationId = :organizationId
			   AND o.consultorioId = :consultorioId
			   AND o.estado = com.akine.billing.domain.EstadoObligacion.ANULADA
			   AND o.deletedAt IS NULL
			   AND o.devengadaEn >= :desde
			   AND o.devengadaEn < :hasta
			""")
	BigDecimal sumarAnuladoEnElReporte(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta);

	/**
	 * Deuda viva <b>hoy</b>, no a la fecha de corte del reporte.
	 *
	 * <p>Y por eso no recibe el periodo. {@code saldo} es un derivado materializado que refleja el
	 * estado actual; reconstruirlo a una fecha pasada exigiria restar las imputaciones posteriores,
	 * que es una segunda formula de la misma cosa. Va declarado en el {@code criterioDeFecha} del
	 * indicador: <b>un numero honesto y explicado vale mas que uno exacto y silencioso.</b>
	 */
	@Query("""
			SELECT SUM(o.saldo) FROM Obligacion o
			 WHERE o.organizationId = :organizationId
			   AND o.consultorioId = :consultorioId
			   AND o.estado IN (com.akine.billing.domain.EstadoObligacion.PENDIENTE,
			                    com.akine.billing.domain.EstadoObligacion.PARCIAL)
			   AND o.deletedAt IS NULL
			""")
	BigDecimal sumarSaldoVigenteEnElReporte(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId);

	/**
	 * {@link #sumarDevengadoEnElReporte} abierto por dia de la sede (DP-45, serie temporal). Mismo
	 * recorte; el dia sale de {@code devengada_en} con el desfase del tramo, numerico para no
	 * depender de las tablas de zonas de MySQL (ver {@code ConsultaDeReporte.tramosHorarios}).
	 *
	 * @return filas {@code [dia, importe]}
	 */
	@Query(value = """
			SELECT CAST((o.devengada_en AT TIME ZONE 'UTC') + CAST(:desfase AS interval) AS date) AS dia,
			       SUM(o.importe_original) AS total
			  FROM obligacion o
			 WHERE o.organization_id = :organizationId
			   AND o.consultorio_id = :consultorioId
			   AND o.estado <> 'ANULADA'
			   AND o.deleted_at IS NULL
			   AND o.devengada_en >= :desde
			   AND o.devengada_en < :hasta
			 GROUP BY dia
			""", nativeQuery = true)
	List<Object[]> sumarDevengadoPorDiaEnElReporte(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta,
			@Param("desfase") String desfase);

	/**
	 * Lo prestado a un financiador en el periodo (RF-M23-005), por financiador.
	 *
	 * <p>Hasta AKINE F-4 devolvia lista vacia en cualquier despliegue real: nada devengaba
	 * obligaciones con {@code responsable = FINANCIADOR}. Desde F-4 suma la parte del financiador
	 * de cada sesion cubierta por un convenio; el coseguro es del paciente y no entra.
	 */
	@Query(value = """
			SELECT o.financiador_id AS financiador, SUM(o.importe_original) AS total
			  FROM obligacion o
			 WHERE o.organization_id = :organizationId
			   AND o.consultorio_id = :consultorioId
			   AND o.responsable = 'FINANCIADOR'
			   AND o.estado <> 'ANULADA'
			   AND o.deleted_at IS NULL
			   AND o.devengada_en >= :desde
			   AND o.devengada_en < :hasta
			 GROUP BY o.financiador_id
			 ORDER BY total DESC, financiador
			 LIMIT :limite
			""", nativeQuery = true)
	List<Object[]> sumarPrestadoPorFinanciadorEnElReporte(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta,
			@Param("limite") int limite);

	/**
	 * Lo prestado a financiadores en el periodo, <b>sin tope</b>: el mismo universo que
	 * {@link #sumarPrestadoPorFinanciadorEnElReporte} sin abrir por financiador. El {@code LIMIT}
	 * de aquella es solo para las filas de detalle (RNF-M23-004); el indicador no puede depender de
	 * el, o un periodo con mas financiadores que el tope cuenta de menos (A4b, mismo defecto que D3).
	 */
	@Query(value = """
			SELECT SUM(o.importe_original)
			  FROM obligacion o
			 WHERE o.organization_id = :organizationId
			   AND o.consultorio_id = :consultorioId
			   AND o.responsable = 'FINANCIADOR'
			   AND o.estado <> 'ANULADA'
			   AND o.deleted_at IS NULL
			   AND o.devengada_en >= :desde
			   AND o.devengada_en < :hasta
			""", nativeQuery = true)
	BigDecimal sumarPrestadoEnElReporte(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta);

	// =================================================================================
	// M23 — ingresos por servicio (AKINE-09.01b, RF-M23-009)
	// =================================================================================

	/**
	 * Lo devengado del periodo por oferta y por origen ({@code SESION}, {@code VENTA_PASE},
	 * {@code VENTA_ABONO}), con el mismo criterio que {@link #sumarDevengadoEnElReporte}: sin
	 * {@code ANULADA} ni la baja logica. La suma de todas las filas es ese mismo producido.
	 *
	 * <p>Columnas: oferta_id, origen, importe.
	 */
	@Query(value = """
			SELECT o.oferta_id, o.origen, SUM(o.importe_original) AS devengado
			  FROM obligacion o
			 WHERE o.organization_id = :organizationId
			   AND o.consultorio_id = :consultorioId
			   AND o.estado <> 'ANULADA'
			   AND o.deleted_at IS NULL
			   AND o.devengada_en >= :desde
			   AND o.devengada_en < :hasta
			 GROUP BY o.oferta_id, o.origen
			""", nativeQuery = true)
	List<Object[]> sumarDevengadoPorOfertaEnElReporte(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta);

	/**
	 * Lo cobrado que se aplico en el periodo a deudas de la sede, por oferta y origen de la deuda.
	 *
	 * <p>Corta por {@code imputada_en} —cuando la plata se aplico a esa deuda—, no por
	 * {@code cobrado_en}: un anticipo cobrado en septiembre e imputado en octubre es ingreso de ese
	 * servicio en octubre, y en septiembre todavia no era de ningun servicio. Excluye los cobros
	 * anulados (V69: la anulacion devuelve el saldo a la deuda y conserva la fila de imputacion).
	 * La sede es la de la deuda, no la del cobro.
	 *
	 * <p>Llega por {@code ix_cobro_imputacion_fecha} (V106). Columnas: oferta_id, origen, importe.
	 */
	@Query(value = """
			SELECT o.oferta_id, o.origen, SUM(ci.importe) AS cobrado
			  FROM cobro_imputacion ci
			  JOIN cobro c
			    ON c.id = ci.cobro_id
			   AND c.organization_id = ci.organization_id
			  JOIN obligacion o
			    ON o.id = ci.obligacion_id
			   AND o.organization_id = ci.organization_id
			 WHERE ci.organization_id = :organizationId
			   AND o.consultorio_id = :consultorioId
			   AND c.deleted_at IS NULL
			   AND o.deleted_at IS NULL
			   AND ci.imputada_en >= :desde
			   AND ci.imputada_en < :hasta
			 GROUP BY o.oferta_id, o.origen
			""", nativeQuery = true)
	List<Object[]> sumarCobradoImputadoPorOfertaEnElReporte(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta);

	@Override
	@Query(value = """
			SELECT COALESCE(SUM(o.saldo), 0), COUNT(*) FROM obligacion o
			 WHERE o.organization_id = :organizationId
			   AND o.financiador_id = :financiadorId
			   AND o.responsable = 'FINANCIADOR'
			   AND o.estado IN ('PENDIENTE', 'PARCIAL')
			   AND o.saldo > 0
			   AND o.deleted_at IS NULL
			   AND NOT EXISTS (SELECT 1 FROM presentacion_item i
			                    WHERE i.obligacion_id = o.id
			                      AND i.estado IN ('INCLUIDO', 'ACEPTADO', 'DEBITADO_PARCIAL'))
			""", nativeQuery = true)
	List<Object[]> resumirSinPresentarDelFinanciador(
			@Param("organizationId") long organizationId,
			@Param("financiadorId") long financiadorId);

	@Override
	@Query(value = """
			SELECT o.financiador_id, COALESCE(SUM(o.saldo), 0), COUNT(*) FROM obligacion o
			 WHERE o.organization_id = :organizationId
			   AND o.financiador_id IS NOT NULL
			   AND o.responsable = 'FINANCIADOR'
			   AND o.estado IN ('PENDIENTE', 'PARCIAL')
			   AND o.saldo > 0
			   AND o.deleted_at IS NULL
			   AND NOT EXISTS (SELECT 1 FROM presentacion_item i
			                    WHERE i.obligacion_id = o.id
			                      AND i.estado IN ('INCLUIDO', 'ACEPTADO', 'DEBITADO_PARCIAL'))
			 GROUP BY o.financiador_id
			""", nativeQuery = true)
	List<Object[]> resumirSinPresentarPorFinanciador(@Param("organizationId") long organizationId);
}
