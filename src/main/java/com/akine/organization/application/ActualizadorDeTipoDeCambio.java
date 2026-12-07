package com.akine.organization.application;

import org.springframework.stereotype.Service;

/**
 * Trae el tipo de cambio de internet y lo registra (06/12/2026). Lo usan el boton de la consola de
 * plataforma y el job periodico.
 *
 * <p>Sin transaccion a proposito: la consulta HTTP corre afuera, asi no retiene una conexion del
 * pool mientras espera a la fuente. Solo el registro es transaccional.
 */
@Service
public class ActualizadorDeTipoDeCambio {

	private final FuenteDeTipoDeCambio fuente;
	private final TipoDeCambioService tiposDeCambio;

	public ActualizadorDeTipoDeCambio(FuenteDeTipoDeCambio fuente, TipoDeCambioService tiposDeCambio) {
		this.fuente = fuente;
		this.tiposDeCambio = tiposDeCambio;
	}

	/**
	 * @param actorAccountId la cuenta que lo pidio; {@code null} si es el job
	 * @throws TipoDeCambioNoDisponibleException si la fuente no responde o publica algo invalido
	 */
	public TipoDeCambioService.ActualizacionDeTipoDeCambio actualizar(Long actorAccountId) {
		return tiposDeCambio.registrarCotizacion(fuente.consultar(), actorAccountId);
	}
}
