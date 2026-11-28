package com.akine.organization.spi;


import java.util.UUID;

/**
 * Evento: un pago de Mercado Pago necesita que la plataforma lo mire (27/11/2026, spec §6.3 y
 * §6.5): quedo {@code A_REVISAR}, fue devuelto, o entro un segundo pago aprobado para un intento
 * que ya tenia el suyo. Lo escucha {@code identity} para avisar por correo: {@code organization}
 * no puede encolar notificaciones sin cerrar un ciclo con {@code notification}.
 *
 * <p>Se publica dentro de la transaccion que guarda el cambio, y solo cuando el cambio ocurre de
 * verdad: una notificacion repetida de Mercado Pago no lo vuelve a publicar.
 *
 * @param organizationId el centro, o {@code null} en una compra directa que todavia no lo creo (tramo B)
 * @param nombreCentro   el nombre del centro (en una compra directa, el que se compro)
 * @param referencia la referencia publica del intento
 * @param motivo     por que hay que mirarlo, en texto legible
 * @param estado     nombre del estado del intento al publicar (en un segundo pago, el que ya tenia)
 */
public record PagoARevisar(Long organizationId, String nombreCentro, UUID referencia, String motivo,
		String estado) {
}
