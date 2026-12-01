package com.akine.person.application;

import com.akine.organization.spi.DenialKind;
import com.akine.organization.spi.PermissionDecision;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionGuard;
import com.akine.organization.spi.PermissionQuery;
import com.akine.person.domain.AdjuntoAdministrativo;
import com.akine.person.domain.CategoriaAdjunto;
import com.akine.person.domain.DocumentoDePrestacion;
import com.akine.person.domain.OrdenMedica;
import com.akine.person.domain.Persona;
import com.akine.person.domain.TipoDocumento;
import com.akine.person.domain.TipoDocumentoDePrestacion;
import com.akine.person.domain.port.AdjuntoStoragePort;
import com.akine.person.domain.port.PersonRepositoryPorts.AdjuntoRepositoryPort;
import com.akine.person.domain.port.PersonRepositoryPorts.AutorizacionRepositoryPort;
import com.akine.person.domain.port.PersonRepositoryPorts.DocumentoDePrestacionRepositoryPort;
import com.akine.person.domain.port.PersonRepositoryPorts.OrdenMedicaRepositoryPort;
import com.akine.person.domain.port.PersonRepositoryPorts.PersonaRepositoryPort;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * El documento de una prestacion: se adjunta en un paso, enlaza la orden que no tenia documento,
 * es idempotente y lo puede subir el profesional sin permisos de padron.
 *
 * <p>La subida corre contra un {@link AdjuntoService} real con sus puertos simulados, para que la
 * regla de autorizacion que este servicio le pasa se evalue donde se evalua en produccion.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("DocumentoDePrestacionService")
class DocumentoDePrestacionServiceTest {

	private static final long ACCOUNT_ID = 40L;
	private static final long ORG_ID = 10L;
	private static final long SEDE_ID = 20L;
	private static final long PERSONA_ID = 500L;
	private static final long ADJUNTO_ID = 700L;
	private static final long DOCUMENTO_ID = 900L;
	private static final long ORDEN_ID = 51L;
	private static final long TURNO_ID = 880L;

	private static final byte[] UN_PDF = "%PDF-1.7\norden sintetica"
			.getBytes(StandardCharsets.US_ASCII);

	@Mock
	private PersonaRepositoryPort personas;

	@Mock
	private DocumentoDePrestacionRepositoryPort documentos;

	@Mock
	private AdjuntoRepositoryPort adjuntos;

	@Mock
	private OrdenMedicaRepositoryPort ordenes;

	@Mock
	private AutorizacionRepositoryPort autorizaciones;

	@Mock
	private AdjuntoStoragePort storage;

	@Mock
	private PermissionEvaluator permissionEvaluator;

	@Mock
	private PermissionGuard permissionGuard;

	@Mock
	private AuditTrail auditTrail;

	@Mock
	private PersonSupportAccessAuditor supportAccessAuditor;

	@Mock
	private AdjuntoEscrituraAparte escrituraAparte;

	private DocumentoDePrestacionService service;

	/** Los permisos que tiene quien opera en cada caso. */
	private final Set<String> permisos = new HashSet<>();

	private final List<DocumentoDePrestacion> guardados = new ArrayList<>();

	private final OperatingActor actor = new OperatingActor(ACCOUNT_ID, false, ORG_ID, SEDE_ID);

	@BeforeEach
	void setUp() {
		PlatformTransactionManager transacciones = mock(PlatformTransactionManager.class);
		AdjuntoService adjuntoService = new AdjuntoService(personas, adjuntos, storage,
				permissionGuard, auditTrail, supportAccessAuditor, escrituraAparte, transacciones);
		service = new DocumentoDePrestacionService(personas, documentos, adjuntos, ordenes,
				autorizaciones, adjuntoService, permissionEvaluator, permissionGuard, auditTrail,
				supportAccessAuditor, transacciones);

		given(permissionEvaluator.evaluate(any())).willAnswer(i -> {
			PermissionQuery consulta = i.getArgument(0);
			return permisos.contains(consulta.permissionCode())
					? PermissionDecision.concedida("CONSULTORIO", false)
					: PermissionDecision.rechazada(DenialKind.NO_PERMISSION);
		});
		// Sin ninguno de los tres, el guard corta como en produccion.
		given(permissionGuard.requirePermission(any()))
				.willThrow(new AccessDeniedException("sin permiso"));

		given(personas.findByIdAndOrganizationId(PERSONA_ID, ORG_ID))
				.willReturn(Optional.of(persona()));
		given(storage.tamanoMaximo()).willReturn(10L * 1024 * 1024);
		given(adjuntos.buscarVigentePorChecksum(any(), any(), anyString()))
				.willReturn(Optional.empty());
		given(escrituraAparte.insertar(any())).willAnswer(i -> {
			AdjuntoAdministrativo adjunto = i.getArgument(0);
			ReflectionTestUtils.setField(adjunto, "id", ADJUNTO_ID);
			given(adjuntos.buscarDeLaPersona(ORG_ID, PERSONA_ID, ADJUNTO_ID))
					.willReturn(Optional.of(adjunto));
			given(adjuntos.buscarVigentePorChecksum(any(), any(), anyString()))
					.willReturn(Optional.of(adjunto));
			return adjunto;
		});
		given(documentos.save(any())).willAnswer(i -> {
			DocumentoDePrestacion documento = i.getArgument(0);
			if (documento.getId() == null) {
				ReflectionTestUtils.setField(documento, "id", DOCUMENTO_ID);
				guardados.add(documento);
			}
			return documento;
		});
		given(documentos.activosDeLaPersona(ORG_ID, PERSONA_ID)).willAnswer(i ->
				guardados.stream().filter(DocumentoDePrestacion::isVigente).toList());
		given(documentos.buscarDeLaPersona(ORG_ID, PERSONA_ID, DOCUMENTO_ID)).willAnswer(i ->
				guardados.stream().findFirst());
	}

	@Test
	@DisplayName("adjuntar crea el vinculo, guarda el archivo como ORDEN_MEDICA y enlaza la orden "
			+ "que no tenia documento")
	void adjunta_y_enlaza_la_orden() {
		permisos.add("turno:manage");
		OrdenMedica orden = orden();
		given(ordenes.findByIdAndOrganizationIdAndPersonaId(ORDEN_ID, ORG_ID, PERSONA_ID))
				.willReturn(Optional.of(orden));

		DocumentoDePrestacionService.DocumentoAlta alta =
				service.adjuntar(actor, PERSONA_ID, comando(ORDEN_ID));

		assertThat(alta.creado()).isTrue();
		assertThat(alta.documento().tipo()).isEqualTo("ORDEN");
		assertThat(alta.documento().oficial()).isTrue();
		assertThat(alta.documento().adjuntoId()).isEqualTo(ADJUNTO_ID);
		assertThat(alta.documento().turnoId()).isEqualTo(TURNO_ID);
		assertThat(alta.documento().nombreArchivo()).isEqualTo("orden.pdf");
		assertThat(alta.documento().contentType()).isEqualTo("application/pdf");

		ArgumentCaptor<AdjuntoAdministrativo> subido =
				ArgumentCaptor.forClass(AdjuntoAdministrativo.class);
		verify(escrituraAparte).insertar(subido.capture());
		assertThat(subido.getValue().getCategoria()).isEqualTo(CategoriaAdjunto.ORDEN_MEDICA);

		assertThat(orden.getAdjuntoId()).isEqualTo(ADJUNTO_ID);
		verify(ordenes).save(orden);

		ArgumentCaptor<AuditEntry> auditoria = ArgumentCaptor.forClass(AuditEntry.class);
		verify(auditTrail, times(2)).record(auditoria.capture());
		assertThat(auditoria.getAllValues()).extracting(AuditEntry::eventType)
				.containsExactly("ADJUNTO_UPLOADED", "DOCUMENTO_PRESTACION_ATTACHED");
	}

	@Test
	@DisplayName("una orden que ya tenia su documento no se pisa")
	void no_pisa_el_documento_de_la_orden() {
		permisos.add("paciente:manage");
		OrdenMedica orden = orden();
		orden.vincularDocumento(1L);
		given(ordenes.findByIdAndOrganizationIdAndPersonaId(ORDEN_ID, ORG_ID, PERSONA_ID))
				.willReturn(Optional.of(orden));

		service.adjuntar(actor, PERSONA_ID, comando(ORDEN_ID));

		assertThat(orden.getAdjuntoId()).isEqualTo(1L);
		verify(ordenes, never()).save(any());
	}

	@Test
	@DisplayName("adjuntar dos veces el mismo archivo al mismo turno devuelve el que ya estaba")
	void adjuntar_es_idempotente() {
		permisos.add("turno:manage");

		DocumentoDePrestacionService.DocumentoAlta primera =
				service.adjuntar(actor, PERSONA_ID, comando(null));
		DocumentoDePrestacionService.DocumentoAlta segunda =
				service.adjuntar(actor, PERSONA_ID, comando(null));

		assertThat(primera.creado()).isTrue();
		assertThat(segunda.creado()).isFalse();
		assertThat(segunda.documento().id()).isEqualTo(primera.documento().id());
		verify(documentos, times(1)).save(any());
		verify(storage, times(1)).guardar(anyString(), any());
	}

	@Test
	@DisplayName("el profesional adjunta con sesion:register solo; sin ninguno de los tres permisos "
			+ "se rechaza y no se escribe nada")
	void permisos_de_carga() {
		permisos.add("sesion:register");

		assertThat(service.adjuntar(actor, PERSONA_ID, comando(null)).creado()).isTrue();

		permisos.clear();
		guardados.clear();

		assertThatThrownBy(() -> service.adjuntar(actor, PERSONA_ID, comando(null)))
				.isInstanceOf(AccessDeniedException.class);
		verify(documentos, times(1)).save(any());
		verify(escrituraAparte, times(1)).insertar(any());
	}

	@Test
	@DisplayName("quitar el documento exige motivo y deja el adjunto en el legajo")
	void la_baja_exige_motivo() {
		permisos.add("turno:manage");
		service.adjuntar(actor, PERSONA_ID, comando(null));

		assertThatThrownBy(() -> service.darDeBaja(actor, PERSONA_ID, DOCUMENTO_ID, "  ", 0L))
				.isInstanceOf(IllegalArgumentException.class);
		assertThat(guardados.get(0).isVigente()).isTrue();

		DocumentoDePrestacionView quitado =
				service.darDeBaja(actor, PERSONA_ID, DOCUMENTO_ID, "turno equivocado", 0L);

		assertThat(quitado.id()).isEqualTo(DOCUMENTO_ID);
		assertThat(guardados.get(0).isVigente()).isFalse();
		assertThat(guardados.get(0).getDeactivationReason()).isEqualTo("turno equivocado");
		// Solo se guarda el vinculo: el adjunto no se toca.
		verify(adjuntos, never()).save(any());
	}

	private static DocumentoDePrestacionCommand comando(Long ordenId) {
		return new DocumentoDePrestacionCommand(TipoDocumentoDePrestacion.ORDEN, "Orden de kinesio",
				"orden.pdf", "application/pdf", UN_PDF, TURNO_ID, null, ordenId, null);
	}

	private static Persona persona() {
		Persona persona = new Persona(ORG_ID, TipoDocumento.DNI, "27888999", "Perez", "Ana",
				null, null, null, null);
		ReflectionTestUtils.setField(persona, "id", PERSONA_ID);
		return persona;
	}

	private static OrdenMedica orden() {
		LocalDate enero = LocalDate.of(2026, 1, 1);
		OrdenMedica orden = new OrdenMedica(ORG_ID, PERSONA_ID, SEDE_ID, null, "OM-1",
				"Dra. Sintetica", "MP 1", enero, "Kinesiologia", 10, enero,
				LocalDate.of(2026, 12, 31), null);
		ReflectionTestUtils.setField(orden, "id", ORDEN_ID);
		return orden;
	}
}
