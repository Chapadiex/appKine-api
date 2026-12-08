package com.akine.billing.domain.port;

import com.akine.billing.domain.MovimientoCaja;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Persistencia del ledger de caja.
 *
 * <p><b>No declara {@code update} ni {@code delete}, y esa ausencia es el diseno.</b> Un historial
 * que se puede editar no es un historial (regla maestra 10). La correccion es compensacion: se
 * asienta otro movimiento de tipo {@code REVERSION_DE_*} con motivo y puntero al original. Mismo
 * contrato que los puertos de {@code turno_evento}, {@code caso_evento} y
 * {@code autorizacion_movimiento}.
 */
public interface MovimientoCajaRepositoryPort {

	MovimientoCaja save(MovimientoCaja movimiento);

	Optional<MovimientoCaja> findByIdInScope(
			long organizationId, long consultorioId, long movimientoId);

	Optional<MovimientoCaja> findByIdempotencyKey(long organizationId, String idempotencyKey);

	/** Si ese movimiento ya fue compensado. Lo respalda el unique; esto existe para explicarlo. */
	boolean existeReversionDe(long organizationId, long movimientoOrigenId);

	/**
	 * El movimiento que asento un hecho de otro agregado — hoy, el pago de un egreso (M22).
	 *
	 * <p>Existe porque <b>es el movimiento el que apunta al pago, no al reves</b>: {@code pago_egreso}
	 * no tiene {@code movimiento_caja_id}, igual que {@code cobro} no tiene {@code jornada_caja_id}.
	 * Para revertir un pago hay que encontrar su movimiento, y este es el camino.
	 *
	 * <p>A lo sumo uno: lo garantiza
	 * {@code uk_movimiento_caja_origen (organization_id, tipo, tipo_origen, referencia_origen, medio)}
	 * mas el hecho de que un pago tiene un solo medio.
	 *
	 * @param tipoOrigen nombre del {@link com.akine.billing.domain.OrigenMovimiento}
	 */
	Optional<MovimientoCaja> findPorOrigen(
			long organizationId, String tipoOrigen, long referenciaOrigen);

	/**
	 * Todos los movimientos que asento un hecho de otro agregado (F-3).
	 *
	 * <p>Existe porque un cobro, a diferencia de un pago de egreso, <b>puede tener varios</b>: uno
	 * por medio. Anularlo exige revertirlos a todos.
	 *
	 * @param tipoOrigen nombre del {@link com.akine.billing.domain.OrigenMovimiento}
	 */
	List<MovimientoCaja> findTodosPorOrigen(
			long organizationId, String tipoOrigen, long referenciaOrigen);

	/**
	 * La operatoria, filtrada (RF-M20-004).
	 *
	 * <p>Por jornada, o por fecha de negocio de la sede — que es lo que permite ver tambien los
	 * movimientos <b>sin jornada</b>, los que no son en efectivo.
	 *
	 * @param jornadaCajaId {@code null} no filtra por jornada
	 * @param fechaNegocio  {@code null} no filtra por dia
	 * @param tipo          {@code null} no filtra por tipo
	 */
	List<MovimientoCaja> buscar(
			long organizationId, long consultorioId, Long jornadaCajaId,
			LocalDate fechaNegocio, String tipo, int limite, int desplazamiento);

	/**
	 * Todo lo que movio plata en la sede en un periodo de fechas de negocio (pantalla Movimientos).
	 *
	 * @param desde    inclusive; {@code null} no acota por abajo
	 * @param hasta    inclusive; {@code null} no acota por arriba
	 * @param tipo     {@code null} no filtra por tipo
	 * @param origenes nombres de {@link com.akine.billing.domain.OrigenMovimiento} separados por
	 *                 coma; {@code null} no filtra por origen
	 */
	List<MovimientoCaja> buscarPorPeriodo(
			long organizationId, long consultorioId, LocalDate desde, LocalDate hasta,
			String tipo, String origenes, int limite, int desplazamiento);

	/**
	 * Totales por medio de pago en un periodo de la sede, con las mismas formulas que
	 * {@link #totalesPorMedio}: cada fila es {@code [medio, total, ingresos, egresos, cantidad]}.
	 */
	/**
	 * Ids de la contraparte de cada movimiento: {@code [movimiento_id, persona_id, financiador_id,
	 * egreso_id, beneficiario_nombre]}; las columnas que no aplican vienen en NULL.
	 */
	List<Object[]> contrapartes(long organizationId, java.util.Collection<Long> ids);

	List<Object[]> totalesPorMedioEnPeriodo(
			long organizationId, long consultorioId, LocalDate desde, LocalDate hasta);

	/**
	 * Totales por medio de pago de una jornada, para la vista operativa.
	 *
	 * <p>Con signo aplicado segun el tipo, porque una reversion resta. Es lo que hace visible que
	 * <b>la caja tuvo 120.000 de los cuales 60.000 por tarjeta</b> — el dato que se perderia si los
	 * medios que no afectan el arqueo no se registraran.
	 *
	 * <p>Desde DP-45 cada fila trae tambien los ingresos y los egresos del medio, <b>netos de sus
	 * reversiones</b> ({@code INGRESO - REVERSION_DE_INGRESO} y {@code EGRESO - REVERSION_DE_EGRESO}),
	 * y la cantidad de movimientos: con eso la vista arma los totales de la jornada sin otra
	 * consulta, y {@code total = ingresos - egresos} por construccion.
	 *
	 * @return filas {@code (medio, total, ingresos, egresos, cantidad)}
	 */
	List<Object[]> totalesPorMedio(long organizationId, long jornadaCajaId);

	/**
	 * Suma del ledger arqueable de una jornada, con signo.
	 *
	 * <p><b>No se usa para operar:</b> el saldo que gobierna es la columna materializada. Existe
	 * para el criterio de aceptacion de la etapa —"el saldo se reconstruye desde los
	 * movimientos"— y para que un test pueda confrontar las dos cifras. Si divergen, la que miente
	 * es la columna.
	 */
	BigDecimal reconstruirSaldoArqueable(long organizationId, long jornadaCajaId);
}
