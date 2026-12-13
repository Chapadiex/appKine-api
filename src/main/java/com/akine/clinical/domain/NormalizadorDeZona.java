package com.akine.clinical.domain;

import com.akine.clinical.spi.LadoDelCaso;
import com.akine.clinical.spi.ZonaCorporal;

import java.text.Normalizer;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Lleva el texto libre de {@code sesion.dolor_zona} («rodilla derecha», «columna lumbar») a una
 * {@link ZonaCorporal} y un {@link LadoDelCaso} (D2, V93).
 *
 * <p><b>Es el espejo de la migracion V93</b>: las mismas reglas, en el mismo orden, escritas en SQL
 * para el backfill. Existe en Java para poder probar cada valor real de la base de demo con un
 * test unitario, y para lo que venga despues (sugerir la zona al abrir un caso). Si se toca una
 * regla aca, la migracion ya aplicada no cambia: lo que cambia es lo que se sugiere de ahora en
 * mas.
 *
 * <p>Las reglas trabajan sobre palabras enteras del texto en minusculas y sin tildes: «pie» no
 * puede encontrarse adentro de «pierna», ni «brazo» adentro de «antebrazo». Gana la primera regla
 * que coincide. Lo que no coincide con ninguna queda sin zona: el profesional la elige al editar el
 * caso, y es mejor un «Sin zona» honesto que una zona inventada.
 */
public final class NormalizadorDeZona {

	private static final Set<ZonaCorporal> AXIALES = EnumSet.of(
			ZonaCorporal.CERVICAL, ZonaCorporal.DORSAL, ZonaCorporal.LUMBAR,
			ZonaCorporal.SACRO_COXIS, ZonaCorporal.TORAX, ZonaCorporal.ABDOMEN_PELVIS,
			ZonaCorporal.GENERAL);

	private static final List<Regla> REGLAS = List.of(
			new Regla(ZonaCorporal.CABEZA_ATM, "atm|cabeza|craneo|mandibula|temporomandibular"),
			new Regla(ZonaCorporal.CERVICAL, "cervical|cervicales|cervicalgia|cuello"),
			new Regla(ZonaCorporal.DORSAL, "dorsal|dorsales|dorsalgia|toracica"),
			new Regla(ZonaCorporal.LUMBAR, "lumbar|lumbares|lumbalgia|lumbosacra"),
			new Regla(ZonaCorporal.SACRO_COXIS, "sacro|sacra|sacroiliaca|coxis|coccix"),
			new Regla(ZonaCorporal.HEMICUERPO, "hemicuerpo|hemiplejia|hemiparesia"),
			new Regla(ZonaCorporal.HOMBRO, "hombro|hombros|escapula|clavicula"),
			new Regla(ZonaCorporal.CODO, "codo|codos"),
			new Regla(ZonaCorporal.ANTEBRAZO, "antebrazo|antebrazos"),
			new Regla(ZonaCorporal.MUNECA_MANO, "muneca|munecas|mano|manos"),
			new Regla(ZonaCorporal.BRAZO, "brazo|brazos|humero"),
			new Regla(ZonaCorporal.CADERA, "cadera|caderas|ingle|inguinal"),
			new Regla(ZonaCorporal.MUSLO, "muslo|muslos|cuadriceps|isquiotibiales"),
			new Regla(ZonaCorporal.RODILLA, "rodilla|rodillas|rotula"),
			new Regla(ZonaCorporal.PIERNA, "pierna|piernas|pantorrilla|gemelos"),
			new Regla(ZonaCorporal.TOBILLO_PIE, "tobillo|tobillos|pie|pies|talon|hallux"),
			new Regla(ZonaCorporal.TORAX, "torax|costal|costilla|costillas|esternon"),
			new Regla(ZonaCorporal.ABDOMEN_PELVIS, "abdomen|abdominal|pelvis|pelvica|pelvico|perine"),
			new Regla(ZonaCorporal.GENERAL, "general|generalizado|generalizada|global"));

	private static final Pattern BILATERAL = palabras("ambos|ambas|bilateral");
	private static final Pattern DERECHA = palabras("derecho|derecha|dcho|dcha");
	private static final Pattern IZQUIERDA = palabras("izquierdo|izquierda|izq|izdo|izda");
	private static final Pattern MARCAS = Pattern.compile("\\p{M}+");

	private NormalizadorDeZona() {
	}

	/**
	 * @param texto              lo que se escribio en la sesion; {@code null} o vacio no da zona
	 * @param ladoDeLaSesion     {@code sesion.dolor_lateralidad} como texto, o {@code null}. Se
	 *                           usa solo si el texto no nombra un lado
	 */
	public static Optional<ZonaYLado> normalizar(String texto, String ladoDeLaSesion) {
		if (texto == null || texto.isBlank()) {
			return Optional.empty();
		}
		String limpio = limpiar(texto);
		ZonaCorporal zona = REGLAS.stream()
				.filter(regla -> regla.patron().matcher(limpio).find())
				.map(Regla::zona)
				.findFirst()
				.orElse(null);
		if (zona == null) {
			return Optional.empty();
		}
		return Optional.of(new ZonaYLado(zona, lado(limpio, ladoDeLaSesion, zona)));
	}

	private static LadoDelCaso lado(String limpio, String ladoDeLaSesion, ZonaCorporal zona) {
		boolean derecha = DERECHA.matcher(limpio).find();
		boolean izquierda = IZQUIERDA.matcher(limpio).find();
		if (BILATERAL.matcher(limpio).find() || (derecha && izquierda)) {
			return LadoDelCaso.BILATERAL;
		}
		if (derecha) {
			return LadoDelCaso.DERECHA;
		}
		if (izquierda) {
			return LadoDelCaso.IZQUIERDA;
		}
		if (ladoDeLaSesion != null) {
			for (LadoDelCaso candidato : LadoDelCaso.values()) {
				if (candidato.name().equalsIgnoreCase(ladoDeLaSesion.strip())) {
					return candidato;
				}
			}
		}
		return AXIALES.contains(zona) ? LadoDelCaso.NO_APLICA : null;
	}

	private static String limpiar(String texto) {
		String sinTildes = MARCAS.matcher(Normalizer.normalize(texto, Normalizer.Form.NFD))
				.replaceAll("");
		return sinTildes.toLowerCase(Locale.ROOT);
	}

	private static Pattern palabras(String alternativas) {
		return Pattern.compile("\\b(" + alternativas + ")\\b");
	}

	/** La zona y el lado que salen del texto. El lado puede faltar en una zona de miembro. */
	public record ZonaYLado(ZonaCorporal zona, LadoDelCaso lado) {
	}

	private record Regla(ZonaCorporal zona, Pattern patron) {

		Regla(ZonaCorporal zona, String alternativas) {
			this(zona, palabras(alternativas));
		}
	}
}
