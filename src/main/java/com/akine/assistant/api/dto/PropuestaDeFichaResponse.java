package com.akine.assistant.api.dto;

import com.akine.assistant.application.PropuestaDeFicha;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * Como repartir el texto dictado entre los campos de la ficha de ingreso. Es una propuesta: no se
 * escribio nada en la ficha.
 */
@Schema(name = "PropuestaDeFichaDictada")
public record PropuestaDeFichaResponse(
		@Schema(description = "Los datos que el dictado cargaria. Primero los del modelo, despues lo negado y al "
				+ "final lo que ninguna cita cubrio", requiredMode = Schema.RequiredMode.REQUIRED)
		List<ItemDeFichaDto> items) {

	public static PropuestaDeFichaResponse de(PropuestaDeFicha p) {
		return new PropuestaDeFichaResponse(p.items().stream().map(ItemDeFichaDto::de).toList());
	}
}
