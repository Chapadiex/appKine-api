package com.akine.assistant.application;

import com.akine.assistant.domain.exception.AsistenteSinServicioException;
import com.akine.assistant.domain.exception.AsistenteSinServicioException.Motivo;
import com.akine.platform.spi.modelo.agente.PedidoAlAgente;
import com.akine.platform.spi.modelo.agente.ProveedorDeAgente;
import com.akine.platform.spi.modelo.agente.TurnoDelAgente;

import java.time.Duration;
import java.util.function.Supplier;

/**
 * El proveedor del agente de una consulta: Claude con la clave del centro. Sin respaldo: si no responde
 * (clave revocada, sin credito, cupo, caida, plazo vencido: todos llegan como
 * {@link com.akine.platform.spi.modelo.ModeloNoDisponibleException}), la consulta termina en
 * {@link AsistenteSinServicioException} (503 {@code asistente-sin-servicio}); no hay otro modelo al que pasar
 * (docs/diseno/AKINE-ia-con-key-propia.md).
 *
 * @param principal {@code null} si no hay proveedor: toda consulta termina en sin servicio
 */
public record ProveedoresDelAgente(ProveedorDeAgente principal) {

	public Conversacion conversacion() {
		return new Conversacion();
	}

	/** El proveedor elegido para una consulta; no es thread-safe ni se comparte entre consultas. */
	public final class Conversacion {

		private Conversacion() {
		}

		/** Con un plazo fijo: igual que {@link #responder(PedidoAlAgente, Supplier)}. */
		public TurnoDelAgente responder(PedidoAlAgente pedido) {
			return responder(pedido, pedido::plazo);
		}

		/**
		 * @param restante lo que queda del tope total de la consulta
		 * @throws AsistenteSinServicioException si el proveedor no responde (503)
		 */
		public TurnoDelAgente responder(PedidoAlAgente pedido, Supplier<Duration> restante) {
			if (principal == null) {
				throw new AsistenteSinServicioException(Motivo.SIN_CREDENCIAL);
			}
			try {
				return principal.responder(conPlazo(pedido, restante.get()));
			}
			catch (com.akine.platform.spi.modelo.ModeloNoDisponibleException e) {
				throw new AsistenteSinServicioException(Motivo.CLAUDE_NO_RESPONDE, e);
			}
		}

		private static PedidoAlAgente conPlazo(PedidoAlAgente pedido, Duration plazo) {
			return new PedidoAlAgente(pedido.system(), pedido.herramientas(), pedido.mensajes(), plazo);
		}

		/** El nombre del proveedor que responde la consulta, para la auditoria. */
		public String nombre() {
			return principal == null ? "ninguno" : principal.nombre();
		}
	}
}
