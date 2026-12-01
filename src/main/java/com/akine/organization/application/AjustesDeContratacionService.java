package com.akine.organization.application;

import com.akine.organization.domain.port.AjustesDeContratacionPort;
import com.akine.organization.domain.port.AjustesDeContratacionPort.Cargo;
import com.akine.organization.domain.port.AjustesDeContratacionPort.CambioProgramado;
import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.Servicio;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Cambio de contratacion con fecha y costo (01/12/2026). Sin fecha, o con una que ya paso, el cambio
 * rige en el acto, como siempre; con una futura queda programado y {@link #aplicarVencidos} lo aplica
 * ese dia. El costo, si lo hay, queda como cargo pendiente: no extiende el periodo pagado.
 *
 * <p>Politica de la consola (decision del usuario): subir de plan o agregar algo rige hoy con la
 * diferencia prorrateada como costo; bajar o quitar rige al vencimiento y sin costo. La consola
 * propone esos valores y la plataforma los puede cambiar; el servidor guarda lo que recibe.
 */
@Service
public class AjustesDeContratacionService {

	private static final Logger log = LoggerFactory.getLogger(AjustesDeContratacionService.class);

	private final ContratacionService contratacionService;
	private final PlanCatalogService planCatalogService;
	private final AjustesDeContratacionPort ajustes;
	private final TransactionTemplate transaccion;

	public AjustesDeContratacionService(ContratacionService contratacionService,
			PlanCatalogService planCatalogService, AjustesDeContratacionPort ajustes,
			org.springframework.transaction.PlatformTransactionManager transactionManager) {
		this.contratacionService = contratacionService;
		this.planCatalogService = planCatalogService;
		this.ajustes = ajustes;
		this.transaccion = new TransactionTemplate(transactionManager);
	}

	/** Lo pendiente del centro: el cambio programado y los cargos. */
	public record Ajustes(Optional<CambioProgramado> cambioProgramado, List<Cargo> cargos) {
	}

	@Transactional(readOnly = true)
	public Ajustes ver(long organizationId) {
		contratacionService.ver(organizationId);
		return new Ajustes(ajustes.pendienteDe(organizationId), ajustes.cargosDe(organizationId));
	}

	/**
	 * Cambia la contratacion ahora o la programa. Programar valida lo mismo que cambiar (plan
	 * ofrecido, al menos un servicio, version leida) para que el dia que rija no falle por lo previsible.
	 */
	@Transactional
	public ContratacionView cambiar(long organizationId, String planCode, Set<Servicio> servicios,
			Set<Adicional> adicionales, boolean contratar, long version, Instant rigeDesde, BigDecimal costo,
			long actorAccountId) {
		Instant ahora = Instant.now();
		BigDecimal importe = costo == null ? null : costo.setScale(2, RoundingMode.HALF_UP);
		if (rigeDesde != null && rigeDesde.isAfter(ahora)) {
			ContratacionView actual = contratacionService.ver(organizationId);
			if (actual.version() != version) {
				throw new OptimisticLockingFailureException("La contratacion fue modificada por otra operacion");
			}
			if (servicios.isEmpty()) {
				throw new IllegalArgumentException("Elegí al menos un servicio");
			}
			planCatalogService.requireOfrecido(planCode);
			ajustes.programar(organizationId, planCode, servicios, adicionales, rigeDesde, importe,
					actorAccountId, ahora);
			return actual;
		}
		ContratacionView antes = contratacionService.ver(organizationId);
		ContratacionView despues = contratacionService.cambiar(organizationId, planCode, servicios, adicionales,
				contratar, version, actorAccountId);
		ajustes.cancelarPendiente(organizationId, ahora);
		registrarCosto(organizationId, antes, despues, importe, actorAccountId, ahora);
		return despues;
	}

	@Transactional
	public void cancelarProgramado(long organizationId) {
		contratacionService.ver(organizationId);
		if (!ajustes.cancelarPendiente(organizationId, Instant.now())) {
			throw new com.akine.organization.domain.exception.AjusteDeContratacionNotFoundException("El centro no tiene un cambio programado");
		}
	}

	/** Registra el pago de un cargo pendiente, o lo anula. */
	@Transactional
	public void resolverCargo(long organizationId, long cargoId, boolean pagado, String nota) {
		String limpia = nota == null || nota.isBlank() ? null : nota.strip();
		if (!ajustes.resolverCargo(organizationId, cargoId, pagado ? "PAGADO" : "ANULADO", limpia, Instant.now())) {
			throw new com.akine.organization.domain.exception.AjusteDeContratacionNotFoundException("El cargo no existe o ya no está pendiente");
		}
	}

	/**
	 * Aplica los cambios cuya fecha llego. Cada uno en su transaccion: uno que falla (un plan que dejo de
	 * ofrecerse) queda pendiente y no frena a los demas.
	 */
	public int aplicarVencidos(Instant ahora) {
		int aplicados = 0;
		for (CambioProgramado cambio : ajustes.pendientesHasta(ahora)) {
			try {
				transaccion.executeWithoutResult(estado -> aplicar(cambio, ahora));
				aplicados++;
			} catch (RuntimeException e) {
				log.warn("No se pudo aplicar el cambio programado {} del centro {}: {}", cambio.id(),
						cambio.organizationId(), e.getMessage());
			}
		}
		return aplicados;
	}

	private void aplicar(CambioProgramado cambio, Instant ahora) {
		ContratacionView antes = contratacionService.ver(cambio.organizationId());
		ContratacionView despues = contratacionService.cambiar(cambio.organizationId(), cambio.planCode(),
				cambio.servicios(), cambio.adicionales(), false, antes.version(), cambio.creadoPor());
		ajustes.marcarAplicado(cambio.id(), ahora);
		registrarCosto(cambio.organizationId(), antes, despues, cambio.costo(), cambio.creadoPor(), ahora);
	}

	private void registrarCosto(long organizationId, ContratacionView antes, ContratacionView despues,
			BigDecimal importe, long actor, Instant ahora) {
		if (importe == null || importe.signum() <= 0) {
			return;
		}
		ajustes.registrarCargo(organizationId, concepto(antes, despues), importe, actor, ahora);
	}

	/** "Cambio de contratación: Inicial → Consultorio". */
	static String concepto(ContratacionView antes, ContratacionView despues) {
		String texto = "Cambio de contratación";
		if (!antes.planCode().equals(despues.planCode())) {
			texto += ": " + antes.planNombre() + " → " + despues.planNombre();
		}
		return texto.length() > 200 ? texto.substring(0, 200) : texto;
	}

	/** Nombre de un plan por codigo, para el cambio programado. */
	@Transactional(readOnly = true)
	public String nombreDePlan(String code) {
		return planCatalogService.plan(code).name();
	}
}
