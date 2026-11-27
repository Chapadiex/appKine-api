package com.akine.organization.domain.port;

import com.akine.organization.domain.DescuentoPorMeses;
import com.akine.organization.domain.Precio;

import java.time.Instant;
import java.util.List;

/** Precios y escalones de descuento. Solo alta y lectura: nunca se edita ni se borra una fila. */
public interface PrecioRepositoryPort {

	/** Por (concepto, codigo), la fila de mayor {@code vigenteDesde <= instante}. */
	List<Precio> preciosVigentes(Instant instante);

	/** Todas las filas del mayor {@code vigenteDesde <= instante}; vacio si no hay ninguna. */
	List<DescuentoPorMeses> escalonesVigentes(Instant instante);

	/** Inserta una tanda completa (cada fila trae su {@code vigenteDesde}), en la transaccion en curso. */
	void insertarTanda(List<Precio> precios, List<DescuentoPorMeses> escalones, long cargadoPor);

	/** Toma el lock de cargas (de transaccion): una sola tanda a la vez. */
	void bloquearCargas();

	/** Si ya hay precios o escalones con ese {@code vigenteDesde}. */
	boolean existeVigenteDesde(Instant vigenteDesde);

	/** Todas las filas de precio, la de {@code vigenteDesde} mas nuevo primero. */
	List<Precio> historialDePrecios();

	/** Todas las filas de escalon, la de {@code vigenteDesde} mas nuevo primero. */
	List<DescuentoPorMeses> historialDeEscalones();
}
