package com.akine.person.application;

import com.akine.organization.spi.PermissionDecision;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionGuard;
import com.akine.person.domain.AdjuntoAdministrativo;
import com.akine.person.domain.Autorizacion;
import com.akine.person.domain.DocumentoDePrestacion;
import com.akine.person.domain.OrdenMedica;
import com.akine.person.domain.exception.AdjuntoInactivoException;
import com.akine.person.domain.exception.AdjuntoNotAccessibleException;
import com.akine.person.domain.exception.AutorizacionNotAccessibleException;
import com.akine.person.domain.exception.OrdenNotAccessibleException;
import com.akine.person.domain.exception.PersonaNotAccessibleException;
import com.akine.person.domain.port.PersonRepositoryPorts.AdjuntoRepositoryPort;
import com.akine.person.domain.port.PersonRepositoryPorts.AutorizacionRepositoryPort;
import com.akine.person.domain.port.PersonRepositoryPorts.DocumentoDePrestacionRepositoryPort;
import com.akine.person.domain.port.PersonRepositoryPorts.OrdenMedicaRepositoryPort;
import com.akine.person.domain.port.PersonRepositoryPorts.PersonaRepositoryPort;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * El documento oficial de una prestacion (RQ-REC-09..13).
 *
 * <p>El paciente llega con un papel de su obra social —orden, autorizacion, bono, planilla— y
 * quien lo recibe lo sube <b>en un paso</b>, pegado al turno o a la sesion. El archivo se guarda
 * una sola vez, por {@link AdjuntoService}, y por eso tambien aparece entre los documentos del
 * paciente. Aca vive el vinculo.
 *
 * <p>Que falte el documento avisa y nunca bloquea: ninguna regla de este servicio corta un turno,
 * una sesion ni una liquidacion.
 *
 * <p>Quien puede: ver {@link AutorizacionDeDocumentoDePrestacion}.
 *
 * <p>{@code turnoId} y {@code sesionId} se guardan como llegan. Son de otros modulos y validarlos
 * cerraria un ciclo (scheduling y encounter ya dependen de person). Una fila con un id que no
 * existe no le muestra nada a nadie: todo se lee por organizacion y persona.
 */
@Service
public class DocumentoDePrestacionService {

	private static final Logger log = LoggerFactory.getLogger(DocumentoDePrestacionService.class);

	private final PersonaRepositoryPort personas;
	private final DocumentoDePrestacionRepositoryPort documentos;
	private final AdjuntoRepositoryPort adjuntos;
	private final OrdenMedicaRepositoryPort ordenes;
	private final AutorizacionRepositoryPort autorizaciones;
	private final AdjuntoService adjuntoService;
	private final PermissionEvaluator permissionEvaluator;
	private final PermissionGuard permissionGuard;
	private final AuditTrail auditTrail;
	private final PersonSupportAccessAuditor supportAccessAuditor;
	private final TransactionTemplate transaccion;

	@SuppressWarnings("checkstyle:ParameterNumber")
	public DocumentoDePrestacionService(
			PersonaRepositoryPort personas,
			DocumentoDePrestacionRepositoryPort documentos,
			AdjuntoRepositoryPort adjuntos,
			OrdenMedicaRepositoryPort ordenes,
			AutorizacionRepositoryPort autorizaciones,
			AdjuntoService adjuntoService,
			PermissionEvaluator permissionEvaluator,
			PermissionGuard permissionGuard,
			AuditTrail auditTrail,
			PersonSupportAccessAuditor supportAccessAuditor,
			PlatformTransactionManager transactionManager) {

		this.personas = personas;
		this.documentos = documentos;
		this.adjuntos = adjuntos;
		this.ordenes = ordenes;
		this.autorizaciones = autorizaciones;
		this.adjuntoService = adjuntoService;
		this.permissionEvaluator = permissionEvaluator;
		this.permissionGuard = permissionGuard;
		this.auditTrail = auditTrail;
		this.supportAccessAuditor = supportAccessAuditor;
		this.transaccion = new TransactionTemplate(transactionManager);
	}

	/**
	 * Sube el archivo y lo deja adjunto a la prestacion.
	 *
	 * <p><b>Sin transaccion de afuera</b>, porque la subida de {@link AdjuntoService} lo exige. Son
	 * dos pasos: la subida, que autoriza y valida la orden y la autorizacion antes de escribir
	 * nada; y una transaccion que crea el vinculo, enlaza la orden o la autorizacion que todavia
	 * no tenian documento y audita.
	 *
	 * <p>Es idempotente: el mismo archivo para el mismo turno y sesion devuelve el vinculo que ya
	 * estaba.
	 */
	public DocumentoAlta adjuntar(
			OperatingActor actor, long personaId, DocumentoDePrestacionCommand command) {

		if (command.tipo() == null) {
			throw new IllegalArgumentException("El tipo del documento es obligatorio");
		}
		if (command.turnoId() == null && command.sesionId() == null
				&& command.ordenId() == null && command.autorizacionId() == null) {
			throw new IllegalArgumentException(
					"El documento se adjunta a un turno, una sesion, una orden o una autorizacion");
		}

		PermissionDecision[] decision = new PermissionDecision[1];
		AdjuntoService.AdjuntoAlta alta = adjuntoService.subir(
				actor,
				personaId,
				new AdjuntoAltaCommand(
						command.tipo().categoria(),
						command.titulo(),
						command.nombreArchivo(),
						command.contentTypeDeclarado(),
						command.contenido()),
				() -> {
					decision[0] = AutorizacionDeDocumentoDePrestacion.exigirCarga(
							permissionEvaluator, permissionGuard, actor,
							"Adjuntar documento de prestacion");
					// Antes de escribir el archivo: una orden ajena no deja un adjunto suelto.
					long organizationId = actor.contextOrganizationId();
					if (command.ordenId() != null) {
						cargarOrden(organizationId, personaId, command.ordenId());
					}
					if (command.autorizacionId() != null) {
						cargarAutorizacion(organizationId, personaId, command.autorizacionId());
					}
					return decision[0];
				});

		return transaccion.execute(estado ->
				vincular(actor, personaId, command, alta.adjunto().id(), decision[0]));
	}

	private DocumentoAlta vincular(
			OperatingActor actor,
			long personaId,
			DocumentoDePrestacionCommand command,
			long adjuntoId,
			PermissionDecision decision) {

		long organizationId = actor.contextOrganizationId();
		AdjuntoAdministrativo adjunto = adjuntos
				.buscarDeLaPersona(organizationId, personaId, adjuntoId)
				.orElseThrow(() -> new AdjuntoNotAccessibleException(adjuntoId));

		DocumentoDePrestacion existente = documentos
				.activosDeLaPersona(organizationId, personaId)
				.stream()
				.filter(d -> d.getAdjuntoId().equals(adjuntoId)
						&& d.esDe(command.turnoId(), command.sesionId()))
				.findFirst()
				.orElse(null);
		if (existente != null) {
			return new DocumentoAlta(DocumentoDePrestacionView.de(existente, adjunto), false);
		}

		Instant ahora = Instant.now();
		DocumentoDePrestacion guardado = documentos.save(new DocumentoDePrestacion(
				organizationId,
				personaId,
				adjuntoId,
				command.tipo(),
				command.turnoId(),
				command.sesionId(),
				command.ordenId(),
				command.autorizacionId(),
				actor.accountId(),
				ahora));

		Map<String, String> detalles = new LinkedHashMap<>();
		detalles.put("tipo", command.tipo().name());
		detalles.put("adjuntoId", String.valueOf(adjuntoId));
		ponerSiHay(detalles, "turnoId", command.turnoId());
		ponerSiHay(detalles, "sesionId", command.sesionId());
		ponerSiHay(detalles, "ordenId", command.ordenId());
		ponerSiHay(detalles, "autorizacionId", command.autorizacionId());

		// La orden o la autorizacion que todavia no tenian documento quedan con este. Una que ya
		// tenia el suyo, o que esta dada de baja, no se toca.
		if (command.ordenId() != null) {
			OrdenMedica orden = cargarOrden(organizationId, personaId, command.ordenId());
			if (orden.isActive() && orden.getAdjuntoId() == null) {
				orden.vincularDocumento(adjuntoId);
				ordenes.save(orden);
				detalles.put("ordenVinculada", "true");
			}
		}
		if (command.autorizacionId() != null) {
			Autorizacion autorizacion =
					cargarAutorizacion(organizationId, personaId, command.autorizacionId());
			if (autorizacion.isActive() && autorizacion.getAdjuntoId() == null) {
				autorizacion.vincularDocumento(adjuntoId);
				autorizaciones.save(autorizacion);
				detalles.put("autorizacionVinculada", "true");
			}
		}

		auditar(AuditEvents.DOCUMENTO_PRESTACION_ATTACHED, guardado, actor, detalles, null, ahora);
		registrarSoporte(decision, actor, guardado, ahora, "Adjuntar documento de prestacion");

		log.info("Documento de prestacion adjuntado: documentoId={} personaId={} tipo={}",
				guardado.getId(), personaId, command.tipo());
		return new DocumentoAlta(DocumentoDePrestacionView.de(guardado, adjunto), true);
	}

	/**
	 * Los documentos vigentes de la persona para ese turno <b>o</b> esa sesion. Sin ninguno de los
	 * dos filtros, todos los de la persona.
	 */
	@Transactional(readOnly = true)
	public List<DocumentoDePrestacionView> listar(
			OperatingActor actor, long personaId, Long turnoId, Long sesionId) {

		AutorizacionDeDocumentoDePrestacion.exigirLectura(
				permissionEvaluator, permissionGuard, actor, "Listar documentos de prestacion");
		long organizationId = actor.contextOrganizationId();
		exigirPersona(organizationId, personaId);

		List<DocumentoDePrestacion> filas = documentos
				.activosDeLaPersona(organizationId, personaId)
				.stream()
				.filter(d -> (turnoId == null && sesionId == null)
						|| (turnoId != null && turnoId.equals(d.getTurnoId()))
						|| (sesionId != null && sesionId.equals(d.getSesionId())))
				.toList();
		if (filas.isEmpty()) {
			return List.of();
		}

		Map<Long, AdjuntoAdministrativo> porId = adjuntos
				.buscarVariosDeLaPersona(organizationId, personaId,
						filas.stream().map(DocumentoDePrestacion::getAdjuntoId).distinct().toList())
				.stream()
				.collect(Collectors.toMap(AdjuntoAdministrativo::getId, Function.identity()));

		return filas.stream()
				.map(d -> DocumentoDePrestacionView.de(d, porId.get(d.getAdjuntoId())))
				.toList();
	}

	/**
	 * El archivo de un documento de prestacion. Se audita como cualquier descarga de adjunto
	 * ({@code ADJUNTO_DOWNLOADED}), y por eso la transaccion no es de solo lectura.
	 */
	@Transactional
	public ContenidoDeAdjunto contenido(OperatingActor actor, long personaId, long documentoId) {
		AutorizacionDeDocumentoDePrestacion.exigirLectura(
				permissionEvaluator, permissionGuard, actor, "Descargar documento de prestacion");
		long organizationId = actor.contextOrganizationId();
		exigirPersona(organizationId, personaId);

		DocumentoDePrestacion documento = cargar(organizationId, personaId, documentoId);
		if (!documento.isVigente()) {
			// El vinculo se quito: por aca ya no se llega. El adjunto sigue en el legajo.
			throw new AdjuntoNotAccessibleException(documentoId);
		}
		return adjuntoService.entregarContenido(
				organizationId, actor, personaId, documento.getAdjuntoId());
	}

	/**
	 * Quita el documento de la prestacion, con motivo. <b>Solo el vinculo</b>: el adjunto queda en
	 * el legajo del paciente y se da de baja, si corresponde, desde ahi.
	 */
	@Transactional
	public DocumentoDePrestacionView darDeBaja(
			OperatingActor actor,
			long personaId,
			long documentoId,
			String motivo,
			long expectedVersion) {

		PermissionDecision decision = AutorizacionDeDocumentoDePrestacion.exigirCarga(
				permissionEvaluator, permissionGuard, actor, "Quitar documento de prestacion");
		if (motivo == null || motivo.isBlank()) {
			throw new IllegalArgumentException(
					"Quitar el documento de una prestacion exige un motivo declarado");
		}
		long organizationId = actor.contextOrganizationId();
		exigirPersona(organizationId, personaId);

		DocumentoDePrestacion documento = cargar(organizationId, personaId, documentoId);
		if (!documento.isVigente()) {
			throw new AdjuntoInactivoException(documentoId);
		}
		if (documento.getVersion() != expectedVersion) {
			// GlobalExceptionHandler lo mapea a 409 concurrent-modification (DP-21).
			throw new OptimisticLockingFailureException(
					"El documento fue modificado por otra operacion");
		}

		Instant ahora = Instant.now();
		documento.deactivate(ahora, motivo);
		DocumentoDePrestacion guardado = documentos.save(documento);

		auditar(AuditEvents.DOCUMENTO_PRESTACION_REMOVED, guardado, actor,
				Map.of("adjuntoId", String.valueOf(guardado.getAdjuntoId())), motivo.strip(), ahora);
		registrarSoporte(decision, actor, guardado, ahora, "Quitar documento de prestacion");

		log.info("Documento de prestacion quitado: documentoId={} personaId={}",
				documentoId, personaId);
		return DocumentoDePrestacionView.de(guardado, adjuntos
				.buscarDeLaPersona(organizationId, personaId, guardado.getAdjuntoId())
				.orElse(null));
	}

	// =================================================================================
	// Invariantes y utilidades
	// =================================================================================

	private void exigirPersona(long organizationId, long personaId) {
		personas.findByIdAndOrganizationId(personaId, organizationId)
				.orElseThrow(() -> new PersonaNotAccessibleException(personaId));
	}

	private DocumentoDePrestacion cargar(long organizationId, long personaId, long documentoId) {
		// Reusa el 404 del adjunto: para quien llama, el documento ES el adjunto de la prestacion.
		return documentos.buscarDeLaPersona(organizationId, personaId, documentoId)
				.orElseThrow(() -> new AdjuntoNotAccessibleException(documentoId));
	}

	private OrdenMedica cargarOrden(long organizationId, long personaId, long ordenId) {
		return ordenes.findByIdAndOrganizationIdAndPersonaId(ordenId, organizationId, personaId)
				.orElseThrow(() -> new OrdenNotAccessibleException(ordenId));
	}

	private Autorizacion cargarAutorizacion(
			long organizationId, long personaId, long autorizacionId) {
		return autorizaciones
				.findByIdAndOrganizationIdAndPersonaId(autorizacionId, organizationId, personaId)
				.orElseThrow(() -> new AutorizacionNotAccessibleException(autorizacionId));
	}

	private static void ponerSiHay(Map<String, String> detalles, String clave, Long valor) {
		if (valor != null) {
			detalles.put(clave, String.valueOf(valor));
		}
	}

	private void auditar(
			String eventType,
			DocumentoDePrestacion documento,
			OperatingActor actor,
			Map<String, String> detalles,
			String motivo,
			Instant ahora) {

		auditTrail.record(new AuditEntry(
				documento.getOrganizationId(),
				// La sede SI viaja: el documento se adjunta desde un turno o una sesion de esa sede.
				actor.consultorioId(),
				actor.accountId(),
				eventType,
				AuditEvents.ENTITY_DOCUMENTO_PRESTACION,
				documento.getId(),
				null,
				null,
				detalles,
				motivo,
				AuditEvents.correlationId(),
				ahora));
	}

	private void registrarSoporte(
			PermissionDecision decision,
			OperatingActor actor,
			DocumentoDePrestacion documento,
			Instant ahora,
			String operacion) {

		if (decision == null || !decision.viaSupportAccess()) {
			return;
		}
		supportAccessAuditor.record(new AuditEntry(
				documento.getOrganizationId(),
				actor.consultorioId(),
				actor.accountId(),
				"SUPPORT_ACCESS_USED",
				AuditEvents.ENTITY_DOCUMENTO_PRESTACION,
				documento.getId(),
				null,
				null,
				Map.of("operacion", operacion),
				null,
				AuditEvents.correlationId(),
				ahora));
	}

	/** Un documento y si este pedido lo ADJUNTO o ya estaba: lo que separa el 201 del 200. */
	public record DocumentoAlta(DocumentoDePrestacionView documento, boolean creado) {
	}
}
