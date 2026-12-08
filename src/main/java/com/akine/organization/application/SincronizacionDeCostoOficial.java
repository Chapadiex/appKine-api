package com.akine.organization.application;

import com.akine.organization.domain.port.IaConsumoRepositoryPort;
import com.akine.organization.domain.port.IaTareaLockPort;
import com.akine.organization.domain.port.IaWorkspaceRepositoryPort;
import com.akine.platform.spi.modelo.agente.AdminDeAnthropic;
import com.akine.platform.spi.modelo.agente.AdminDeAnthropic.CostoDiarioDeWorkspace;
import com.akine.platform.spi.modelo.agente.AdminDeAnthropicException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Trae de la Admin API de Anthropic el costo OFICIAL por workspace y dia de los ultimos 31 dias y lo guarda por
 * centro (workspace de {@code ia_workspace_del_centro}). Sin {@code AKINE_ANTHROPIC_ADMIN_KEY} no hace nada. Con
 * varias instancias corre en un solo nodo a la vez (lease en la base). Nunca lanza.
 */
@Service
public class SincronizacionDeCostoOficial {

	private static final Logger log = LoggerFactory.getLogger(SincronizacionDeCostoOficial.class);
	static final String TAREA = "ia-costo-oficial";
	static final int DIAS = 31;
	static final Duration LEASE = Duration.ofMinutes(10);

	private final AdminDeAnthropic admin;
	private final IaWorkspaceRepositoryPort workspaces;
	private final IaConsumoRepositoryPort consumo;
	private final IaTareaLockPort lock;
	private final Clock clock;
	private final String nodo = UUID.randomUUID().toString();

	@Autowired
	public SincronizacionDeCostoOficial(AdminDeAnthropic admin, IaWorkspaceRepositoryPort workspaces,
			IaConsumoRepositoryPort consumo, IaTareaLockPort lock) {
		this(admin, workspaces, consumo, lock, Clock.systemUTC());
	}

	SincronizacionDeCostoOficial(AdminDeAnthropic admin, IaWorkspaceRepositoryPort workspaces,
			IaConsumoRepositoryPort consumo, IaTareaLockPort lock, Clock clock) {
		this.admin = admin;
		this.workspaces = workspaces;
		this.consumo = consumo;
		this.lock = lock;
		this.clock = clock;
	}

	/** @return los dias de centro guardados; 0 si no corrio (sin Admin key, o lo corre otro nodo) o fallo */
	public int sincronizar() {
		if (!admin.configurada()) {
			return 0;
		}
		Instant ahora = Instant.now(clock);
		if (!lock.tomar(TAREA, nodo, ahora, LEASE)) {
			log.debug("El costo oficial de IA lo sincroniza otro nodo");
			return 0;
		}
		try {
			LocalDate hoy = LocalDate.ofInstant(ahora, ZoneOffset.UTC);
			// hasta exclusive: manana, para incluir el dia en curso.
			List<CostoDiarioDeWorkspace> costos = admin.costoPorWorkspace(hoy.minusDays(DIAS - 1), hoy.plusDays(1));
			Map<String, Long> centros = workspaces.centrosPorWorkspace();
			int guardados = 0;
			for (CostoDiarioDeWorkspace c : costos) {
				Long centro = centros.get(c.workspaceId());
				if (centro != null) {
					consumo.guardarOficial(centro, c.dia(), c.costoUsd(), ahora);
					guardados++;
				}
			}
			log.info("Costo oficial de IA sincronizado: {} dias de centro", guardados);
			return guardados;
		}
		catch (AdminDeAnthropicException e) {
			log.warn("No se pudo sincronizar el costo oficial de IA: {}", e.getMessage());
			return 0;
		}
		catch (RuntimeException e) {
			log.error("Fallo la sincronizacion del costo oficial de IA", e);
			return 0;
		}
		finally {
			lock.soltar(TAREA, nodo);
		}
	}
}
