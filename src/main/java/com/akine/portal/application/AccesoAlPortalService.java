package com.akine.portal.application;

import com.akine.identity.spi.InvitacionAlPortal;
import com.akine.organization.spi.PermissionGuard;
import com.akine.organization.spi.PermissionQuery;
import com.akine.organization.spi.RevocacionDeAccesoDePaciente;
import com.akine.person.spi.ContactoDePersona;
import com.akine.person.spi.ContactoDirectory;
import com.akine.person.spi.IdentidadDelPaciente;
import com.akine.person.spi.PacienteDirectory;
import com.akine.person.spi.PacienteSnapshot;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import com.akine.platform.spi.problem.ProblemType;
import com.akine.portal.application.AccesoAlPortalView.Estado;
import com.akine.portal.application.AccesoAlPortalView.MotivoSinInvitar;
import com.akine.portal.domain.EstadoDeAcceso;
import com.akine.portal.domain.PortalAcceso;
import com.akine.portal.domain.PortalPolitica;
import com.akine.portal.domain.exception.PortalNoEncontradoException;
import com.akine.portal.domain.exception.ReglaDelPortalException;
import com.akine.portal.domain.port.PortalRepositoryPorts;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Invitar, reenviar y revocar el acceso de una persona al portal (diseno §5.3).
 *
 * <p><b>Ningun camino del sistema lanza por una regla de negocio</b> ({@link #invitarSiCorresponde}):
 * lo llaman el alta de un paciente y la invitacion en bloque, dentro de transacciones que no
 * pueden quedar marcadas para revertir por una invitacion que no se pudo mandar. Las reglas se
 * preguntan antes con {@link #impedimento}; recien el camino manual las convierte en 409.
 */
@Service
public class AccesoAlPortalService {

	static final String PACIENTE_MANAGE = "paciente:manage";
	static final String PACIENTE_READ = "paciente:read";

	private final PortalRepositoryPorts.AccesoPort accesos;
	private final ConfiguracionDelPortalService configuracion;
	private final InvitacionAlPortal invitaciones;
	private final RevocacionDeAccesoDePaciente memberships;
	private final PacienteDirectory pacientes;
	private final ContactoDirectory contactos;
	private final IdentidadDelPaciente identidad;
	private final PermissionGuard permissionGuard;
	private final AuditTrail auditTrail;

	public AccesoAlPortalService(PortalRepositoryPorts.AccesoPort accesos,
			ConfiguracionDelPortalService configuracion, InvitacionAlPortal invitaciones,
			RevocacionDeAccesoDePaciente memberships, PacienteDirectory pacientes,
			ContactoDirectory contactos, IdentidadDelPaciente identidad, PermissionGuard permissionGuard,
			AuditTrail auditTrail) {
		this.accesos = accesos;
		this.configuracion = configuracion;
		this.invitaciones = invitaciones;
		this.memberships = memberships;
		this.pacientes = pacientes;
		this.contactos = contactos;
		this.identidad = identidad;
		this.permissionGuard = permissionGuard;
		this.auditTrail = auditTrail;
	}

	// =================================================================================
	// Desde la ficha de la persona
	// =================================================================================

	@Transactional
	public AccesoAlPortalView estado(OperatingActor actor, long personaId) {
		long org = exigir(actor, PACIENTE_READ);
		exigirPersona(org, personaId);
		vivo(org, personaId);
		return vista(org, personaId);
	}

	/**
	 * El acceso no revocado de la persona, con una correccion: si quedo INVITADO pero la invitacion
	 * ya no espera respuesta (el paciente la rechazo, o alguien la cancelo desde identity), se da por
	 * terminado. Sin esto la persona quedaba "invitada" para siempre y no se la podia volver a invitar.
	 */
	private Optional<PortalAcceso> vivo(long org, long personaId) {
		Optional<PortalAcceso> acceso = accesos.vivoDeLaPersona(org, personaId);
		if (acceso.isPresent() && acceso.get().getEstado() == EstadoDeAcceso.INVITADO
				&& acceso.get().getInvitacionId() != null
				&& !invitaciones.siguePendiente(org, acceso.get().getInvitacionId())) {
			PortalAcceso trabado = acceso.get();
			trabado.revocar(trabado.getInvitadoPorAccountId(), "La invitacion se rechazo o se cancelo", Instant.now());
			accesos.saveAndFlush(trabado);
			return Optional.empty();
		}
		return acceso;
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	public AccesoAlPortalView invitar(OperatingActor actor, long personaId) {
		long org = exigir(actor, PACIENTE_MANAGE);
		exigirPersona(org, personaId);
		if (vivo(org, personaId).isPresent()) {
			throw ReglaDelPortalException.conflicto(ProblemType.PORTAL_ACCESO_EXISTENTE,
					"Ya tiene acceso", "La persona ya fue invitada o ya tiene acceso al portal.");
		}
		Optional<MotivoSinInvitar> motivo = impedimento(org, personaId);
		if (motivo.isPresent()) {
			throw rechazo(motivo.get());
		}
		emitir(org, personaId, actor.accountId());
		return vista(org, personaId);
	}

	@Transactional
	public AccesoAlPortalView reenviar(OperatingActor actor, long personaId) {
		long org = exigir(actor, PACIENTE_MANAGE);
		PortalAcceso acceso = vivo(org, personaId)
				.filter(a -> a.getEstado() == EstadoDeAcceso.INVITADO)
				.orElseThrow(() -> new PortalNoEncontradoException("La persona no tiene una invitacion pendiente"));
		invitaciones.reenviar(org, acceso.getInvitacionId(), actor.accountId());
		acceso.reinvitar(acceso.getInvitacionId(), actor.accountId(), Instant.now());
		accesos.saveAndFlush(acceso);
		auditar(org, personaId, actor.accountId(), AuditEvents.PORTAL_ACCESO_REENVIADO, null, null);
		return vista(org, personaId);
	}

	@Transactional
	public AccesoAlPortalView revocar(OperatingActor actor, long personaId, String motivo) {
		long org = exigir(actor, PACIENTE_MANAGE);
		if (motivo == null || motivo.isBlank()) {
			throw new com.akine.portal.domain.exception.PortalDatosInvalidosException(
					"Revocar el acceso al portal exige un motivo");
		}
		PortalAcceso acceso = accesos.vivoDeLaPersona(org, personaId)
				.orElseThrow(() -> new PortalNoEncontradoException("La persona no tiene acceso al portal"));
		revocar(acceso, actor.accountId(), motivo.strip());
		return vista(org, personaId);
	}

	// =================================================================================
	// Desde el sistema: alta de paciente, baja, invitacion en bloque
	// =================================================================================

	/** Que resulto de intentar invitar sin lanzar. */
	public enum Resultado { INVITADO, YA_TENIA_ACCESO, SIN_EMAIL, SIN_DOCUMENTO, OTRO }

	/**
	 * Invita si se puede y devuelve por que no si no se puede. Nunca lanza por una regla.
	 */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public Resultado invitarSiCorresponde(long organizationId, long personaId, long actorAccountId) {
		if (vivo(organizationId, personaId).isPresent()) {
			return Resultado.YA_TENIA_ACCESO;
		}
		Optional<MotivoSinInvitar> motivo = impedimento(organizationId, personaId);
		if (motivo.isPresent()) {
			return switch (motivo.get()) {
				case SIN_EMAIL -> Resultado.SIN_EMAIL;
				case SIN_DOCUMENTO -> Resultado.SIN_DOCUMENTO;
				default -> Resultado.OTRO;
			};
		}
		emitir(organizationId, personaId, actorAccountId);
		return Resultado.INVITADO;
	}

	/** El perfil de paciente se dio de baja: el acceso se revoca. Nunca lanza por una regla. */
	@Transactional
	public void revocarPorBajaDelPerfil(long organizationId, long personaId, long actorAccountId, String motivo) {
		accesos.vivoDeLaPersona(organizationId, personaId).ifPresent(acceso -> revocar(acceso, actorAccountId,
				"Perfil de paciente dado de baja" + (motivo == null || motivo.isBlank() ? "" : ": " + motivo.strip())));
	}

	// =================================================================================

	private void emitir(long org, long personaId, long actorAccountId) {
		String email = emailDe(org, personaId).orElseThrow();
		long invitacionId = invitaciones.emitir(org, email, actorAccountId);
		accesos.saveAndFlush(PortalAcceso.invitar(org, personaId, email.strip().toLowerCase(Locale.ROOT),
				invitacionId, actorAccountId, Instant.now()));
		auditar(org, personaId, actorAccountId, AuditEvents.PORTAL_ACCESO_INVITADO, null, EstadoDeAcceso.INVITADO.name());
	}

	void revocar(PortalAcceso acceso, long actorAccountId, String motivo) {
		long org = acceso.getOrganizationId();
		EstadoDeAcceso anterior = acceso.getEstado();
		if (anterior == EstadoDeAcceso.INVITADO && acceso.getInvitacionId() != null) {
			invitaciones.cancelar(org, acceso.getInvitacionId(), actorAccountId, motivo);
		}
		if (anterior == EstadoDeAcceso.ACTIVO) {
			memberships.revocar(org, acceso.getMembershipId(), actorAccountId, motivo);
		}
		acceso.revocar(actorAccountId, motivo, Instant.now());
		accesos.saveAndFlush(acceso);
		auditar(org, acceso.getPersonaId(), actorAccountId, AuditEvents.PORTAL_ACCESO_REVOCADO, anterior.name(),
				EstadoDeAcceso.REVOCADO.name(), motivo);
	}

	/** Por que no se puede invitar a esta persona hoy; vacio si se puede. */
	Optional<MotivoSinInvitar> impedimento(long org, long personaId) {
		PortalPolitica politica = configuracion.politicaDe(org);
		if (!politica.isHabilitado()) {
			return Optional.of(MotivoSinInvitar.PORTAL_APAGADO);
		}
		if (pacientes.find(org, personaId).filter(PacienteSnapshot::esPacienteVigente).isEmpty()) {
			return Optional.of(MotivoSinInvitar.SIN_PERFIL);
		}
		Optional<String> email = emailDe(org, personaId);
		if (email.isEmpty()) {
			return Optional.of(MotivoSinInvitar.SIN_EMAIL);
		}
		if (!identidad.tieneDocumento(org, personaId)) {
			return Optional.of(MotivoSinInvitar.SIN_DOCUMENTO);
		}
		return invitaciones.impedimento(org, email.get()).map(i -> switch (i) {
			case YA_VINCULADO -> MotivoSinInvitar.YA_ES_COLABORADOR;
			case INVITACION_PENDIENTE -> MotivoSinInvitar.INVITACION_PENDIENTE;
		});
	}

	private Optional<String> emailDe(long org, long personaId) {
		return Optional.ofNullable(contactos.findAll(org, List.of(personaId)).get(personaId))
				.map(ContactoDePersona::email)
				.filter(e -> !e.isBlank());
	}

	private AccesoAlPortalView vista(long org, long personaId) {
		Optional<PortalAcceso> ultimo = accesos.ultimoDeLaPersona(org, personaId);
		if (ultimo.isEmpty() || ultimo.get().getEstado() == EstadoDeAcceso.REVOCADO) {
			MotivoSinInvitar motivo = impedimento(org, personaId).orElse(null);
			return ultimo.map(a -> new AccesoAlPortalView(Estado.REVOCADO, a.getEmailNormalizado(), a.getInvitadoEn(),
							a.getActivoDesde(), a.getRevocadoEn(), a.getRevocadoMotivo(), motivo))
					.orElseGet(() -> new AccesoAlPortalView(Estado.SIN_INVITAR, emailDe(org, personaId).orElse(null),
							null, null, null, null, motivo));
		}
		PortalAcceso a = ultimo.get();
		Estado estado = a.getEstado() == EstadoDeAcceso.ACTIVO ? Estado.ACTIVO : Estado.INVITADO;
		return new AccesoAlPortalView(estado, a.getEmailNormalizado(), a.getInvitadoEn(), a.getActivoDesde(),
				null, null, null);
	}

	private static ReglaDelPortalException rechazo(MotivoSinInvitar motivo) {
		return switch (motivo) {
			case PORTAL_APAGADO -> ReglaDelPortalException.conflicto(ProblemType.PORTAL_APAGADO,
					"Portal apagado", "El centro no tiene el portal del paciente habilitado.");
			case SIN_PERFIL -> ReglaDelPortalException.conflicto(ProblemType.PERSONA_SIN_PERFIL_PACIENTE,
					"No es paciente", "La persona no tiene un perfil de paciente vigente.");
			case SIN_EMAIL -> ReglaDelPortalException.conflicto(ProblemType.PORTAL_SIN_EMAIL,
					"Sin correo", "Carga el correo de la persona para poder invitarla.");
			case SIN_DOCUMENTO -> ReglaDelPortalException.conflicto(ProblemType.PORTAL_SIN_DOCUMENTO,
					"Sin documento", "Carga el documento de la persona: se lo pedimos al aceptar.");
			case YA_ES_COLABORADOR -> ReglaDelPortalException.conflicto(ProblemType.PORTAL_YA_ES_COLABORADOR,
					"Correo ya vinculado", "Ese correo ya tiene acceso a este centro.");
			case INVITACION_PENDIENTE -> ReglaDelPortalException.conflicto(ProblemType.PORTAL_ACCESO_EXISTENTE,
					"Invitacion pendiente", "Ya hay una invitacion pendiente para ese correo en este centro.");
		};
	}

	private long exigir(OperatingActor actor, String permiso) {
		if (actor.contextOrganizationId() == null) {
			throw new AccessDeniedException("La operacion requiere un contexto de trabajo activo");
		}
		permissionGuard.requirePermission(new PermissionQuery(actor.accountId(), permiso,
				actor.contextOrganizationId(), actor.consultorioId(), null, Instant.now()));
		return actor.contextOrganizationId();
	}

	private void exigirPersona(long org, long personaId) {
		if (pacientes.find(org, personaId).isEmpty()) {
			throw new PortalNoEncontradoException("La persona no existe");
		}
	}

	private void auditar(long org, long personaId, long actor, String evento, String antes, String despues) {
		auditar(org, personaId, actor, evento, antes, despues, null);
	}

	private void auditar(long org, long personaId, long actor, String evento, String antes, String despues,
			String motivo) {
		auditTrail.record(new AuditEntry(org, null, actor, evento, AuditEvents.ENTITY_PERSONA, personaId, antes,
				despues, Map.of(), motivo, AuditEvents.correlationId(), Instant.now()));
	}
}
