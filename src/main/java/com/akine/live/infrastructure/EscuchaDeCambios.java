package com.akine.live.infrastructure;

import com.akine.live.application.CambiosEnVivo;
import com.akine.live.application.CambiosEnVivo.Cambio;
import com.zaxxer.hikari.HikariDataSource;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Escucha el canal {@code akine_cambios} de Postgres (V102) y pasa cada aviso a {@link CambiosEnVivo}.
 *
 * <p>Usa una conexion propia y no una del pool: un LISTEN necesita la misma sesion para siempre y le
 * sacaria un lugar al pool. Un solo hilo; si la conexion se cae, reintenta con espera creciente hasta
 * 30 s. Mientras esta caida no se pierde nada grabado: las pantallas releen al reconectarse.
 *
 * <p>Se apaga con {@code akine.cambios-en-vivo.enabled=false}.
 */
@Component
class EscuchaDeCambios implements SmartLifecycle {

	static final String CANAL = "akine_cambios";
	private static final Logger log = LoggerFactory.getLogger(EscuchaDeCambios.class);
	private static final int ESPERA_DE_AVISOS_MS = 5_000;
	private static final List<Duration> REINTENTOS = List.of(Duration.ofSeconds(1), Duration.ofSeconds(2),
			Duration.ofSeconds(5), Duration.ofSeconds(10), Duration.ofSeconds(30));

	private final CambiosEnVivo cambios;
	private final boolean habilitado;
	private final String url;
	private final String usuario;
	private final String clave;
	private final JsonMapper json = JsonMapper.builder().build();
	private volatile boolean corriendo;
	private volatile Thread hilo;
	private volatile boolean escuchando;

	/** Los datos de conexion salen del pool ya configurado (en los tests los pone Testcontainers). */
	EscuchaDeCambios(CambiosEnVivo cambios, @Value("${akine.cambios-en-vivo.enabled:true}") boolean habilitado,
			DataSource dataSource) throws SQLException {
		this.cambios = cambios;
		this.habilitado = habilitado;
		HikariDataSource pool = dataSource.unwrap(HikariDataSource.class);
		this.url = pool.getJdbcUrl();
		this.usuario = pool.getUsername();
		this.clave = pool.getPassword();
	}

	@Override
	public void start() {
		if (!habilitado || corriendo) {
			return;
		}
		corriendo = true;
		hilo = Thread.ofPlatform().daemon().name("cambios-en-vivo").start(this::escuchar);
	}

	@Override
	public void stop() {
		corriendo = false;
		Thread actual = hilo;
		if (actual != null) {
			actual.interrupt();
		}
	}

	@Override
	public boolean isRunning() {
		return corriendo;
	}

	/** Si hay una conexion escuchando ahora; para los tests. */
	boolean escuchando() {
		return escuchando;
	}

	private void escuchar() {
		int intento = 0;
		while (corriendo) {
			try (Connection conexion = DriverManager.getConnection(url, usuario, clave)) {
				try (Statement st = conexion.createStatement()) {
					st.execute("LISTEN " + CANAL);
				}
				PGConnection pg = conexion.unwrap(PGConnection.class);
				escuchando = true;
				intento = 0;
				log.info("Cambios en vivo: escuchando el canal {}", CANAL);
				while (corriendo) {
					PGNotification[] avisos = pg.getNotifications(ESPERA_DE_AVISOS_MS);
					if (avisos != null) {
						for (PGNotification aviso : avisos) {
							repartir(aviso.getParameter());
						}
					}
				}
			}
			catch (SQLException e) {
				if (!corriendo) {
					break;
				}
				Duration espera = REINTENTOS.get(Math.min(intento++, REINTENTOS.size() - 1));
				log.warn("Cambios en vivo: se corto la escucha ({}); reintento en {} s", e.getClass().getSimpleName(),
						espera.toSeconds());
				escuchando = false;
				if (!dormir(espera)) {
					break;
				}
			}
			finally {
				escuchando = false;
			}
		}
	}

	/** Un aviso roto se descarta: no tiene que cortar la escucha. */
	void repartir(String carga) {
		Cambio cambio;
		try {
			cambio = leer(json.readTree(carga));
		}
		catch (JacksonException | IllegalArgumentException e) {
			log.debug("Cambios en vivo: aviso ilegible descartado");
			return;
		}
		cambios.publicar(cambio);
	}

	static Cambio leer(JsonNode n) {
		if (!n.path("o").canConvertToLong() || !n.path("s").canConvertToLong()) {
			throw new IllegalArgumentException("Aviso sin organizacion o sede");
		}
		List<Long> ids = new ArrayList<>();
		n.path("ids").forEach(id -> ids.add(id.asLong()));
		List<Long> personas = new ArrayList<>();
		n.path("p").forEach(id -> personas.add(id.asLong()));
		JsonNode cuenta = n.path("c");
		return new Cambio(n.path("o").asLong(), n.path("s").asLong(), n.path("t").asString(), n.path("op").asString(),
				ids, cuenta.isNull() || cuenta.isMissingNode() ? null : cuenta.asLong(), personas);
	}

	private static boolean dormir(Duration espera) {
		try {
			Thread.sleep(espera);
			return true;
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return false;
		}
	}
}
