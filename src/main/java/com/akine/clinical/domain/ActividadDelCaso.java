package com.akine.clinical.domain;

import com.akine.clinical.domain.exception.ActividadesDelCasoCompletasException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.List;

/**
 * Una actividad que el paciente quiere recuperar en un caso: «subir escaleras», «correr 5 km»
 * (D4, V96). En cada sesion se registra cuanto puede hacerla, de 0 a 10 (eso es de
 * {@code encounter}).
 *
 * <p><b>Hasta {@value #MAXIMO_VIVAS} vivas por caso.</b> Mas que eso deja de ser lo que el paciente
 * quiere recuperar y pasa a ser una lista. El tope lo aplica {@link #nueva} sobre las vivas que el
 * servicio leyo con el caso bloqueado.
 *
 * <p>Sacarla es baja logica: sus valores en las sesiones se conservan y la evolucion la sigue
 * mostrando como actividad vieja.
 */
@Entity
@Table(name = "caso_actividad")
public class ActividadDelCaso extends MarcaTemporal {

	public static final int MAXIMO_VIVAS = 3;

	public static final int LARGO_MAXIMO_NOMBRE = 80;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private Long organizationId;

	@Column(name = "caso_id", nullable = false, updatable = false)
	private Long casoId;

	@Column(name = "nombre", nullable = false, length = LARGO_MAXIMO_NOMBRE)
	private String nombre;

	@Column(name = "orden", nullable = false)
	private int orden;

	@Column(name = "creada_por", nullable = false, updatable = false)
	private Long creadaPor;

	@Column(name = "deleted_at")
	private Instant deletedAt;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	protected ActividadDelCaso() {
		// Requerido por JPA.
	}

	private ActividadDelCaso(
			Long organizationId, Long casoId, String nombre, int orden, Long creadaPor) {
		this.organizationId = exigir(organizationId, "La actividad pertenece a una organizacion");
		this.casoId = exigir(casoId, "La actividad es siempre de un caso");
		this.nombre = nombreValido(nombre);
		this.orden = orden;
		this.creadaPor = exigir(creadaPor, "La actividad registra siempre a quien la cargo");
	}

	/**
	 * Una actividad nueva al final de las vivas del caso.
	 *
	 * @param vivas las actividades vivas del caso, leidas con el caso bloqueado
	 * @throws ActividadesDelCasoCompletasException si ya hay {@value #MAXIMO_VIVAS}
	 */
	public static ActividadDelCaso nueva(
			Long organizationId, Long casoId, String nombre, Long creadaPor,
			List<ActividadDelCaso> vivas) {
		List<ActividadDelCaso> deVerdadVivas = vivas.stream().filter(ActividadDelCaso::estaViva).toList();
		if (deVerdadVivas.size() >= MAXIMO_VIVAS) {
			throw new ActividadesDelCasoCompletasException(casoId, MAXIMO_VIVAS);
		}
		int orden = deVerdadVivas.stream().mapToInt(ActividadDelCaso::getOrden).max().orElse(0) + 1;
		return new ActividadDelCaso(organizationId, casoId, nombre, orden, creadaPor);
	}

	public void renombrar(String nuevoNombre) {
		if (!estaViva()) {
			throw new IllegalStateException("La actividad " + id + " ya no esta vigente");
		}
		this.nombre = nombreValido(nuevoNombre);
	}

	/** Baja logica. Sacarla dos veces es el mismo pedido. */
	public void sacar(Instant ahora) {
		if (deletedAt == null) {
			this.deletedAt = exigir(ahora, "La baja registra su instante");
		}
	}

	public boolean estaViva() {
		return deletedAt == null;
	}

	/** {@code true} si el nombre es el mismo sin mirar mayusculas ni espacios de los bordes. */
	public boolean seLlama(String otro) {
		return otro != null && comparable(nombre).equals(comparable(otro));
	}

	/** Sin tildes, sin mayusculas y sin espacios en los bordes: como compara {@code akine_ci}. */
	private static String comparable(String texto) {
		return java.text.Normalizer.normalize(texto.strip(), java.text.Normalizer.Form.NFD)
				.replaceAll("\\p{M}+", "")
				.toLowerCase(java.util.Locale.ROOT);
	}

	private static String nombreValido(String nombre) {
		if (nombre == null || nombre.isBlank()) {
			throw new IllegalArgumentException("La actividad exige un nombre");
		}
		String limpio = nombre.strip();
		if (limpio.length() > LARGO_MAXIMO_NOMBRE) {
			throw new IllegalArgumentException(
					"El nombre de la actividad no puede superar los " + LARGO_MAXIMO_NOMBRE
							+ " caracteres");
		}
		return limpio;
	}

	private static <T> T exigir(T valor, String mensaje) {
		if (valor == null) {
			throw new IllegalArgumentException(mensaje);
		}
		return valor;
	}

	public Long getId() {
		return id;
	}

	public Long getOrganizationId() {
		return organizationId;
	}

	public Long getCasoId() {
		return casoId;
	}

	public String getNombre() {
		return nombre;
	}

	public int getOrden() {
		return orden;
	}

	public Long getCreadaPor() {
		return creadaPor;
	}

	public Instant getDeletedAt() {
		return deletedAt;
	}

	public long getVersion() {
		return version;
	}
}
