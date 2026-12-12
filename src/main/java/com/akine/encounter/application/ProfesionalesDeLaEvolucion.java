package com.akine.encounter.application;

import com.akine.organization.spi.ConsultorioMembershipDirectory;
import com.akine.organization.spi.ConsultorioMembershipSnapshot;
import com.akine.platform.spi.identity.AccountIdentity;
import com.akine.platform.spi.identity.AccountIdentityDirectory;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Nombre visible de los profesionales por membership, en dos consultas (vinculos y cuentas). Solo
 * nombres: lo usa la evolucion del paciente para decir quien atendio.
 */
@Component
class ProfesionalesDeLaEvolucion {

	private final ConsultorioMembershipDirectory memberships;
	private final AccountIdentityDirectory identidades;

	ProfesionalesDeLaEvolucion(ConsultorioMembershipDirectory memberships, AccountIdentityDirectory identidades) {
		this.memberships = memberships;
		this.identidades = identidades;
	}

	/** Los nombres que se pudieron resolver y la cuenta de cada membership. */
	Profesionales de(long organizationId, Collection<Long> membershipIds) {
		List<Long> ids = membershipIds.stream().filter(Objects::nonNull).distinct().toList();
		if (ids.isEmpty()) {
			return new Profesionales(Map.of(), Map.of());
		}
		Map<Long, ConsultorioMembershipSnapshot> vinculos = memberships.findTodas(organizationId, ids);
		Map<Long, AccountIdentity> cuentas = identidades.identidadesDe(
				vinculos.values().stream().map(ConsultorioMembershipSnapshot::accountId).toList());
		Map<Long, String> nombres = new HashMap<>();
		Map<Long, Long> cuentaDe = new HashMap<>();
		vinculos.forEach((id, vinculo) -> {
			cuentaDe.put(id, vinculo.accountId());
			AccountIdentity cuenta = cuentas.get(vinculo.accountId());
			if (cuenta != null && cuenta.nombreCompleto() != null && !cuenta.nombreCompleto().isBlank()) {
				nombres.put(id, cuenta.nombreCompleto().strip());
			}
		});
		return new Profesionales(nombres, cuentaDe);
	}

	/** Nombres y cuentas por membership. */
	record Profesionales(Map<Long, String> nombres, Map<Long, Long> cuentas) {

		boolean esLaCuenta(Long membershipId, long accountId) {
			Long cuenta = membershipId == null ? null : cuentas.get(membershipId);
			return cuenta != null && cuenta == accountId;
		}
	}
}
