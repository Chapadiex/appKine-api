package com.akine.organization.spi;

import java.util.Set;
import java.util.UUID;

/**
 * Lado {@code organization} del alta de un centro comprado desde la landing (28/11/2026, tramo B
 * §3.3 y §9.10). Lo usa {@code identity}, que es quien puede crear el centro e invitar al duenio:
 *
 * <ol>
 *   <li>{@link #preparar} toma el intento con {@code SELECT ... FOR UPDATE} en la transaccion de quien
 *       llama y dice si corresponde el alta;</li>
 *   <li>quien llama provisiona el centro con {@link AltaDeCentro} e invita al duenio;</li>
 *   <li>{@link #acreditar}, en la misma transaccion, registra el cobro y deja la compra LISTA.</li>
 * </ol>
 *
 * <p>Si algo falla, {@link #marcarARevisar} escribe en su propia transaccion.
 */
public interface AltaPorCompra {

	/**
	 * Lo que se sabe antes de crear nada, con el intento tomado.
	 *
	 * @param decision      {@link Decision#APTA}: hay que crear el centro con los datos de abajo;
	 *                      {@link Decision#LISTA}: ya se hizo (no-op); {@link Decision#NO_APTA}: el pago
	 *                      ya no lo permite y {@code motivo} dice por que
	 * @param emailDuenio   el correo del comprador, al que se invita
	 * @param organizationId el centro ya creado, solo en {@link Decision#LISTA}
	 */
	record Preparacion(Decision decision, String motivo, Long organizationId, String nombreCentro,
			String zonaHoraria, String planCode, Set<Servicio> servicios, Set<Adicional> adicionales,
			String emailDuenio) {

		public static Preparacion lista(long organizationId) {
			return new Preparacion(Decision.LISTA, null, organizationId, null, null, null, Set.of(), Set.of(), null);
		}

		public static Preparacion noApta(String motivo) {
			return new Preparacion(Decision.NO_APTA, motivo, null, null, null, null, Set.of(), Set.of(), null);
		}
	}

	enum Decision {
		APTA,
		LISTA,
		NO_APTA
	}

	/**
	 * Toma el intento {@code FOR UPDATE}; corre en la transaccion de quien llama, que tiene que
	 * ser {@code READ_COMMITTED}.
	 *
	 * @throws CompraNoReintentableException si la referencia no es de una compra directa
	 */
	Preparacion preparar(UUID referencia);

	/**
	 * Registra el cobro de la compra en el centro recien creado (la suscripcion queda ACTIVA con
	 * {@code pagado_hasta} = ahora + meses), fija centro y suscripcion del intento y deja la compra
	 * LISTA. En la transaccion de quien llama, despues de {@link #preparar}.
	 */
	void acreditar(UUID referencia, long organizationId);

	/**
	 * La compra y su intento quedan A_REVISAR con el motivo, y se avisa a la plataforma. En su propia
	 * transaccion; nunca pisa una compra LISTA o CERRADA ni un intento ya acreditado o devuelto.
	 */
	void marcarARevisar(UUID referencia, String motivo);

	/**
	 * Para el reintento de la plataforma: la referencia existe, es una compra directa sin cerrar y
	 * tiene un pago aprobado.
	 *
	 * @throws CompraNoReintentableException si no lo admite (409)
	 * @throws RuntimeException              404 si no existe el intento
	 */
	void exigirReintentable(UUID referencia);

}
