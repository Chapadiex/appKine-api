package com.akine.billing.infrastructure;

import com.akine.billing.domain.MovimientoCaja;
import com.akine.billing.domain.port.MovimientoCajaRepositoryPort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * El ledger de caja. <b>Solo lecturas y un {@code save}</b>: no hay update ni delete, y no los va a
 * haber.
 *
 * <p>Un historial que se puede editar no es un historial. La correccion es compensacion, con otra
 * fila. Mismo contrato que los repositorios de {@code turno_evento} y {@code autorizacion_movimiento}.
 */
public interface MovimientoCajaRepository
		extends JpaRepository<MovimientoCaja, Long>, MovimientoCajaRepositoryPort {

	@Override
	@Query("""
			SELECT m FROM MovimientoCaja m
			 WHERE m.organizationId = :organizationId
			   AND m.consultorioId = :consultorioId
			   AND m.id = :movimientoId
			""")
	Optional<MovimientoCaja> findByIdInScope(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("movimientoId") long movimientoId);

	@Override
	@Query("""
			SELECT m FROM MovimientoCaja m
			 WHERE m.organizationId = :organizationId
			   AND m.idempotencyKey = :idempotencyKey
			""")
	Optional<MovimientoCaja> findByIdempotencyKey(
			@Param("organizationId") long organizationId,
			@Param("idempotencyKey") String idempotencyKey);

	/**
	 * El unique lo impide igualmente; esto existe para poder <b>explicarlo</b> con un 409 legible en
	 * vez de dejar que reviente una constraint.
	 */
	@Override
	@Query("""
			SELECT COUNT(m) > 0 FROM MovimientoCaja m
			 WHERE m.organizationId = :organizationId
			   AND m.movimientoOrigenId = :movimientoOrigenId
			""")
	boolean existeReversionDe(
			@Param("organizationId") long organizationId,
			@Param("movimientoOrigenId") long movimientoOrigenId);

	/**
	 * El movimiento que asento un hecho de otro agregado — hoy, el pago de un egreso (M22).
	 *
	 * <p>A lo sumo uno, y lo garantiza el unique de V54 mas el hecho de que un pago tiene un solo
	 * medio. Ver el puerto.
	 *
	 * <p>Nativa y no JPQL porque el origen llega como texto: convertirlo al enum para armar el
	 * predicado obligaria a un {@code valueOf} que convierte un valor desconocido en un 500 en vez
	 * de en un resultado vacio.
	 */
	@Override
	@Query(value = """
			SELECT * FROM movimiento_caja
			 WHERE organization_id = :organizationId
			   AND tipo_origen = :tipoOrigen
			   AND referencia_origen = :referenciaOrigen
			 LIMIT 1
			""", nativeQuery = true)
	Optional<MovimientoCaja> findPorOrigen(
			@Param("organizationId") long organizationId,
			@Param("tipoOrigen") String tipoOrigen,
			@Param("referenciaOrigen") long referenciaOrigen);

	/** Todos los movimientos de un origen. Nativa por lo mismo que {@link #findPorOrigen}. */
	@Override
	@Query(value = """
			SELECT * FROM movimiento_caja
			 WHERE organization_id = :organizationId
			   AND tipo_origen = :tipoOrigen
			   AND referencia_origen = :referenciaOrigen
			 ORDER BY id
			""", nativeQuery = true)
	List<MovimientoCaja> findTodosPorOrigen(
			@Param("organizationId") long organizationId,
			@Param("tipoOrigen") String tipoOrigen,
			@Param("referenciaOrigen") long referenciaOrigen);

	/**
	 * RF-M20-004. Nativo por los filtros opcionales y el {@code LIMIT/OFFSET}.
	 *
	 * <p>El filtro por {@code fecha_negocio} y no por la jornada es lo que hace visibles los
	 * movimientos <b>sin jornada</b> —los que no son en efectivo—, que de otro modo no aparecerian
	 * en ninguna vista y la operatoria del dia quedaria incompleta.
	 */
	@Override
	@Query(value = """
			SELECT * FROM movimiento_caja
			 WHERE organization_id = :organizationId
			   AND consultorio_id = :consultorioId
			   AND (CAST(:jornadaCajaId AS bigint) IS NULL OR jornada_caja_id = :jornadaCajaId)
			   AND (CAST(:fechaNegocio AS date) IS NULL OR fecha_negocio = :fechaNegocio)
			   AND (CAST(:tipo AS varchar) IS NULL OR tipo = :tipo)
			 ORDER BY registrado_en DESC, id DESC
			 LIMIT :limite OFFSET :desplazamiento
			""", nativeQuery = true)
	List<MovimientoCaja> buscar(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("jornadaCajaId") Long jornadaCajaId,
			@Param("fechaNegocio") LocalDate fechaNegocio,
			@Param("tipo") String tipo,
			@Param("limite") int limite,
			@Param("desplazamiento") int desplazamiento);

	/**
	 * Pantalla Movimientos: por periodo de fechas de negocio y por origen. Usa
	 * {@code ix_movimiento_caja_sede_fecha}.
	 */
	@Override
	@Query(value = """
			SELECT * FROM movimiento_caja
			 WHERE organization_id = :organizationId
			   AND consultorio_id = :consultorioId
			   AND (CAST(:desde AS date) IS NULL OR fecha_negocio >= :desde)
			   AND (CAST(:hasta AS date) IS NULL OR fecha_negocio <= :hasta)
			   AND (CAST(:tipo AS varchar) IS NULL OR tipo = :tipo)
			   AND (CAST(:origenes AS varchar) IS NULL
			        OR tipo_origen = ANY(string_to_array(CAST(:origenes AS varchar), ',')))
			 ORDER BY fecha_negocio DESC, registrado_en DESC, id DESC
			 LIMIT :limite OFFSET :desplazamiento
			""", nativeQuery = true)
	List<MovimientoCaja> buscarPorPeriodo(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") LocalDate desde,
			@Param("hasta") LocalDate hasta,
			@Param("tipo") String tipo,
			@Param("origenes") String origenes,
			@Param("limite") int limite,
			@Param("desplazamiento") int desplazamiento);

	/**
	 * De quien vino o a quien fue cada movimiento, en una sola consulta y sin salir de
	 * {@code billing}. Una reversion toma la contraparte del movimiento que compensa.
	 * Cada fila: {@code [movimiento_id, persona_id, financiador_id, egreso_id, beneficiario_nombre]}.
	 */
	@Override
	@Query(value = """
			SELECT m.id,
			       COALESCE(c.persona_id, cr.persona_id) AS persona_id,
			       fp.financiador_id,
			       pe.egreso_id,
			       e.beneficiario_nombre
			  FROM movimiento_caja m
			  LEFT JOIN movimiento_caja o
			         ON o.id = m.movimiento_origen_id AND o.organization_id = m.organization_id
			  LEFT JOIN cobro c
			         ON COALESCE(o.tipo_origen, m.tipo_origen) = 'COBRO'
			        AND c.id = COALESCE(o.referencia_origen, m.referencia_origen)
			        AND c.organization_id = m.organization_id
			  LEFT JOIN cobro_reintegro r
			         ON COALESCE(o.tipo_origen, m.tipo_origen) = 'REINTEGRO'
			        AND r.id = COALESCE(o.referencia_origen, m.referencia_origen)
			        AND r.organization_id = m.organization_id
			  LEFT JOIN cobro cr ON cr.id = r.cobro_id AND cr.organization_id = m.organization_id
			  LEFT JOIN financiador_pago fp
			         ON COALESCE(o.tipo_origen, m.tipo_origen) = 'PAGO_FINANCIADOR'
			        AND fp.id = COALESCE(o.referencia_origen, m.referencia_origen)
			        AND fp.organization_id = m.organization_id
			  LEFT JOIN pago_egreso pe
			         ON COALESCE(o.tipo_origen, m.tipo_origen) = 'PAGO_EGRESO'
			        AND pe.id = COALESCE(o.referencia_origen, m.referencia_origen)
			        AND pe.organization_id = m.organization_id
			  LEFT JOIN egreso e ON e.id = pe.egreso_id AND e.organization_id = m.organization_id
			 WHERE m.organization_id = :organizationId
			   AND m.id IN (:ids)
			""", nativeQuery = true)
	List<Object[]> contrapartes(
			@Param("organizationId") long organizationId,
			@Param("ids") java.util.Collection<Long> ids);

	@Override
	@Query(value = """
			SELECT medio,
			       SUM(CASE WHEN tipo IN ('INGRESO', 'REVERSION_DE_EGRESO')
			                THEN importe ELSE -importe END) AS total,
			       SUM(CASE WHEN tipo = 'INGRESO' THEN importe
			                WHEN tipo = 'REVERSION_DE_INGRESO' THEN -importe
			                ELSE 0 END) AS ingresos,
			       SUM(CASE WHEN tipo = 'EGRESO' THEN importe
			                WHEN tipo = 'REVERSION_DE_EGRESO' THEN -importe
			                ELSE 0 END) AS egresos,
			       COUNT(*) AS cantidad
			  FROM movimiento_caja
			 WHERE organization_id = :organizationId
			   AND consultorio_id = :consultorioId
			   AND fecha_negocio >= :desde
			   AND fecha_negocio <= :hasta
			 GROUP BY medio
			 ORDER BY medio
			""", nativeQuery = true)
	List<Object[]> totalesPorMedioEnPeriodo(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") LocalDate desde,
			@Param("hasta") LocalDate hasta);

	/**
	 * Totales por medio, con el signo que le corresponde a cada tipo.
	 *
	 * <p>Incluye los medios que no afectan el arqueo: es el dato que le dice al administrativo que
	 * de los 120.000 del dia, 60.000 entraron por tarjeta y no estan en el cajon.
	 */
	@Override
	@Query(value = """
			SELECT medio,
			       SUM(CASE WHEN tipo IN ('INGRESO', 'REVERSION_DE_EGRESO')
			                THEN importe ELSE -importe END) AS total,
			       SUM(CASE WHEN tipo = 'INGRESO' THEN importe
			                WHEN tipo = 'REVERSION_DE_INGRESO' THEN -importe
			                ELSE 0 END) AS ingresos,
			       SUM(CASE WHEN tipo = 'EGRESO' THEN importe
			                WHEN tipo = 'REVERSION_DE_EGRESO' THEN -importe
			                ELSE 0 END) AS egresos,
			       COUNT(*) AS cantidad
			  FROM movimiento_caja
			 WHERE organization_id = :organizationId
			   AND jornada_caja_id = :jornadaCajaId
			 GROUP BY medio
			 ORDER BY medio
			""", nativeQuery = true)
	List<Object[]> totalesPorMedio(
			@Param("organizationId") long organizationId,
			@Param("jornadaCajaId") long jornadaCajaId);

	/**
	 * La reconstruccion del saldo desde el ledger. <b>No gobierna: confronta.</b>
	 *
	 * <p>El criterio de aceptacion de la etapa pide que el saldo se pueda reconstruir desde los
	 * movimientos. Quien opera usa la columna materializada; esto existe para poder confrontar las
	 * dos cifras, y si divergen la que miente es la columna.
	 *
	 * <p>No incluye el saldo inicial: eso lo suma el llamador, que es quien tiene la jornada.
	 */
	@Override
	@Query(value = """
			SELECT COALESCE(SUM(CASE WHEN tipo IN ('INGRESO', 'REVERSION_DE_EGRESO')
			                         THEN importe ELSE -importe END), 0)
			  FROM movimiento_caja
			 WHERE organization_id = :organizationId
			   AND jornada_caja_id = :jornadaCajaId
			   AND afecta_arqueo = 1
			""", nativeQuery = true)
	BigDecimal reconstruirSaldoArqueable(
			@Param("organizationId") long organizationId,
			@Param("jornadaCajaId") long jornadaCajaId);

	// =================================================================================
	// M23 — agregaciones de reporte (AKINE-07.06)
	// =================================================================================
	//
	// Las dos suman CAJA (M20): plata que entro o salio de un cajon concreto. NO es lo
	// cobrado (M19) ni la deuda (M18), y el reporte no publica ningun total que las junte.
	//
	// Cortan por `fecha_negocio`, que ya es una fecha LOCAL de la sede, y por eso reciben
	// LocalDate y no instantes. Convertir aca seria imputar el movimiento al dia
	// equivocado: el mismo descuido que `CajaAcceso.fechaDeNegocio` evita desde 07.03, y
	// que hace que un arqueo no cierre por una razon invisible.
	//
	// Las dos filtran por `afecta_arqueo = 1`, que es la columna GENERADA de V54: sumar
	// tambien lo que se cobro con tarjeta daria un "ingreso de caja" que nunca estuvo en
	// ningun cajon.
	//
	// NO excluyen las reversiones, y es deliberado: `movimiento_caja` es un ledger
	// append-only que se compensa, no se edita. Una reversion es un movimiento de su
	// propio tipo y se cuenta como tal; sacarla del conteo rompería el arqueo, que es su
	// razon de ser. La unica excepcion es la conciliacion de cobros, al final, que explica
	// por que.

	/** Efectivo movido en el periodo, por tipo de movimiento ({@code INGRESO}, {@code EGRESO}). */
	@Query(value = """
			SELECT SUM(m.importe)
			  FROM movimiento_caja m
			 WHERE m.organization_id = :organizationId
			   AND m.consultorio_id = :consultorioId
			   AND m.fecha_negocio >= :desde
			   AND m.fecha_negocio <= :hasta
			   AND m.afecta_arqueo = 1
			   AND m.tipo = :tipo
			""", nativeQuery = true)
	BigDecimal sumarEfectivoPorTipoEnElReporte(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") LocalDate desde,
			@Param("hasta") LocalDate hasta,
			@Param("tipo") String tipo);

	/**
	 * {@link #sumarEfectivoPorTipoEnElReporte} abierto por {@code fecha_negocio} (DP-45). Mismo
	 * recorte; la fecha ya es la del dia de la sede y no se convierte.
	 *
	 * @return filas {@code [fecha_negocio, importe]}
	 */
	@Query(value = """
			SELECT m.fecha_negocio AS dia, SUM(m.importe) AS total
			  FROM movimiento_caja m
			 WHERE m.organization_id = :organizationId
			   AND m.consultorio_id = :consultorioId
			   AND m.fecha_negocio >= :desde
			   AND m.fecha_negocio <= :hasta
			   AND m.afecta_arqueo = 1
			   AND m.tipo = :tipo
			 GROUP BY m.fecha_negocio
			""", nativeQuery = true)
	List<Object[]> sumarEfectivoPorTipoYDiaEnElReporte(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") LocalDate desde,
			@Param("hasta") LocalDate hasta,
			@Param("tipo") String tipo);

	/**
	 * Efectivo que entro al cajon <b>por un cobro</b>. Es la mitad derecha de la reconciliacion.
	 *
	 * <p>La izquierda la da {@code CobroRepository.sumarCobradoPorMedioEnElReporte} desde M19, y el
	 * reporte muestra la resta: <b>deberia dar cero</b>. Si no da cero, hay plata cobrada en
	 * efectivo que no entro a ninguna caja, o un ingreso de caja atribuido a un cobro que no
	 * existe.
	 *
	 * <p>Esta consulta es la unica del reporte que existe <b>para ser comparada con otra</b>, no
	 * para sumarse a ninguna.
	 *
	 * <p><b>Neta de anulaciones (D4), por el mismo hecho que la mitad izquierda.</b> Es la unica
	 * excepcion a la regla de arriba de no excluir reversiones: el ingreso de un cobro anulado no
	 * cuenta, igual que el cobro del otro lado (cobro anulado &lt;=&gt; ingreso revertido). Se excluye
	 * el ingreso por tener su reversion, y no restando reversiones por {@code fecha_negocio}: la
	 * anulacion revierte en la jornada abierta el dia en que se anula, que puede ser de otro
	 * periodo, y restarla ahi descuadraria los dos periodos. Si un ingreso de cobro se revirtiera
	 * sin anular el cobro, la diferencia lo mostraria, que es lo que la conciliacion tiene que hacer.
	 * El ledger bruto y el arqueo siguen sin excluir nada.
	 */
	@Query(value = """
			SELECT SUM(m.importe)
			  FROM movimiento_caja m
			 WHERE m.organization_id = :organizationId
			   AND m.consultorio_id = :consultorioId
			   AND m.fecha_negocio >= :desde
			   AND m.fecha_negocio <= :hasta
			   AND m.afecta_arqueo = 1
			   AND m.tipo = 'INGRESO'
			   AND m.tipo_origen = 'COBRO'
			   AND NOT EXISTS (SELECT 1
			                     FROM movimiento_caja r
			                    WHERE r.movimiento_origen_id = m.id
			                      AND r.organization_id = m.organization_id
			                      AND r.tipo = 'REVERSION_DE_INGRESO')
			""", nativeQuery = true)
	BigDecimal sumarEfectivoDeCobrosEnElReporte(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") LocalDate desde,
			@Param("hasta") LocalDate hasta);
}
