package com.akine.billing.infrastructure;

import com.akine.billing.domain.Egreso;
import com.akine.billing.domain.port.EgresoRepositoryPort;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Egresos. Las dos escrituras del saldo son <b>UPDATE condicionales nativos</b>.
 *
 * <p>Nativos y no JPQL a proposito: la condicion del {@code WHERE} es lo que decide la correctitud
 * y tiene que estar a la vista de quien lee. Hacerlas por JPA exigiria ademas cargar la entidad
 * antes, que es exactamente la lectura previa que se quiere evitar — ahi es donde se cuela la
 * ventana entre dos administrativos concurrentes.
 *
 * <p>Llevan {@code clearAutomatically} y {@code flushAutomatically} por la misma razon que
 * {@link JornadaCajaRepository}: <b>un UPDATE nativo no actualiza la copia que la sesion de JPA
 * tiene en memoria</b>, y releer el egreso despues de escribirlo devolveria el saldo viejo —
 * justamente la relectura que decide si el rechazo fue "no lo admite el estado" o "no alcanza el
 * saldo".
 *
 * <p><b>Las dos avanzan {@code version}</b> (carrera pago contra anulacion, web #94): un UPDATE
 * nativo que no la toca deja pasar intacto el {@code WHERE version = N} de cualquier escritura por
 * JPA que haya leido el egreso antes, y esa escritura pisa el saldo sin que nada falle.
 *
 * <p><b>No hay delete</b>: RN-M22-002, anular no significa borrar.
 */
public interface EgresoRepository extends JpaRepository<Egreso, Long>, EgresoRepositoryPort {

	@Override
	@Query("""
			SELECT e FROM Egreso e
			 WHERE e.organizationId = :organizationId
			   AND e.consultorioId = :consultorioId
			   AND e.id = :egresoId
			""")
	Optional<Egreso> findByIdInScope(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("egresoId") long egresoId);

	/** El lock de fila de la anulacion. Ver el javadoc del puerto. */
	@Override
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			SELECT e FROM Egreso e
			 WHERE e.organizationId = :organizationId
			   AND e.consultorioId = :consultorioId
			   AND e.id = :egresoId
			""")
	Optional<Egreso> findByIdInScopeParaEscribir(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("egresoId") long egresoId);

	@Override
	@Query("""
			SELECT e FROM Egreso e
			 WHERE e.organizationId = :organizationId
			   AND e.idempotencyKey = :idempotencyKey
			""")
	Optional<Egreso> findByIdempotencyKey(
			@Param("organizationId") long organizationId,
			@Param("idempotencyKey") String idempotencyKey);

	/**
	 * El caso borde "factura externa duplicada", con 409 legible.
	 *
	 * <p>Excluye los anulados: sin eso, un egreso cargado por error dejaria ese numero de factura
	 * quemado para siempre. Es lo mismo que hace {@code anulado_key} en el unique.
	 */
	@Override
	@Query("""
			SELECT e FROM Egreso e
			 WHERE e.organizationId = :organizationId
			   AND e.beneficiarioClave = :beneficiarioClave
			   AND e.comprobanteTipo = :comprobanteTipo
			   AND e.comprobanteNumero = :comprobanteNumero
			   AND e.estado <> com.akine.billing.domain.EstadoEgreso.ANULADO
			""")
	Optional<Egreso> findVigentePorComprobante(
			@Param("organizationId") long organizationId,
			@Param("beneficiarioClave") String beneficiarioClave,
			@Param("comprobanteTipo") String comprobanteTipo,
			@Param("comprobanteNumero") String comprobanteNumero);

	/**
	 * RF-M22-004. Nativo por los filtros opcionales y el {@code LIMIT/OFFSET}.
	 *
	 * <p>El recorte por fecha es un rango semiabierto de instantes y no {@code DATE(registrado_en)}:
	 * la columna es UTC y el dia que pide la bandeja es el de la sede.
	 */
	@Override
	@Query(value = """
			SELECT * FROM egreso
			 WHERE organization_id = :organizationId
			   AND consultorio_id = :consultorioId
			   AND (CAST(:estado AS varchar) IS NULL OR estado = :estado)
			   AND (CAST(:categoria AS varchar) IS NULL OR categoria = :categoria)
			   AND (CAST(:beneficiarioClave AS varchar) IS NULL OR beneficiario_clave = :beneficiarioClave)
			   AND (CAST(:desde AS timestamptz) IS NULL OR registrado_en >= :desde)
			   AND (CAST(:hasta AS timestamptz) IS NULL OR registrado_en < :hasta)
			   AND (CAST(:patron AS varchar) IS NULL
			        OR beneficiario_nombre LIKE :patron
			        OR beneficiario_documento LIKE :patron
			        OR concepto LIKE :patron
			        OR comprobante_numero LIKE :patron
			        OR estado = ANY(string_to_array(CAST(:estadosPorTexto AS varchar), ','))
			        OR categoria = ANY(string_to_array(CAST(:categoriasPorTexto AS varchar), ',')))
			 ORDER BY registrado_en DESC, id DESC
			 LIMIT :limite OFFSET :desplazamiento
			""", nativeQuery = true)
	@SuppressWarnings("checkstyle:ParameterNumber")
	List<Egreso> buscar(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("estado") String estado,
			@Param("categoria") String categoria,
			@Param("beneficiarioClave") String beneficiarioClave,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta,
			@Param("patron") String patron,
			@Param("estadosPorTexto") String estadosPorTexto,
			@Param("categoriasPorTexto") String categoriasPorTexto,
			@Param("limite") int limite,
			@Param("desplazamiento") int desplazamiento);

	/**
	 * El descuento atomico. La condicion {@code saldo_pendiente >= :importe} es todo el diseno.
	 *
	 * <p>Filtra tambien por estado: un borrador no se paga y un anulado tampoco. El predicado
	 * explicito impide que un cambio futuro en como se anula deje pasar un pago contra un
	 * compromiso que ya no existe — mismo criterio que {@code CobroRepository.descontarSaldo}.
	 *
	 * @return cero filas = el estado no lo admite, o no alcanza el saldo. El servicio lo desambigua
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(value = """
			UPDATE egreso
			   SET saldo_pendiente = saldo_pendiente - :importe,
			       version = version + 1
			 WHERE id = :egresoId
			   AND organization_id = :organizationId
			   AND estado = 'CONFIRMADO'
			   AND saldo_pendiente >= :importe
			""", nativeQuery = true)
	@Override
	int descontarSaldo(
			@Param("organizationId") long organizationId,
			@Param("egresoId") long egresoId,
			@Param("importe") BigDecimal importe);

	/**
	 * La vuelta: un pago anulado devuelve lo suyo al saldo.
	 *
	 * <p>Sin condicion de importe —devolver no puede pasarse de cero— pero si de estado: un egreso
	 * anulado no puede recibir saldo de vuelta, porque se anula solo cuando no tiene pagos.
	 *
	 * @return cero filas = el estado ya no lo admite
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(value = """
			UPDATE egreso
			   SET saldo_pendiente = saldo_pendiente + :importe,
			       version = version + 1
			 WHERE id = :egresoId
			   AND organization_id = :organizationId
			   AND estado IN ('CONFIRMADO', 'PAGADO')
			   AND saldo_pendiente + :importe <= importe_total
			""", nativeQuery = true)
	@Override
	int devolverSaldo(
			@Param("organizationId") long organizationId,
			@Param("egresoId") long egresoId,
			@Param("importe") BigDecimal importe);

	/**
	 * Deriva el estado del saldo, en una sentencia.
	 *
	 * <p>Con SQL y no leyendo la entidad para cambiarle el estado en Java: leerla despues del
	 * UPDATE de arriba traeria la version que la sesion de JPA tiene cacheada, que ya no refleja el
	 * saldo real. Es una trampa que este repositorio ya pago antes.
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(value = """
			UPDATE egreso
			   SET estado = CASE WHEN saldo_pendiente = 0 THEN 'PAGADO' ELSE 'CONFIRMADO' END
			 WHERE id = :egresoId
			   AND organization_id = :organizationId
			   AND estado IN ('CONFIRMADO', 'PAGADO')
			""", nativeQuery = true)
	@Override
	void actualizarEstadoPorSaldo(
			@Param("organizationId") long organizationId,
			@Param("egresoId") long egresoId);

	// =================================================================================
	// M23 — agregaciones de reporte (AKINE-07.06)
	// =================================================================================
	//
	// Todas suman EGRESO (M22), el quinto concepto economico. NO es un movimiento de
	// caja: un egreso confirmado que todavia no se pago no movio un peso de ningun cajon,
	// y un egreso pagado por transferencia salio del centro sin tocar el arqueo.
	//
	// Desde DP-39 el egreso puede imputarse a una oferta, y la resta existe en un solo lugar:
	// la rentabilidad por servicio del reporte SERVICIOS (RentabilidadPorServicioEnElReporte),
	// que abre estos mismos egresos por oferta. El reporte economico sigue sin restarlos.

	/**
	 * Egresos confirmados en el periodo.
	 *
	 * <p>Incluye {@code PAGADO}: un egreso pagado sigue siendo un egreso confirmado del periodo, y
	 * dejarlo afuera haria que el total <b>bajara a medida que se van pagando</b>, que es el peor
	 * comportamiento posible para un indicador de costos.
	 *
	 * <p>Excluye {@code BORRADOR} —todavia no es un compromiso— y {@code ANULADO}.
	 */
	@Query("""
			SELECT SUM(e.importeTotal) FROM Egreso e
			 WHERE e.organizationId = :organizationId
			   AND e.consultorioId = :consultorioId
			   AND e.estado IN (com.akine.billing.domain.EstadoEgreso.CONFIRMADO,
			                    com.akine.billing.domain.EstadoEgreso.PAGADO)
			   AND e.registradoEn >= :desde
			   AND e.registradoEn < :hasta
			""")
	BigDecimal sumarConfirmadosEnElReporte(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta);

	/**
	 * {@link #sumarConfirmadosEnElReporte} abierto por dia de la sede (DP-45). Mismo recorte; el dia
	 * sale de {@code registrado_en} con el desfase numerico del tramo.
	 *
	 * @return filas {@code [dia, total]}
	 */
	@Query(value = """
			SELECT CAST((e.registrado_en AT TIME ZONE 'UTC') + CAST(:desfase AS interval) AS date) AS dia,
			       SUM(e.importe_total) AS total
			  FROM egreso e
			 WHERE e.organization_id = :organizationId
			   AND e.consultorio_id = :consultorioId
			   AND e.estado IN ('CONFIRMADO', 'PAGADO')
			   AND e.registrado_en >= :desde
			   AND e.registrado_en < :hasta
			 GROUP BY dia
			""", nativeQuery = true)
	List<Object[]> sumarConfirmadosPorDiaEnElReporte(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta,
			@Param("desfase") String desfase);

	/**
	 * Los totales de egresos de un periodo para la tira de la pantalla de egresos (DP-45), por
	 * moneda, categoria y estado. El periodo es el mismo recorte que la bandeja
	 * ({@link #buscar}): {@code registrado_en} en el semiabierto de instantes del dia de la sede.
	 *
	 * <p>Agrupa por estado para que el servicio arme los totales sin una segunda consulta: los
	 * borradores y los anulados se cuentan aparte, y {@code importe_total - saldo_pendiente} es lo
	 * pagado <b>hoy</b> —un pago anulado devuelve su importe al saldo—.
	 *
	 * @return filas {@code [moneda, categoria, estado, cantidad, importe, saldo]}
	 */
	@Override
	@Query(value = """
			SELECT e.moneda, e.categoria, e.estado, COUNT(*) AS cantidad,
			       SUM(e.importe_total) AS importe, SUM(e.saldo_pendiente) AS saldo
			  FROM egreso e
			 WHERE e.organization_id = :organizationId
			   AND e.consultorio_id = :consultorioId
			   AND e.registrado_en >= :desde
			   AND e.registrado_en < :hasta
			 GROUP BY e.moneda, e.categoria, e.estado
			 ORDER BY e.moneda, e.categoria, e.estado
			""", nativeQuery = true)
	List<Object[]> resumirPorCategoriaYEstado(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta);

	/**
	 * Lo que el centro debe y todavia no pago, <b>hoy</b>.
	 *
	 * <p>No recibe el periodo, por la misma razon que {@code sumarSaldoVigenteEnElReporte} en
	 * obligaciones: {@code saldo_pendiente} es un derivado materializado del estado actual, y
	 * reconstruirlo a una fecha pasada seria una segunda formula de la misma cosa. Va declarado en
	 * el {@code criterioDeFecha} del indicador.
	 */
	@Query("""
			SELECT SUM(e.saldoPendiente) FROM Egreso e
			 WHERE e.organizationId = :organizationId
			   AND e.consultorioId = :consultorioId
			   AND e.estado = com.akine.billing.domain.EstadoEgreso.CONFIRMADO
			""")
	BigDecimal sumarSaldoPendienteEnElReporte(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId);

	/**
	 * Los mismos egresos que {@link #sumarConfirmadosEnElReporte}, abiertos por la oferta a la que se
	 * imputaron (DP-39, rentabilidad por servicio). La fila con oferta {@code NULL} son los egresos
	 * sin imputar. Mismo recorte a proposito: la suma de todas las filas es el indicador
	 * {@code egresos-confirmados} del reporte economico, y el IT lo compara.
	 *
	 * @return filas {@code [oferta_id | null, total]}
	 */
	@Query(value = """
			SELECT e.oferta_id, SUM(e.importe_total) AS total
			  FROM egreso e
			 WHERE e.organization_id = :organizationId
			   AND e.consultorio_id = :consultorioId
			   AND e.estado IN ('CONFIRMADO', 'PAGADO')
			   AND e.registrado_en >= :desde
			   AND e.registrado_en < :hasta
			 GROUP BY e.oferta_id
			""", nativeQuery = true)
	List<Object[]> sumarConfirmadosPorOfertaEnElReporte(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId,
			@Param("desde") Instant desde,
			@Param("hasta") Instant hasta);
}
