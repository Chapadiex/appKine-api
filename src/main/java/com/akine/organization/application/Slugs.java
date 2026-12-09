package com.akine.organization.application;

import com.akine.organization.domain.exception.OrganizationSlugInvalidException;
import com.akine.platform.spi.tenant.ReglasDeSlug;

import java.text.Normalizer;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * El slug de una organizacion: normalizarlo, validarlo y derivarlo del nombre.
 *
 * <p>El slug es el identificador legible del tenant, unico GLOBAL, y desde el 09/12/2026 es tambien
 * su subdominio ({@code {slug}.BASE_DOMAIN}, docs/diseno/multitenant-subdominios.md §3.1). Por eso
 * no se puede renombrar: cambiarlo rompe enlaces y deja al centro sin su direccion.
 *
 * <p>El formato y los reservados no se definen aca: son {@link ReglasDeSlug}, que comparte con
 * {@code platform} (quien lee el {@code Host}). Esta clase los aplica a los dos caminos de alta:
 * el slug que manda alguien —se normaliza y, si no cumple, se rechaza— y el que se deriva del nombre
 * —se busca uno que cumpla—.
 *
 * <p>La unicidad se resuelve con un sufijo numerico y NO termina aca: el chequeo de disponibilidad y
 * el INSERT tienen una ventana entre medio, y quien la cierra de verdad es
 * {@code uk_organization_slug}. Este metodo evita el 409 evitable, no reemplaza la restriccion.
 */
final class Slugs {

	/** Tope de intentos con sufijo antes de rendirse y dejar que decida la restriccion. */
	private static final int MAX_INTENTOS = 50;

	/** Base de un nombre que no deja ningun caracter latino utilizable. */
	private static final String BASE_POR_DEFECTO = "centro";

	private Slugs() {
		// Utilidad sin estado.
	}

	/**
	 * Convierte un nombre en un slug valido, no reservado y libre.
	 *
	 * <p>Un candidato que no cumple el formato (menos de 3 caracteres) o que es reservado se trata
	 * igual que uno ocupado: se prueba con {@code -2}, {@code -3}... Asi "Demo" da {@code demo-2} y
	 * "Kx" da {@code kx-2}, sin inventar texto que nadie escribio.
	 *
	 * @param nombre  nombre de la organizacion
	 * @param ocupado dice si un slug candidato ya esta tomado
	 * @param reglas  formato y reservados vigentes
	 * @return un slug de 3 a 30 caracteres que cumple las reglas
	 */
	static String derivar(String nombre, Predicate<String> ocupado, ReglasDeSlug reglas) {
		String base = recortar(normalizar(nombre), ReglasDeSlug.LARGO_MAXIMO);
		if (base.isEmpty()) {
			base = BASE_POR_DEFECTO;
		}
		if (reglas.esValido(base) && !ocupado.test(base)) {
			return base;
		}
		for (int sufijo = 2; sufijo < MAX_INTENTOS; sufijo++) {
			String candidato = conSufijo(base, sufijo);
			if (reglas.esValido(candidato) && !ocupado.test(candidato)) {
				return candidato;
			}
		}
		// Se agotaron los intentos legibles: se devuelve el ultimo y la restriccion unica
		// decide. Preferimos un 409 explicito antes que un slug ilegible generado al azar.
		return conSufijo(base, MAX_INTENTOS);
	}

	/** Igual, con los reservados de la lista base. */
	static String derivar(String nombre, Predicate<String> ocupado) {
		return derivar(nombre, ocupado, new ReglasDeSlug());
	}

	/**
	 * Normaliza un slug provisto por el llamador y exige que cumpla las reglas.
	 *
	 * <p>Normalizar (minusculas, sin acentos, separadores a guion) es lo que el alta ya hacia: un
	 * cliente que manda "Kinesiologia Nuñez" sigue obteniendo {@code kinesiologia-nunez}. Lo que
	 * cambia es que el resultado se valida en vez de recortarse: quien eligio un slug quiere ESE, y
	 * recortarselo en silencio le daria un subdominio que no pidio.
	 *
	 * @throws OrganizationSlugInvalidException si no cumple el formato o es reservado (400)
	 */
	static String exigirValido(String valor, ReglasDeSlug reglas) {
		String normalizado = normalizar(valor);
		ReglasDeSlug.Evaluacion evaluacion = reglas.evaluar(normalizado);
		if (evaluacion != ReglasDeSlug.Evaluacion.VALIDO) {
			throw new OrganizationSlugInvalidException(normalizado, evaluacion);
		}
		return normalizado;
	}

	/**
	 * Normaliza un texto a la forma de un slug: sin acentos, minusculas, solo {@code a-z0-9} con un
	 * guion entre palabras y ninguno en los bordes. Puede devolver vacio; no recorta.
	 *
	 * <p>Los acentos se descomponen y se descartan en lugar de traducirse: "Kinesiologia Nunez" y
	 * "Kinesiologia Nuñez" tienen que producir slugs distintos solo si los nombres son distintos, no
	 * por como se tipeo la enie.
	 */
	static String normalizar(String valor) {
		if (valor == null) {
			return "";
		}
		String sinAcentos = Normalizer.normalize(valor, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
		return sinAcentos.toLowerCase(Locale.ROOT)
				.replaceAll("[^a-z0-9]+", "-")
				.replaceAll("(^-+)|(-+$)", "");
	}

	/** Recorta sin dejar un guion colgando al final. */
	private static String recortar(String valor, int largo) {
		String recortado = valor.length() > largo ? valor.substring(0, largo) : valor;
		return recortado.replaceAll("-+$", "");
	}

	private static String conSufijo(String base, int sufijo) {
		String cola = "-" + sufijo;
		return recortar(base, ReglasDeSlug.LARGO_MAXIMO - cola.length()) + cola;
	}
}
