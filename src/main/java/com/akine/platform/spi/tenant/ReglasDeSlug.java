package com.akine.platform.spi.tenant;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Las reglas del slug de un tenant: el identificador que va en el subdominio
 * ({@code {slug}.BASE_DOMAIN}, docs/diseno/multitenant-subdominios.md §3.1).
 *
 * <p>Viven en {@code platform.spi} porque las necesitan dos modulos que no pueden verse: {@code
 * organization}, que valida el slug al crear un tenant, y {@code platform}, que lee el {@code Host}
 * de cada request y tiene que saber que un subdominio reservado nunca es un tenant. Dos copias de la
 * lista divergen en la primera que alguien amplie de un solo lado.
 *
 * <p>Formato de 3 a 30 caracteres: minusculas, digitos y guiones, sin guion al borde. 30 y un solo
 * nivel porque el certificado universal de Cloudflare cubre {@code *.BASE_DOMAIN} y nada mas.
 *
 * <p>La lista base de reservados es fija; el despliegue puede sumar otros
 * ({@code akine.tenancy.reserved-slugs}). Las instancias son inmutables.
 */
public final class ReglasDeSlug {

	/** Largo minimo de un slug. */
	public static final int LARGO_MINIMO = 3;

	/** Largo maximo de un slug: un subdominio corto y de un solo nivel. */
	public static final int LARGO_MAXIMO = 30;

	private static final Pattern FORMATO = Pattern.compile("^[a-z0-9]([a-z0-9-]{1,28}[a-z0-9])$");

	/**
	 * Subdominios que nunca son un tenant: los del documento de contexto mas los que el despliegue de
	 * AKINE usa o puede usar (consola, landing, observabilidad, correo, DNS).
	 */
	public static final Set<String> RESERVADOS_BASE = Set.of(
			// Documento de contexto (§5.2).
			"www", "api", "app", "admin", "auth", "login", "static", "assets", "cdn", "mail", "smtp",
			"ftp", "status", "docs", "blog", "support", "help", "dev", "staging", "test",
			// "demo" del documento NO: en el despliegue de codyssey.site ya hay un centro con ese slug
			// y reservarlo lo renombraria (sumarlo por AKINE_TENANCY_RESERVED_SLUGS si hiciera falta).
			// AKINE: consola y landing, rutas tecnicas, observabilidad, correo y DNS.
			"plataforma", "platform", "consola", "akine", "web", "public", "publico", "landing",
			"soporte", "ayuda", "registro", "health", "actuator", "swagger", "metrics", "grafana",
			"prometheus", "tunnel", "ns1", "ns2", "imap", "pop", "webmail", "autodiscover", "localhost");

	/** Resultado de evaluar un slug candidato, sin mirar si esta ocupado. */
	public enum Evaluacion { VALIDO, INVALIDO, RESERVADO }

	private final Set<String> reservados;

	/** Solo la lista base. */
	public ReglasDeSlug() {
		this(Set.of());
	}

	/**
	 * @param adicionales reservados del despliegue; se normalizan a minusculas y se ignoran los vacios
	 */
	public ReglasDeSlug(Collection<String> adicionales) {
		Set<String> todos = new LinkedHashSet<>(RESERVADOS_BASE);
		if (adicionales != null) {
			for (String extra : adicionales) {
				if (extra != null && !extra.isBlank()) {
					todos.add(extra.strip().toLowerCase(Locale.ROOT));
				}
			}
		}
		this.reservados = Set.copyOf(todos);
	}

	/** Si el texto cumple el formato. No mira reservados. */
	public static boolean tieneFormato(String slug) {
		return slug != null && FORMATO.matcher(slug).matches();
	}

	/** Si el slug es reservado (comparacion exacta en minusculas). */
	public boolean esReservado(String slug) {
		return slug != null && reservados.contains(slug.toLowerCase(Locale.ROOT));
	}

	/** Formato correcto y no reservado. */
	public boolean esValido(String slug) {
		return evaluar(slug) == Evaluacion.VALIDO;
	}

	/** Formato primero: un texto que no es slug es INVALIDO aunque coincida con un reservado. */
	public Evaluacion evaluar(String slug) {
		if (!tieneFormato(slug)) {
			return Evaluacion.INVALIDO;
		}
		return esReservado(slug) ? Evaluacion.RESERVADO : Evaluacion.VALIDO;
	}

	/** Los reservados vigentes, para documentar y para la migracion. */
	public Set<String> reservados() {
		return reservados;
	}
}
