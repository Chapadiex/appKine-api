package com.akine.live.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.Consumer;

/**
 * Reparte los cambios de la base entre quienes miran cada sede (docs/diseno/AKINE-cambios-en-vivo.md).
 *
 * <p>Un {@link Cambio} no lleva datos: dice que en tal sede cambiaron los turnos o la caja, con
 * hasta 20 ids y quien lo hizo si se sabe. Cada pantalla vuelve a pedir lo suyo con sus permisos,
 * asi que nunca se ve por aca algo que no se podria leer por la API.
 *
 * <p>En memoria y sin estado: una pestaña que se reconecta vuelve a leer todo (evento {@code listo}).
 */
@Component
public class CambiosEnVivo {

	public static final String TURNOS = "turnos";
	public static final String CAJA = "caja";
	public static final String COBROS = "cobros";

	private static final Logger log = LoggerFactory.getLogger(CambiosEnVivo.class);

	private final Map<String, Set<Suscripcion>> porSede = new ConcurrentHashMap<>();

	/**
	 * Algo cambio en {@code tema} ({@link #TURNOS}, {@link #CAJA} o {@link #COBROS}): {@code tipo} es "alta" o
	 * "cambio". {@code personaIds} son los pacientes afectados (turnos y cobros; vacio en caja).
	 */
	public record Cambio(long organizationId, long consultorioId, String tema, String tipo, List<Long> ids,
			Long cuentaId, List<Long> personaIds) {

		public Cambio {
			ids = ids == null ? List.of() : List.copyOf(ids);
			personaIds = personaIds == null ? List.of() : List.copyOf(personaIds);
		}
	}

	/** Quien mira una sede, con los temas que puede ver. {@link #cerrar} la saca del reparto. */
	public final class Suscripcion implements AutoCloseable {
		private final String clave;
		private final Set<String> temas;
		private final Consumer<Cambio> destino;

		private Suscripcion(String clave, Set<String> temas, Consumer<Cambio> destino) {
			this.clave = clave;
			this.temas = Set.copyOf(temas);
			this.destino = destino;
		}

		@Override
		public void close() {
			porSede.computeIfPresent(clave, (k, actuales) -> {
				actuales.remove(this);
				return actuales.isEmpty() ? null : actuales;
			});
		}
	}

	public Suscripcion suscribir(long organizationId, long consultorioId, Set<String> temas, Consumer<Cambio> destino) {
		String clave = clave(organizationId, consultorioId);
		Suscripcion suscripcion = new Suscripcion(clave, temas, destino);
		porSede.computeIfAbsent(clave, k -> new CopyOnWriteArraySet<>()).add(suscripcion);
		return suscripcion;
	}

	/** Entrega el cambio a cada suscripcion de esa sede que puede ver el tema. Un destino que falla no corta a los demas. */
	public void publicar(Cambio cambio) {
		Set<Suscripcion> suscriptas = porSede.get(clave(cambio.organizationId(), cambio.consultorioId()));
		if (suscriptas == null) {
			return;
		}
		for (Suscripcion s : suscriptas) {
			if (!s.temas.contains(cambio.tema())) {
				continue;
			}
			try {
				s.destino.accept(cambio);
			}
			catch (RuntimeException e) {
				log.debug("Cambios en vivo: un destino fallo y se saca: {}", e.getClass().getSimpleName());
				s.close();
			}
		}
	}

	/** Cuantas pestañas miran, para el log y los tests. */
	public int suscriptas() {
		return porSede.values().stream().mapToInt(Set::size).sum();
	}

	private static String clave(long organizationId, long consultorioId) {
		return organizationId + ":" + consultorioId;
	}
}
