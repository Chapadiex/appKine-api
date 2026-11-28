package com.akine.platform.spi.identity;

/**
 * La cuenta del sistema (28/11/2026, compra directa, tramo B §9.1): firma lo que hace AKINE solo,
 * sin una persona detras —el alta de un centro comprado desde la landing, la invitacion a su duenio
 * y el cobro—. La siembra {@code V55} sin credencial y DESACTIVADA: no puede iniciar sesion.
 *
 * <p>Vive en {@code platform.spi} para que {@code organization} la use sin importar a
 * {@code identity}, que la implementa porque es la duenia de {@code cuenta}.
 */
public interface CuentaDelSistema {

	String EMAIL = "sistema@akine.interno";

	/**
	 * El id de la cuenta.
	 *
	 * @throws IllegalStateException si la migracion que la siembra no corrio
	 */
	long accountId();
}
