package com.akine.platform.infrastructure.tenant;

import java.net.URI;
import java.util.Locale;
import java.util.Optional;

import com.akine.platform.spi.tenant.ReglasDeSlug;
import com.akine.platform.spi.tenant.TipoDeHost;

/**
 * Lee un host y dice si es la raiz, el subdominio de un tenant o ninguno de los dos
 * (docs/diseno/multitenant-subdominios.md §3.4). No consulta la base: que el slug exista lo decide
 * {@link ResolutorDeHost}.
 *
 * <p>La regla es la del documento de contexto ({@code extractSlug}): host en minusculas y sin
 * puerto, que <b>termine</b> en {@code .BASE_DOMAIN} —nunca "la primera parte del host"—, y un solo
 * nivel de subdominio. Un subdominio reservado o con formato invalido no es un tenant.
 */
final class ClasificadorDeHost {

	/** Resultado: tipo y, si es tenant, el slug. */
	record Clasificacion(TipoDeHost tipo, String slug) {

		static Clasificacion raiz() {
			return new Clasificacion(TipoDeHost.RAIZ, null);
		}

		static Clasificacion desconocido() {
			return new Clasificacion(TipoDeHost.DESCONOCIDO, null);
		}
	}

	private final String dominioBase;
	private final String sufijo;
	private final ReglasDeSlug reglas;

	ClasificadorDeHost(String dominioBase, ReglasDeSlug reglas) {
		this.dominioBase = dominioBase.strip().toLowerCase(Locale.ROOT);
		this.sufijo = "." + this.dominioBase;
		this.reglas = reglas;
	}

	String dominioBase() {
		return dominioBase;
	}

	/**
	 * El subdominio de un nivel debajo del dominio base, o vacio.
	 *
	 * @param host valor de {@code Host}: puede traer puerto y punto final
	 */
	Optional<String> extraerSlug(String host) {
		String nombre = sinPuerto(host);
		if (nombre == null || !nombre.endsWith(sufijo)) {
			return Optional.empty();
		}
		String sub = nombre.substring(0, nombre.length() - sufijo.length());
		if (sub.isEmpty() || sub.contains(".")) {
			return Optional.empty();
		}
		return Optional.of(sub);
	}

	Clasificacion clasificar(String host) {
		String nombre = sinPuerto(host);
		if (nombre == null) {
			return Clasificacion.desconocido();
		}
		if (nombre.equals(dominioBase)) {
			return Clasificacion.raiz();
		}
		return extraerSlug(nombre)
				.filter(reglas::esValido)
				.map(slug -> new Clasificacion(TipoDeHost.TENANT, slug))
				.orElseGet(Clasificacion::desconocido);
	}

	/**
	 * Si un origen (en forma canonica: esquema, host y puerto) es la raiz o un subdominio de tenant
	 * con formato valido. Para CORS y para la validacion de {@code Origin} del refresh.
	 *
	 * <p>Solo {@code https}, salvo con el dominio base {@code localhost} (desarrollo). No consulta la
	 * base: todo subdominio del dominio llega a esta misma aplicacion, asi que un origen con un slug
	 * que no existe no tiene paginas que puedan llamar a la API.
	 */
	boolean esOrigenPermitido(String origen) {
		if (origen == null) {
			return false;
		}
		URI uri;
		try {
			uri = URI.create(origen);
		} catch (IllegalArgumentException malFormado) {
			return false;
		}
		String esquema = uri.getScheme();
		String host = uri.getHost();
		if (esquema == null || host == null || uri.getUserInfo() != null) {
			return false;
		}
		boolean esquemaAdmitido = "https".equalsIgnoreCase(esquema)
				|| ("http".equalsIgnoreCase(esquema) && "localhost".equals(dominioBase));
		if (!esquemaAdmitido) {
			return false;
		}
		TipoDeHost tipo = clasificar(host).tipo();
		return tipo == TipoDeHost.RAIZ || tipo == TipoDeHost.TENANT;
	}

	/**
	 * El nombre del host en minusculas, sin puerto y sin punto final; {@code null} si no se puede
	 * leer. Un literal IPv6 ({@code [::1]:8080}) no es un nombre de tenant: {@code null}.
	 */
	static String sinPuerto(String host) {
		if (host == null || host.isBlank()) {
			return null;
		}
		String valor = host.strip().toLowerCase(Locale.ROOT);
		if (valor.startsWith("[")) {
			return null;
		}
		int dosPuntos = valor.indexOf(':');
		if (dosPuntos >= 0) {
			valor = valor.substring(0, dosPuntos);
		}
		if (valor.endsWith(".")) {
			valor = valor.substring(0, valor.length() - 1);
		}
		return valor.isEmpty() ? null : valor;
	}
}
