package com.akine.identity.application;

import com.akine.organization.spi.AltaPorCompra;
import com.akine.organization.spi.AltaPorCompra.Decision;
import com.akine.organization.spi.AltaPorCompra.Preparacion;
import com.akine.organization.spi.CompraDirectaPagada;
import com.akine.organization.spi.ReintentoDeAltaPorCompra;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.UUID;

/**
 * Alta de un centro comprado desde la landing (28/11/2026, tramo B §3.3, §9.2 y §9.10).
 *
 * <p>Vive en {@code identity} por lo mismo que {@link AltaDeCentroPlataformaService}: crear el
 * centro e invitar al duenio toca los dos modulos, y {@code organization} no puede importar
 * {@code identity}. Siempre invitacion, tenga o no cuenta el correo (§9.2): la membership nace al
 * aceptar, y un correo mal tipeado en un formulario publico no le da un centro a otro.
 *
 * <h2>Transacciones</h2>
 *
 * <p>Este bean <b>no es transaccional</b>. Escucha despues del commit del pago y lanza el alta en un
 * ejecutor acotado ({@link LanzadorDeAltaPorCompra}) para no retener la conexion del aviso de
 * Mercado Pago. El alta es {@link UnidadDeAltaPorCompra#crearYAcreditar}, una transaccion
 * REQUIRES_NEW por proxy; si falla, el catch queda <b>afuera</b> de ella y la compra se marca
 * A_REVISAR en otra transaccion ({@link AltaPorCompra#marcarARevisar}), que nunca pisa una compra
 * LISTA. Asi no hay {@code UnexpectedRollbackException} posible: nada atrapa una excepcion dentro
 * de una transaccion que siga viva.
 *
 * <p>{@code fallbackExecution}: la consulta publica relanza una compra trabada publicando el evento
 * fuera de toda transaccion, y tiene que llegar igual.
 */
@Service
public class AltaPorCompraDirecta implements ReintentoDeAltaPorCompra {

	private static final Logger log = LoggerFactory.getLogger(AltaPorCompraDirecta.class);

	private final UnidadDeAltaPorCompra unidad;
	private final AltaPorCompra altaPorCompra;
	private final LanzadorDeAltaPorCompra lanzador;

	public AltaPorCompraDirecta(UnidadDeAltaPorCompra unidad, AltaPorCompra altaPorCompra,
			LanzadorDeAltaPorCompra lanzador) {
		this.unidad = unidad;
		this.altaPorCompra = altaPorCompra;
		this.lanzador = lanzador;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
	public void alPagarse(CompraDirectaPagada evento) {
		lanzador.lanzar(() -> {
			try {
				ejecutar(evento.referencia());
			} catch (RuntimeException falla) {
				// Ni siquiera se pudo marcar A_REVISAR: queda PROVISIONANDO y la relanzan la
				// consulta publica o la bandeja.
				log.error("Alta por compra directa sin terminar ni marcar: intento={} motivo={}",
						evento.referencia(), falla.toString());
			}
		});
	}

	/** Reintento de la plataforma desde la bandeja: en el acto, por el mismo camino. */
	@Override
	public void reintentar(UUID referencia) {
		ejecutar(referencia);
	}

	/**
	 * Corre el alta y, si no termina, deja la compra A_REVISAR.
	 *
	 * @return la decision del alta; {@code NO_APTA} tambien cuando fallo
	 */
	Decision ejecutar(UUID referencia) {
		Preparacion resultado;
		try {
			resultado = unidad.crearYAcreditar(referencia);
		} catch (RuntimeException falla) {
			// Fuera de la transaccion del alta, que ya se deshizo entera.
			log.warn("El alta por compra directa fallo: intento={} motivo={}", referencia, falla.toString());
			altaPorCompra.marcarARevisar(referencia, "No se pudo crear el centro: " + motivoDe(falla));
			return Decision.NO_APTA;
		}
		if (resultado.decision() == Decision.NO_APTA) {
			altaPorCompra.marcarARevisar(referencia, resultado.motivo());
		}
		return resultado.decision();
	}

	private static String motivoDe(RuntimeException falla) {
		String mensaje = falla.getMessage();
		return mensaje == null || mensaje.isBlank() ? falla.getClass().getSimpleName() : mensaje;
	}
}
