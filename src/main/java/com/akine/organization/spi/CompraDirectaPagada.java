package com.akine.organization.spi;

import java.util.UUID;

/**
 * Evento: el pago de una compra directa desde la landing se aprobo y hay que crear el centro
 * (28/11/2026, tramo B §3.3). Lo escucha {@code identity}, que hace el alta y la acreditacion por
 * {@link AltaPorCompra}: {@code organization} no puede invitar al duenio sin depender de
 * {@code identity}.
 *
 * <p>Se publica dentro de la transaccion que deja el intento APROBADO, solo en la transicion real
 * (una notificacion repetida no lo vuelve a publicar), y fuera de toda transaccion cuando la
 * consulta publica relanza una compra trabada.
 *
 * @param referencia la referencia publica del intento
 */
public record CompraDirectaPagada(UUID referencia) {
}
