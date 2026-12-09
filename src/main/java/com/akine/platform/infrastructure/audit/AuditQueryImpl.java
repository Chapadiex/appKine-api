package com.akine.platform.infrastructure.audit;

import com.akine.platform.domain.AuditEvent;
import com.akine.platform.infrastructure.AuditEventRepository;
import com.akine.platform.spi.audit.AuditAgendaFilter;
import com.akine.platform.spi.audit.AuditEventFilter;
import com.akine.platform.spi.audit.AuditEventSummary;
import com.akine.platform.spi.audit.AuditQuery;
import com.akine.platform.spi.listado.TextoDeBusqueda;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Lectura de la auditoria (RF-M24-002, RF-M24-003, RF-M24-004).
 *
 * <p>Es la contraparte de {@link AuditTrailImpl}: {@code platform} sigue siendo el unico
 * propietario de {@code audit_event}, y quien la lee lo hace por el puerto
 * {@link AuditQuery}, nunca tocando la tabla.
 *
 * <p><b>Este adaptador no autoriza.</b> Filtra por el {@code organizationId} del filtro y nada
 * mas. Quien decide si el actor puede leer eso —y con que alcance— es {@code organization},
 * dueño de la matriz de permisos; {@code platform} no puede evaluarlo sin depender de un modulo
 * funcional. La consecuencia para quien llame: el {@code organizationId} del filtro <b>tiene
 * que</b> salir del contexto validado del request, jamas de un parametro del cliente.
 *
 * <p>{@code @Component} y no {@code @Service}, igual que {@code AuditTrailImpl}:
 * {@code servicios_solo_en_application} reserva {@code @Service} para la capa de negocio, y esto
 * es un adaptador de persistencia.
 */
@Component
public class AuditQueryImpl implements AuditQuery {

	/**
	 * Deserializador propio del adaptador, simetrico al de la escritura.
	 *
	 * <p>La forma del JSON persistido es parte del dato auditado: leerlo con el
	 * {@code ObjectMapper} de la API haria que un cambio de configuracion de la capa web
	 * cambiara como se interpreta una fila de auditoria vieja.
	 */
	private static final ObjectMapper JSON = JsonMapper.builder().build();

	private static final TypeReference<Map<String, String>> MAPA_DE_DETALLES =
			new TypeReference<>() { };

	private final AuditEventRepository auditEventRepository;

	public AuditQueryImpl(AuditEventRepository auditEventRepository) {
		this.auditEventRepository = auditEventRepository;
	}

	@Override
	@Transactional(readOnly = true)
	public Page<AuditEventSummary> porEntidad(AuditEventFilter filtro, Pageable pageable) {
		return auditEventRepository
				.porEntidad(filtro.organizationId(), filtro.entityType(), filtro.entityId(),
						patron(filtro), numero(filtro), conOrden(pageable))
				.map(this::resumir);
	}

	@Override
	@Transactional(readOnly = true)
	public Page<AuditEventSummary> porActor(AuditEventFilter filtro, Pageable pageable) {
		return auditEventRepository
				.porActor(filtro.organizationId(), filtro.actorAccountId(),
						patron(filtro), numero(filtro), conOrden(pageable))
				.map(this::resumir);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>Con {@code consultorioId} no nulo usa {@code ix_audit_event_org_loc_time}; sin el,
	 * {@code ix_audit_event_org_time}. Los dos indices los agrego la migracion V14 justamente
	 * porque los dos de V5 —por entidad y por actor— no sirven para un rango sobre
	 * {@code occurred_at} filtrando solo por organizacion: esta consulta era un scan del tenant
	 * entero.
	 */
	@Override
	@Transactional(readOnly = true)
	public Page<AuditEventSummary> porPeriodo(AuditEventFilter filtro, Pageable pageable) {
		if (filtro.consultorioId() != null) {
			return auditEventRepository
					.porPeriodoEnSede(filtro.organizationId(), filtro.consultorioId(),
							filtro.desde(), filtro.hasta(), patron(filtro), numero(filtro),
							conOrden(pageable))
					.map(this::resumir);
		}
		return auditEventRepository
				.porPeriodo(filtro.organizationId(), filtro.desde(), filtro.hasta(),
						patron(filtro), numero(filtro), conOrden(pageable))
				.map(this::resumir);
	}

	@Override
	@Transactional(readOnly = true)
	public Page<AuditEventSummary> deAgenda(AuditAgendaFilter filtro, Pageable pageable) {
		boolean todas = filtro.sedes() == null;
		// Una lista vacia en un IN no es portable: si el lector no alcanza ninguna sede, no hay consulta.
		if (!todas && filtro.sedes().isEmpty()) {
			return Page.empty(pageable);
		}
		// Ningun IN vacio: un centinela que no coincide con nada y la bandera que apaga la rama.
		AuditAgendaFilter.EventosDeSede deSede = filtro.eventosDeSede();
		boolean conSede = deSede != null && !deSede.entityIds().isEmpty() && !deSede.eventTypes().isEmpty();
		AuditAgendaFilter.Traslados traslados = filtro.traslados();
		boolean unificar = traslados != null;
		AuditAgendaFilter.TiposPorTexto porTexto = filtro.tiposPorTexto();
		boolean porTipoPropio = porTexto != null && !porTexto.propios().isEmpty();
		boolean porTipoDeCierre = porTexto != null && !porTexto.deCierre().isEmpty();
		return auditEventRepository
				.deAgenda(filtro.organizationId(),
						filtro.memberships().stream().map(String::valueOf).toList(),
						filtro.eventTypes().isEmpty() ? List.of(NINGUNO) : filtro.eventTypes(),
						todas, todas ? List.of(-1L) : filtro.sedes(),
						conSede, conSede ? deSede.entityType() : NINGUNO,
						conSede ? deSede.entityIds() : List.of(-1L),
						conSede ? deSede.eventTypes() : List.of(NINGUNO),
						unificar,
						unificar ? traslados.visible() : NINGUNO,
						unificar ? traslados.cancelacion() : NINGUNO,
						unificar ? traslados.reserva() : NINGUNO,
						// Sin fecha, el rango queda abierto con centinelas: un (:desde is null or ...) le
						// llega a PostgreSQL como un parametro sin tipo que no puede resolver.
						filtro.desde() == null ? DESDE_SIN_LIMITE : filtro.desde(),
						filtro.hasta() == null ? HASTA_SIN_LIMITE : filtro.hasta(),
						TextoDeBusqueda.patronLike(filtro.texto()),
						porTipoPropio, porTipoPropio ? porTexto.propios() : List.of(NINGUNO),
						porTipoDeCierre, porTipoDeCierre ? porTexto.deCierre() : List.of(NINGUNO),
						conOrden(pageable))
				.map(this::resumir);
	}

	@Override
	@Transactional(readOnly = true)
	public List<AuditEventSummary> absorbidasDeTraslados(
			long organizationId, AuditAgendaFilter.Traslados traslados, String entityType,
			java.util.Collection<Long> turnosDeOrigen) {
		if (turnosDeOrigen == null || turnosDeOrigen.isEmpty()) {
			return List.of();
		}
		return auditEventRepository
				.absorbidasDeTraslados(organizationId, traslados.cancelacion(), traslados.reserva(), entityType,
						turnosDeOrigen, turnosDeOrigen.stream().map(String::valueOf).toList())
				.stream().map(this::resumir).toList();
	}

	/** Valor de relleno para un parametro de texto que no aplica: ningun tipo de evento se llama asi. */
	private static final String NINGUNO = "-";

	/** Extremos del rango de fechas cuando el historial no pide uno. */
	private static final Instant DESDE_SIN_LIMITE = Instant.parse("1970-01-01T00:00:00Z");
	private static final Instant HASTA_SIN_LIMITE = Instant.parse("9999-12-31T00:00:00Z");

	/**
	 * El orden de siempre —del hecho mas nuevo al mas viejo— cuando el llamador no pide otro.
	 * Hasta DP-45 vivia en el nombre del metodo derivado ({@code OrderByOccurredAtDesc}).
	 */
	private static Pageable conOrden(Pageable pageable) {
		if (pageable.getSort().isSorted()) {
			return pageable;
		}
		Sort porDefecto = Sort.by(Sort.Direction.DESC, "occurredAt");
		return pageable.isPaged()
				? PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), porDefecto)
				: Pageable.unpaged(porDefecto);
	}

	private static String patron(AuditEventFilter filtro) {
		return TextoDeBusqueda.patronLike(filtro.texto());
	}

	/** El texto como id, si es un numero; si no, {@code null}, que no coincide con nada. */
	private static Long numero(AuditEventFilter filtro) {
		String texto = filtro.texto() == null ? "" : filtro.texto().strip();
		if (texto.isEmpty() || texto.length() > 18 || !texto.chars().allMatch(Character::isDigit)) {
			return null;
		}
		return Long.parseLong(texto);
	}

	/**
	 * Traduce la entity al record del {@code spi}.
	 *
	 * <p>Un {@code details} ilegible no rompe la consulta: se devuelve vacio. Una fila de
	 * auditoria vieja con un JSON que ya no parsea sigue diciendo QUE paso, QUIEN lo hizo y
	 * SOBRE QUE, que es el 90 % de para lo que se consulta; hacer fallar la pagina entera por el
	 * detalle de una fila seria perder lo demas.
	 */
	private AuditEventSummary resumir(AuditEvent event) {
		return new AuditEventSummary(
				event.getId(),
				event.getOrganizationId(),
				event.getConsultorioId(),
				event.getActorAccountId(),
				event.getEventType(),
				event.getEntityType(),
				event.getEntityId(),
				event.getPreviousState(),
				event.getNewState(),
				detalles(event.getDetails()),
				event.getReason(),
				event.getCorrelationId(),
				event.getOccurredAt());
	}

	private Map<String, String> detalles(String json) {
		if (json == null || json.isBlank()) {
			return Map.of();
		}
		try {
			return JSON.readValue(json, MAPA_DE_DETALLES);
		} catch (RuntimeException ilegible) {
			return Map.of();
		}
	}
}
