package com.akine.assistant.application;

import java.util.List;
import java.util.Map;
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

	/**
	 * Palabras con las que se nombra cada condicion con codigo: raices sin tildes y en minuscula
	 * ("diabet" cubre diabetes y diabetico). Son las de {@code SINONIMOS_DE_CONDICION} del front
	 * ({@code dictado-de-ficha.ts}).
	 */
	static final Map<String, List<String>> SINONIMOS_DE_CONDICION = Map.of(
			"DIABETES", List.of("diabet"),
			"HIPERTENSION", List.of("hipertens", "presion alta", "presion elevada"),
			"CARDIOPATIA", List.of("cardiopat", "cardiac", "problemas del corazon", "problema del corazon"),
			"MARCAPASOS", List.of("marcapaso"),
			"OSTEOPOROSIS", List.of("osteoporo"),
			"ANTICOAGULADO", List.of("anticoagul", "sintrom"),
			"EMBARAZO", List.of("embaraz"),
			"CANCER", List.of("cancer", "oncolog", "tumor"),
			"EPILEPSIA", List.of("epilep", "convulsion"),
			"RESPIRATORIA", List.of("asma", "epoc", "enfisema", "respirator"));

	/** Raices de cada condicion tipica, por su nombre: las de {@code TIPICAS_POR_PALABRA} del front. */
	static final Map<String, List<String>> RAICES_DE_TIPICAS = Map.of(
			"Artrosis", List.of("artrosis"),
			"Artritis", List.of("artritis"),
			"Hernia de disco", List.of("hernia"),
			"Escoliosis", List.of("escoliosis"),
			"Fibromialgia", List.of("fibromialgia"),
			"Prótesis / implante", List.of("protesis", "implante"),
			"Celiaquía", List.of("celiac", "celiaqu"),
			"Depresión / ansiedad", List.of("depresi", "deprimid", "ansiedad", "ansios"));

	/**
	 * Palabras genericas de tipo o procedimiento que un valor puede traer sin que la frase las diga tal cual
	 * ("operacion de vesicula" para "se opero de la vesicula"): se comparan por raiz y no se exigen.
	 */
	static final List<String> GENERICAS_DEL_VALOR = List.of("oper", "cirug", "interven", "lesion", "antecedent",
			"coloca", "pusie", "puso", "toma", "tomando", "tratam", "tratad", "dosis", "medicac", "medicam",
			"hicie", "realiz", "diagnost", "tuvo", "tuvie", "padec", "sufre", "sufri");

	/**
	 * Otras formas de decir una palabra de un valor: el modelo escribe "tabaquismo" y el paciente dice
	 * "fuma", "fumando" o "fumador". Cada una lista las raices que valen en la frase.
	 */
	static final Map<String, List<String>> EQUIVALENCIAS_DEL_VALOR = Map.of(
			"tabaquismo", List.of("fum", "tabac", "cigarr"),
			"tabaco", List.of("fum", "tabac", "cigarr"),
			"cigarrillos", List.of("fum", "tabac", "cigarr"),
			"alcoholismo", List.of("alcohol", "bebe", "toma", "cerveza", "vino", "trago"),
			"sedentarismo", List.of("sedentar"));

	static boolean esGenerica(String palabra) {
		return GENERICAS_DEL_VALOR.stream().anyMatch(palabra::startsWith);
	}

	static java.util.Optional<List<String>> raicesEquivalentes(String palabra) {
		return java.util.Optional.ofNullable(EQUIVALENCIAS_DEL_VALOR.get(palabra));
	}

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
