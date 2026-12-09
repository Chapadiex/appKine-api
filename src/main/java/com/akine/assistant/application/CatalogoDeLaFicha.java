package com.akine.assistant.application;

import java.util.List;
import java.util.Set;

/**
 * Lo que la ficha de ingreso fija y el control de {@link ControlDeLaFicha} comprueba. {@code assistant}
 * no puede importar {@code clinical} (ArchUnit: los modulos se alcanzan por su {@code spi}), asi que
 * las listas y los limites se copian aca y un test ({@code CatalogoDeLaFichaTest}) falla si se
 * apartan de {@code TipoAntecedente}, {@code ActividadFisica}, {@code EnfermedadDeIngreso} o de las
 * validaciones de {@code FichaDeIngresoRequest}.
 */
final class CatalogoDeLaFicha {

	/** Tipos de antecedente: los de {@code com.akine.clinical.domain.TipoAntecedente}. */
	static final List<String> TIPOS_DE_ANTECEDENTE =
			List.of("MEDICO", "QUIRURGICO", "ALERGIA", "MEDICACION", "FAMILIAR", "HABITO", "OTRO");

	/** Niveles de actividad: los de {@code com.akine.clinical.domain.ActividadFisica}. */
	static final List<String> ACTIVIDADES = List.of("SEDENTARIO", "OCASIONAL", "REGULAR", "DEPORTISTA");

	/**
	 * Codigos de {@code ENFERMEDADES_DE_INGRESO} del front ({@code ficha-de-ingreso.ts}); son los de
	 * {@code com.akine.clinical.domain.EnfermedadDeIngreso}.
	 */
	static final List<String> CONDICIONES_CON_CODIGO = List.of("DIABETES", "HIPERTENSION", "CARDIOPATIA",
			"MARCAPASOS", "OSTEOPOROSIS", "ANTICOAGULADO", "EMBARAZO", "CANCER", "EPILEPSIA", "RESPIRATORIA");

	/** Nombres de {@code TIPICAS_POR_PALABRA} del front ({@code dictado-de-ficha.ts}): condiciones sin codigo. */
	static final List<String> CONDICIONES_TIPICAS = List.of("Artrosis", "Artritis", "Hernia de disco",
			"Escoliosis", "Fibromialgia", "Prótesis / implante", "Celiaquía", "Depresión / ansiedad");

	/** Peso en kg, de 1 a 400, un decimal ({@code FichaDeIngresoRequest.pesoKg}). */
	static final int PESO_MIN = 1;
	static final int PESO_MAX = 400;
	/** Altura en cm, de 30 a 250, un decimal ({@code FichaDeIngresoRequest.alturaCm}). */
	static final int ALTURA_MIN = 30;
	static final int ALTURA_MAX = 250;
	/** Un solo decimal, para el peso y la altura. */
	static final int DECIMALES_MAX = 1;
	/** Detalle de la actividad ({@code FichaDeIngresoRequest.detalle}). */
	static final int DETALLE_MAX = 120;
	/** Primer anio que acepta un antecedente. */
	static final int ANIO_MIN = 1900;

	static final Set<String> TIPOS = Set.copyOf(TIPOS_DE_ANTECEDENTE);
	static final Set<String> NIVELES = Set.copyOf(ACTIVIDADES);

	private CatalogoDeLaFicha() {
	}
}
