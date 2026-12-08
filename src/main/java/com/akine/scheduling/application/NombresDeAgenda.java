package com.akine.scheduling.application;

import com.akine.organization.spi.ConsultorioMembershipDirectory;
import com.akine.organization.spi.ConsultorioMembershipSnapshot;
import com.akine.platform.spi.identity.AccountIdentity;
import com.akine.platform.spi.identity.AccountIdentityDirectory;
import com.akine.resource.spi.CatalogoDirectory;
import com.akine.resource.spi.EspacioDirectory;
import com.akine.resource.spi.EspacioSnapshot;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Resuelve en lote los nombres que una agenda muestra. Dos consultas para los profesionales y una
 * para los boxes, y una para las practicas de los turnos, sea cual sea el tamano de la lista.
 */
@Component
public class NombresDeAgenda {

	private final ConsultorioMembershipDirectory memberships;
	private final AccountIdentityDirectory identidades;
	private final EspacioDirectory espacios;
	private final CatalogoDirectory catalogo;

	NombresDeAgenda(
			ConsultorioMembershipDirectory memberships,
			AccountIdentityDirectory identidades,
			EspacioDirectory espacios,
			CatalogoDirectory catalogo) {

		this.memberships = memberships;
		this.identidades = identidades;
		this.espacios = espacios;
		this.catalogo = catalogo;
	}

	/** El nombre de cada practica del catalogo (AKINE-turno-por-practica), activa o no. */
	public Map<Long, String> practicas(long organizationId, Collection<Long> practicaIds) {
		if (practicaIds.stream().allMatch(java.util.Objects::isNull)) {
			return Map.of();
		}
		return catalogo.nombresDePracticas(organizationId, practicaIds);
	}

	/** Las vistas de turno con el nombre de su practica, en una sola consulta. */
	public List<TurnoView> conPractica(long organizationId, List<TurnoView> vistas) {
		Map<Long, String> nombres = practicas(organizationId,
				vistas.stream().map(TurnoView::practicaId).toList());
		return vistas.stream()
				.map(v -> v.practicaId() == null ? v : v.conPracticaNombre(nombres.get(v.practicaId())))
				.toList();
	}

	/** Una vista de turno con el nombre de su practica. */
	public TurnoView conPractica(long organizationId, TurnoView vista) {
		return conPractica(organizationId, List.of(vista)).get(0);
	}

	/** Membership -> cuenta -> nombre. Una cuenta sin nombre o que ya no resuelve no aparece. */
	Map<Long, String> profesionales(long organizationId, Collection<Long> membershipIds) {
		if (membershipIds.isEmpty()) {
			return Map.of();
		}
		Map<Long, ConsultorioMembershipSnapshot> vinculos = memberships.findTodas(organizationId, membershipIds);
		Map<Long, AccountIdentity> cuentas = identidades.identidadesDe(
				vinculos.values().stream().map(ConsultorioMembershipSnapshot::accountId).toList());
		Map<Long, String> nombres = new HashMap<>();
		vinculos.forEach((id, vinculo) -> {
			AccountIdentity cuenta = cuentas.get(vinculo.accountId());
			if (cuenta != null && cuenta.nombreCompleto() != null) {
				nombres.put(id, cuenta.nombreCompleto());
			}
		});
		return nombres;
	}

	Map<Long, String> espacios(long organizationId, Collection<Long> espacioIds, Instant at) {
		if (espacioIds.isEmpty()) {
			return Map.of();
		}
		Map<Long, String> nombres = new HashMap<>();
		espacios.findTodos(organizationId, espacioIds, at).forEach(
				(id, espacio) -> nombres.put(id, nombreDe(espacio)));
		return nombres;
	}

	private static String nombreDe(EspacioSnapshot espacio) {
		return espacio.name();
	}
}
