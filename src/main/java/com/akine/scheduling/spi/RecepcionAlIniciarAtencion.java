package com.akine.scheduling.spi;

import java.math.BigDecimal;
import java.util.List;

/**
 * Lo que la recepcion de un turno hace cuando el profesional inicia su atencion (contrato 0.240.0).
 *
 * <p>Hasta ahora la Sesion arrancaba desde el Turno sin pasar por la recepcion (recableado de
 * DP-10), y la recepcion nunca se enteraba: el paciente atendido seguia "todavia no llego" en la
 * recepcion del dia, o abierto para siempre en la sala. {@code encounter} llama a esto dentro de la
 * transaccion de {@code SesionService.iniciar}; la interfaz vive aca por la misma razon que
 * {@link AtencionProbe}: {@code encounter} ya depende de {@code scheduling}, nunca al reves.
 *
 * <p><b>No autoriza ni bloquea nada.</b> El permiso lo exigio quien inicia ({@code sesion:register})
 * y un prepago sin cobrar no impide atender: viaja como {@link AvisoDeAtencion}.
 */
public interface RecepcionAlIniciarAtencion {

	/** Codigo del aviso: el centro cobra antes de atender y para este turno todavia no se cobro. */
	String FALTA_COBRAR_PREPAGO = CodigoDeAviso.FALTA_COBRAR_PREPAGO.name();

	/** Los codigos de {@link AvisoDeAtencion#codigo()}. */
	enum CodigoDeAviso {
		FALTA_COBRAR_PREPAGO
	}

	/** Los conceptos de {@link AvisoDeAtencion#concepto()}: los mismos del cobro previo. */
	enum ConceptoDeAviso {
		PARTICULAR,
		COSEGURO
	}

	/**
	 * Registra en la recepcion del turno que la persona paso a la atencion:
	 * <ul>
	 *   <li>sin recepcion: la llegada implicita, con la cobertura resuelta como lo haria
	 *       "Validar" en el mostrador, y la recepcion termina en {@code PASO_A_ATENCION};</li>
	 *   <li>con una recepcion abierta: pasa a {@code PASO_A_ATENCION};</li>
	 *   <li>con una recepcion terminada, o un turno que ya no admite llegada: no toca nada.</li>
	 * </ul>
	 * Idempotente: una segunda llamada no registra otra llegada.
	 *
	 * @param actorCuentaId quien inicia la atencion: es el actor de los eventos y de la auditoria
	 * @return los avisos para el profesional; vacio si no hay ninguno
	 */
	List<AvisoDeAtencion> alIniciar(long organizationId, long consultorioId, long turnoId, long actorCuentaId);

	/** Los mismos avisos sin escribir nada: para el inicio idempotente de una atencion ya abierta. */
	List<AvisoDeAtencion> avisos(long organizationId, long consultorioId, long turnoId);

	/**
	 * Algo que el profesional tiene que saber al empezar a atender. No bloquea.
	 *
	 * @param codigo   {@link #FALTA_COBRAR_PREPAGO}
	 * @param mensaje  texto listo para mostrar
	 * @param importe  lo que falta cobrar, si se pudo cotizar; {@code null} si no
	 * @param moneda   la del importe
	 * @param concepto {@code PARTICULAR} o {@code COSEGURO}, si se conoce
	 */
	record AvisoDeAtencion(String codigo, String mensaje, BigDecimal importe, String moneda, String concepto) {
	}
}
