package com.akine.billing.domain.port;

import com.akine.billing.domain.Presentacion;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Persistencia de los lotes reclamados a financiadores.
 *
 * <p>Las dos escrituras que mueven el saldo son <b>UPDATE condicionales</b> y no metodos del
 * agregado: {@code WHERE ... AND saldo >= :importe}. No hay ventana entre leer y escribir porque
 * <b>no se lee</b>, y por eso no pueden deadlockear ni dejar el saldo en negativo aunque un debito
 * y un pago lleguen juntos. Es lo mismo que 07.02 hizo para imputar, 07.03 para el arqueo y 04.05
 * para consumir.
 */
public interface PresentacionRepositoryPort {

	Presentacion save(Presentacion presentacion);

	Optional<Presentacion> findByIdInScope(
			long organizationId, long consultorioId, long presentacionId);

	/**
	 * Toma el lock de fila del lote antes de editar su composicion ({@code SELECT ... FOR UPDATE}).
	 *
	 * <p>Agregar o quitar un item recalcula {@code total_presentado} sumando los items, y esa suma
	 * se escribe por la presentacion cargada en JPA, con su {@code @Version}. Dos administrativos que
	 * agregaban prestaciones <b>distintas</b> al mismo borrador a la vez leian la misma version, y el
	 * segundo en commitear moria en un {@code ObjectOptimisticLockingFailureException} por algo que
	 * no es un conflicto. Con el lock tomado <b>antes</b> de cargar la entidad las dos ediciones se
	 * serializan, la segunda ve el item de la primera —van en {@code READ_COMMITTED}— y las dos
	 * entran con el total correcto. Lo encontro {@code PresentacionItemConcurrenteIT}.
	 *
	 * @return el id si la fila existe en la organizacion; {@code null} si no. El llamador carga la
	 *         entidad despues igual, y el 404 sale por el camino de siempre
	 */
	Long bloquearParaEditar(long organizationId, long presentacionId);

	/**
	 * Las bandejas por estado (RF-M21-001 y siguientes), paginadas.
	 *
	 * @param estado        {@code null} no filtra
	 * @param financiadorId {@code null} no filtra
	 * @param patron        DP-45: {@code LIKE} sobre el numero de factura, o {@code null}
	 * @param numero        DP-45: el numero del lote si el texto es un numero, o {@code null}
	 * @param estadosPorTexto       codigos de estado (separados por coma) cuya etiqueta en
	 *                              pantalla contiene el texto, o {@code null} si no hay texto
	 * @param financiadoresPorTexto ids de financiador (separados por coma) cuyo nombre contiene
	 *                              el texto, o {@code null} si no hay texto
	 */
	List<Presentacion> buscar(
			long organizationId, long consultorioId, String estado, Long financiadorId,
			LocalDate desde, LocalDate hasta, String patron, Integer numero,
			String estadosPorTexto, String financiadoresPorTexto, int limite,
			int desplazamiento);

	/** Si ese numero de factura ya esta tomado por otro lote del mismo financiador. */
	boolean existeFactura(long organizationId, long financiadorId, String facturaNumero);

	/**
	 * La cuenta corriente de un financiador en toda la organizacion: cruza sedes y no pagina.
	 * Sumar en la base, y no recorriendo una pagina de lotes, es lo que evita que los totales
	 * dependan de cuantos lotes haya.
	 */
	TotalesDeCuentaCorriente sumarCuentaCorriente(long organizationId, long financiadorId);

	/**
	 * La cuenta corriente de cada financiador con alguna liquidacion viva, en toda la organizacion:
	 * una fila por obra social, sumada en la base. El resumen de "quien debe" de Presentaciones.
	 */
	List<TotalesPorFinanciador> sumarCuentasPorFinanciador(long organizationId);

	/** Lo retenido o descontado por ese financiador en toda la organizacion (V59). Nunca {@code null}. */
	BigDecimal sumarRetenido(long organizationId, long financiadorId);

	/**
	 * Las liquidaciones presentadas que todavia tienen saldo, de la mas vieja a la mas nueva: lo que
	 * la obra social debe y desde cuando (RQ-LIQ-07). De toda la organizacion, como la cuenta corriente.
	 */
	List<Presentacion> findConSaldoDelFinanciador(long organizationId, long financiadorId);

	/**
	 * Descuenta del saldo por una <b>retencion o descuento</b> (V59). Misma forma y mismas condiciones
	 * que {@link #registrarCobro}, sobre {@code total_retenido}.
	 */
	int registrarRetencion(long organizationId, long presentacionId, BigDecimal importe);

	/**
	 * Descuenta del saldo por un <b>pago</b> recibido (RF-M21-007).
	 *
	 * <p>Suma a {@code total_cobrado} y resta del saldo en la misma sentencia. Solo sobre un lote
	 * {@code PRESENTADA} o {@code FACTURADA}: un borrador no puede cobrar nada y un lote conciliado
	 * ya esta cerrado.
	 *
	 * @return filas afectadas. <b>Cero significa que el estado cambio o que no alcanza el saldo</b>,
	 *         y es un desenlace legitimo que el llamador traduce a 409 despues de releer para
	 *         distinguir cual de las dos fue
	 */
	int registrarCobro(long organizationId, long presentacionId, BigDecimal importe);

	/**
	 * Descuenta del saldo por un <b>debito</b> del financiador (RF-M21-006).
	 *
	 * <p>Misma forma y mismas condiciones que {@link #registrarCobro}, sobre otra columna. Son dos
	 * sentencias y no una con un parametro porque el total que se mueve decide el significado de la
	 * fila, y un solo metodo con un {@code CASE} haria que el llamador tuviera que leer SQL para
	 * saber que esta registrando.
	 */
	int registrarDebito(long organizationId, long presentacionId, BigDecimal importe);
}
