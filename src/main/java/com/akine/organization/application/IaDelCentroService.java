package com.akine.organization.application;

import com.akine.organization.domain.IaCredencial;
import com.akine.organization.domain.port.ContratacionRepositoryPort;
import com.akine.organization.domain.port.IaCredencialRepositoryPort;
import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.CredencialDeIa;
import com.akine.organization.spi.IaDelCentro;
import com.akine.organization.spi.NivelIa;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Set;

/**
 * La IA de un centro segun su plan (docs/diseno/AKINE-ia-con-key-propia.md).
 *
 * <p>El nivel sale de los adicionales contratados ({@link Adicional#nivelIa}), que son excluyentes.
 *
 * <p>Modelo y effort no son del centro: el modelo es el de la credencial (si lo trae) o el del despliegue
 * ({@code akine.ia.modelo}, por defecto {@code claude-sonnet-5-5}) y el effort es el del despliegue
 * ({@code akine.ia.effort}, por defecto {@code low}, el medido en #276).
 */
@Service
public class IaDelCentroService implements IaDelCentro {

	public static final Set<String> EFFORTS = Set.of("low", "medium", "high", "xhigh", "max");

	private final ContratacionRepositoryPort contratacion;
	private final IaCredencialRepositoryPort credenciales;
	private final String modeloPorDefecto;
	private final String effort;
	private final IaConsumoService cupo;

	/** Sin control de cupo (tests). */
	public IaDelCentroService(ContratacionRepositoryPort contratacion, IaCredencialRepositoryPort credenciales,
			String modeloPorDefecto, String effort) {
		this(contratacion, credenciales, modeloPorDefecto, effort, null);
	}

	@Autowired
	public IaDelCentroService(ContratacionRepositoryPort contratacion, IaCredencialRepositoryPort credenciales,
			@Value("${akine.ia.modelo:claude-sonnet-5-5}") String modeloPorDefecto,
			@Value("${akine.ia.effort:low}") String effort, IaConsumoService cupo) {
		this.cupo = cupo;
		this.contratacion = contratacion;
		this.credenciales = credenciales;
		this.modeloPorDefecto = modeloPorDefecto == null || modeloPorDefecto.isBlank() ? "claude-sonnet-5-5"
				: modeloPorDefecto.strip();
		String e = effort == null || effort.isBlank() ? "low" : effort.strip().toLowerCase(Locale.ROOT);
		if (!EFFORTS.contains(e)) {
			// Falla al arrancar: un typo no debe llegar a la API como un 400 en cada consulta.
			throw new IllegalArgumentException("akine.ia.effort invalido: '" + e
					+ "'. Valores: low, medium, high, xhigh, max.");
		}
		this.effort = e;
	}

	/** El modelo que se usa cuando la credencial no trae uno. */
	public String modeloPorDefecto() {
		return modeloPorDefecto;
	}

	@Override
	@Transactional(readOnly = true)
	public NivelIa nivel(long organizationId) {
		return Adicional.nivelIa(contratacion.adicionalesDe(organizationId));
	}

	@Override
	@Transactional(readOnly = true)
	public CredencialDeIa resolver(long organizationId) {
		NivelIa nivelIa = nivel(organizationId);
		if (nivelIa == NivelIa.NINGUNA) {
			return CredencialDeIa.sinIa();
		}
		IaCredencial.Origen origen = nivelIa == NivelIa.INTEGRADA ? IaCredencial.Origen.PLATAFORMA
				: IaCredencial.Origen.CENTRO;
		IaCredencial credencial = credenciales.buscar(organizationId).filter(c -> c.origen() == origen).orElse(null);
		if (credencial == null) {
			return new CredencialDeIa(nivelIa, CredencialDeIa.Estado.SIN_CREDENCIAL, null, null, null, null, -1);
		}
		if (!credencial.utilizable()) {
			return new CredencialDeIa(nivelIa, CredencialDeIa.Estado.CREDENCIAL_INUTILIZABLE,
					credencial.proveedor(), null, null, null, credencial.version());
		}
		if (nivelIa == NivelIa.INTEGRADA && cupo != null) {
			// El punto unico del corte: toda funcion de IA pasa por aca antes de llamar a Claude.
			cupo.exigirDisponible(organizationId);
		}
		return new CredencialDeIa(nivelIa, CredencialDeIa.Estado.DISPONIBLE, credencial.proveedor(),
				credencial.clave(), credencial.modelo() != null ? credencial.modelo() : modeloPorDefecto, effort,
				credencial.version());
	}
}
