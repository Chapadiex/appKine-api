package com.akine.clinical.spi;

/**
 * Region del cuerpo de la que se ocupa un Caso Clinico (D2 del plan de evolucion, V93).
 *
 * <p>Catalogo <b>cerrado</b> a proposito: con texto libre, «rodilla der.», «Rodilla derecha» y
 * «rodilla D» son tres zonas distintas y ni la comparacion de episodios ni el resumen de la
 * persona pueden agruparlas. El lado va aparte, en {@link LadoDelCaso}.
 *
 * <p>Criterio kinesico: segmentos de la columna separados (el tratamiento de una cervicalgia y el
 * de una lumbalgia no se comparan), articulaciones grandes de los miembros, y los segmentos entre
 * articulaciones (brazo, antebrazo, muslo, pierna) para lesiones musculares y fracturas de
 * diafisis. Muñeca y mano van juntas, igual que tobillo y pie: en la practica se evaluan y tratan
 * como una unidad. {@link #HEMICUERPO} cubre los cuadros neurologicos (ACV), {@link #GENERAL} los
 * sistemicos o multiarticulares, y {@link #OTRA} lo que el profesional no encuentre en la lista.
 */
public enum ZonaCorporal {
	CABEZA_ATM,
	CERVICAL,
	DORSAL,
	LUMBAR,
	SACRO_COXIS,
	TORAX,
	ABDOMEN_PELVIS,
	HOMBRO,
	BRAZO,
	CODO,
	ANTEBRAZO,
	MUNECA_MANO,
	CADERA,
	MUSLO,
	RODILLA,
	PIERNA,
	TOBILLO_PIE,
	HEMICUERPO,
	GENERAL,
	OTRA
}
