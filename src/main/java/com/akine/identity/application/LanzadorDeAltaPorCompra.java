package com.akine.identity.application;

/**
 * Donde corre el alta de un centro comprado (tramo B §9.10): fuera del hilo del aviso de Mercado
 * Pago, para no retener su conexion ni hacerlo esperar. La implementacion real es un ejecutor
 * acotado ({@code identity.infrastructure.EjecutorDeAltaPorCompra}); los tests ponen uno propio.
 */
public interface LanzadorDeAltaPorCompra {

	/** Encola el alta. Si no hay lugar, la descarta con un log: la consulta publica y la bandeja la relanzan. */
	void lanzar(Runnable alta);
}
