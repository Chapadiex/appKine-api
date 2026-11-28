package com.akine.organization.domain.port;

import com.akine.organization.domain.DescuentoPorMeses;
import com.akine.organization.domain.Precio;
import com.akine.organization.domain.TipoDeCambio;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Precios, escalones de descuento y tipo de cambio. Solo alta y lectura: nunca se edita ni se borra
 * una fila.
 */
public interface PrecioRepositoryPort {

	/** Por (concepto, codigo, servicios), la fila de mayor {@code vigenteDesde <= instante}. */
	List<Precio> preciosVigentes(Instant instante);

	/** Todas las filas del mayor {@code vigenteDesde <= instante}; vacio si no hay ninguna. */
	List<DescuentoPorMeses> escalonesVigentes(Instant instante);

	/** Inserta una tanda completa (cada fila trae su {@code vigenteDesde}), en la transaccion en curso. */
	void insertarTanda(List<Precio> precios, List<DescuentoPorMeses> escalones, long cargadoPor);

	/** Toma el lock de cargas de precios (de transaccion): una sola tanda a la vez. */
	void bloquearCargas();

	/** Si ya hay precios o escalones con ese {@code vigenteDesde}. */
	boolean existeVigenteDesde(Instant vigenteDesde);

	/** Todas las filas de precio, la de {@code vigenteDesde} mas nuevo primero. */
	List<Precio> historialDePrecios();

	/** Todas las filas de escalon, la de {@code vigenteDesde} mas nuevo primero. */
	List<DescuentoPorMeses> historialDeEscalones();

	/** El tipo de cambio de mayor {@code vigenteDesde <= instante}, si hay. */
	Optional<TipoDeCambio> tipoDeCambioVigente(Instant instante);

	/** Inserta un tipo de cambio, en la transaccion en curso. */
	void insertarTipoDeCambio(TipoDeCambio tipoDeCambio, long cargadoPor);

	/** Toma el lock de cargas de tipo de cambio (de transaccion): una sola carga a la vez. */
	void bloquearCargasDeTipoDeCambio();

	/** Si ya hay un tipo de cambio con ese {@code vigenteDesde}. */
	boolean existeTipoDeCambioDesde(Instant vigenteDesde);

	/** Todos los tipos de cambio, el de {@code vigenteDesde} mas nuevo primero. */
	List<TipoDeCambio> historialDeTiposDeCambio();
}
