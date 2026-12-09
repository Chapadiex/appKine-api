package com.akine.assistant.application;

import java.util.List;

/**
 * Como repartiria el modelo un texto dictado entre los campos de la ficha de ingreso. Es una
 * propuesta: nada se escribe en la ficha. Los items del modelo van primero, despues lo negado y al
 * final lo que ninguna cita cubrio.
 */
public record PropuestaDeFicha(List<ItemDeFicha> items) {

	static final PropuestaDeFicha VACIA = new PropuestaDeFicha(List.of());

	public PropuestaDeFicha {
		items = List.copyOf(items);
	}
}
