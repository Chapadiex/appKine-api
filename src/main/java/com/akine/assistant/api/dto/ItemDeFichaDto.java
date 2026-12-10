package com.akine.assistant.api.dto;

import com.akine.assistant.application.CampoDeFicha;
import com.akine.assistant.application.ItemDeFicha;
import com.akine.assistant.application.OrigenDeItemDeFicha;
import io.swagger.v3.oas.annotations.media.Schema;

/** Un dato que el dictado cargaria en la ficha, con la cita del dictado de donde sale. */
@Schema(name = "ItemDeFichaDictada")
public record ItemDeFichaDto(
		@Schema(description = "Campo de la ficha al que va el dato", requiredMode = Schema.RequiredMode.REQUIRED)
		CampoDeFicha campo,
		@Schema(description = "Clase de antecedente; solo con `campo = ANTECEDENTE`",
				allowableValues = {"MEDICO", "QUIRURGICO", "ALERGIA", "MEDICACION", "FAMILIAR", "HABITO", "OTRO"})
		String tipo,
		@Schema(description = "El dato: descripcion o texto; peso en kg o altura en cm como numero; codigo de la "
				+ "condicion (`DIABETES`, `Artrosis`...); o nivel de actividad (`SEDENTARIO`, `OCASIONAL`, "
				+ "`REGULAR`, `DEPORTISTA`)", requiredMode = Schema.RequiredMode.REQUIRED, example = "penicilina")
		String valor,
		@Schema(description = "Anio del antecedente, entre 1900 y el actual", example = "2019") Integer anio,
		@Schema(description = "Zona del cuerpo del antecedente", maxLength = 120, example = "rodilla") String zona,
		@Schema(description = "Las palabras del dictado de donde sale el dato", example = "alérgico a la penicilina")
		String cita,
		@Schema(description = "`MODELO`: lo propuso el modelo y paso el control. `SIN_UBICAR`: frase dictada que "
				+ "ninguna cita cubrio, va a observaciones. `NEGADO`: dato que el paciente nego; en `OBSERVACION` "
				+ "(\"sin alergias conocidas\") va a observaciones y no se carga como dato, y en `CONDICION` "
				+ "(\"no es hipertenso\", con el codigo en `valor`) la condicion se saca de la ficha",
				requiredMode = Schema.RequiredMode.REQUIRED)
		OrigenDeItemDeFicha origen,
		@Schema(description = "Cuantas veces por semana hace la actividad, como se dijo (\"tres veces por semana\" es 3, "
				+ "\"todos los dias\" es 7); solo con `campo = DETALLE_ACTIVIDAD` y solo si la cita dice la frecuencia",
				minimum = "1", maximum = "7", example = "3")
		Integer vecesPorSemana) {

	public static ItemDeFichaDto de(ItemDeFicha i) {
		return new ItemDeFichaDto(i.campo(), i.tipo(), i.valor(), i.anio(), i.zona(), i.cita(), i.origen(),
				i.vecesPorSemana());
	}
}
