package com.akine.organization.application;

import com.akine.organization.domain.IaCredencial;
import com.akine.organization.domain.Organization;
import com.akine.organization.domain.exception.ClaveDeAnthropicInvalidaException;
import com.akine.organization.domain.exception.ClaveDeIaNoCargadaException;
import com.akine.organization.domain.exception.IaNoIncluidaException;
import com.akine.organization.domain.exception.IaSinWorkspaceException;
import com.akine.organization.domain.port.IaCredencialRepositoryPort;
import com.akine.organization.domain.port.IaWorkspaceRepositoryPort;
import com.akine.organization.domain.port.IaWorkspaceRepositoryPort.Workspace;
import com.akine.organization.domain.port.OrganizationRepositoryPort;
import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.NivelIa;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditEventSummary;
import com.akine.platform.spi.audit.AuditQuery;
import com.akine.platform.spi.audit.AuditTrail;
import com.akine.platform.spi.modelo.agente.AdminDeAnthropic;
import com.akine.platform.spi.modelo.agente.AdminDeAnthropic.ClaveDeWorkspace;
import com.akine.platform.spi.modelo.agente.AdminDeAnthropic.WorkspaceDeAnthropic;
import com.akine.platform.spi.modelo.agente.AdminDeAnthropicException;
import com.akine.platform.spi.modelo.agente.AdminDeAnthropicException.Motivo;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude.VerificacionDeClave;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude.VerificacionDeClave.Resultado;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * La IA integrada operada por la plataforma: workspace, clave con y sin Admin API, modelo, estado y limpieza al dejar
 * de ser incluida. Anthropic (Messages y Admin API) esta simulada: ningun test llama a nadie.
 */
class IaDePlataformaServiceTest {

	private static final long ORG = 7L;
	private static final long ADMIN = 1L;
	private static final String CLAVE = "sk-ant-api03-R2Dsinteticaparatests_abcdefghijklmnopqrstuvwxyzigAA";
	private static final String PISTA = "sk-ant-api03-R2D...igAA";
	private static final String OTRA = "sk-ant-api03-OTRAsinteticaparatests_abcdefghijklmnopqrstuvwxyzzzzz";

	private final IaDelCentroService ia = mock(IaDelCentroService.class);
	private final IaCredencialRepositoryPort credenciales = mock(IaCredencialRepositoryPort.class);
	private final IaWorkspaceRepositoryPort workspaces = mock(IaWorkspaceRepositoryPort.class);
	private final FabricaDeClaude claude = mock(FabricaDeClaude.class);
	private final AdminDeAnthropic admin = mock(AdminDeAnthropic.class);
	private final AuditTrail auditTrail = mock(AuditTrail.class);
	private final AuditQuery auditQuery = mock(AuditQuery.class);
	private final OrganizationRepositoryPort organizaciones = mock(OrganizationRepositoryPort.class);
	private IaDePlataformaService servicio;

	@BeforeEach
	void armar() {
		Organization organizacion = mock(Organization.class);
		when(organizacion.getSlug()).thenReturn("norte");
		when(organizaciones.findByIdAndActiveTrue(ORG)).thenReturn(Optional.of(organizacion));
		when(ia.nivel(ORG)).thenReturn(NivelIa.INTEGRADA);
		when(ia.modeloPorDefecto()).thenReturn("claude-sonnet-5-5");
		when(credenciales.buscar(ORG)).thenReturn(Optional.empty());
		when(workspaces.buscar(ORG)).thenReturn(Optional.empty());
		when(claude.verificar(anyString(), anyString(), any()))
				.thenReturn(new VerificacionDeClave(Resultado.VALIDA, "ok"));
		when(auditQuery.porPeriodo(any(), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));
		servicio = servicio(false);
	}

	private IaDePlataformaService servicio(boolean conAdmin) {
		when(admin.configurada()).thenReturn(conAdmin);
		return new IaDePlataformaService(ia, credenciales, workspaces, claude, admin, auditTrail, auditQuery,
				organizaciones, new TransactionTemplate(mock(PlatformTransactionManager.class)), Clock.systemUTC(),
				List.of("claude-sonnet-5-5", "claude-haiku-5-5"));
	}

	private static IaCredencial credencial(String clave, String modelo) {
		return new IaCredencial(ORG, IaCredencial.Origen.PLATAFORMA, IaCredencial.ANTHROPIC, clave, "igAA", ADMIN,
				Instant.now().minusSeconds(3600), "wrkspc_01", modelo, 3);
	}

	private static AuditEventSummary consulta(Instant cuando, String resultado, String error) {
		Map<String, String> detalles = error == null ? Map.of("resultado", resultado)
				: Map.of("resultado", resultado, "error", error);
		return new AuditEventSummary(1, ORG, null, 5L, "ASISTENTE_CONSULTA", "ASISTENTE", null, null, null, detalles,
				null, null, cuando);
	}

	private List<String> eventosAuditados() {
		ArgumentCaptor<AuditEntry> captor = ArgumentCaptor.forClass(AuditEntry.class);
		verify(auditTrail, org.mockito.Mockito.atLeast(0)).record(captor.capture());
		return captor.getAllValues().stream().map(AuditEntry::eventType).toList();
	}

	// ------------------------------------------------------------------ privacidad

	@Test
	void con_cuenta_propia_la_plataforma_ve_solo_la_modalidad() {
		when(ia.nivel(ORG)).thenReturn(NivelIa.PROPIA);
		when(credenciales.buscar(ORG)).thenReturn(Optional.of(new IaCredencial(ORG, IaCredencial.Origen.CENTRO,
				IaCredencial.ANTHROPIC, CLAVE, "igAA", 9L, Instant.now(), null, null, 1)));

		var vista = servicio.ver(ORG, ADMIN);

		assertThat(vista.nivelIa()).isEqualTo(NivelIa.PROPIA);
		assertThat(vista.estado()).isNull();
		assertThat(vista.clave()).isNull();
		assertThat(vista.modelo()).isNull();
		assertThat(vista.workspace()).isNull();
		assertThat(vista.ultimaConsultaRespondida()).isNull();
		assertThat(vista.ultimoError()).isNull();
		// Ni siquiera lee la credencial ni la auditoria del asistente del centro.
		verify(credenciales, never()).buscar(anyLong());
		verify(auditQuery, never()).porPeriodo(any(), any());
	}

	@Test
	void sin_ia_solo_viaja_la_modalidad() {
		when(ia.nivel(ORG)).thenReturn(NivelIa.NINGUNA);

		var vista = servicio.ver(ORG, ADMIN);

		assertThat(vista.nivelIa()).isEqualTo(NivelIa.NINGUNA);
		assertThat(vista.clave()).isNull();
		assertThat(vista.modelosPermitidos()).isEmpty();
	}

	@Test
	void operar_un_centro_que_no_es_de_ia_incluida_es_409() {
		when(ia.nivel(ORG)).thenReturn(NivelIa.PROPIA);

		assertThatThrownBy(() -> servicio.cargarClave(ORG, ADMIN, CLAVE)).isInstanceOf(IaNoIncluidaException.class);
		assertThatThrownBy(() -> servicio.probar(ORG, ADMIN)).isInstanceOf(IaNoIncluidaException.class);
		assertThatThrownBy(() -> servicio.cambiarModelo(ORG, ADMIN, "claude-haiku-5-5"))
				.isInstanceOf(IaNoIncluidaException.class);
		assertThatThrownBy(() -> servicio.registrarWorkspace(ORG, ADMIN, "wrkspc_1", null))
				.isInstanceOf(IaNoIncluidaException.class);
		verify(credenciales, never()).guardar(anyLong(), any(), any(), any(), any(), any(), any());
		verify(claude, never()).verificar(any(), any(), any());
	}

	// ------------------------------------------------------------------ estado

	@Test
	void sin_clave_el_estado_es_falta_clave() {
		var vista = servicio.ver(ORG, ADMIN);

		assertThat(vista.estado()).isEqualTo(IaDePlataformaService.Estado.FALTA_CLAVE);
		assertThat(vista.modelo()).isEqualTo("claude-sonnet-5-5");
		assertThat(vista.modelosPermitidos()).containsExactly("claude-sonnet-5-5", "claude-haiku-5-5");
		assertThat(eventosAuditados()).contains("ORGANIZATION_IA_PLATAFORMA_CONSULTADA");
	}

	@Test
	void con_clave_y_consultas_respondidas_el_estado_es_activa() {
		when(credenciales.buscar(ORG)).thenReturn(Optional.of(credencial(CLAVE, "claude-haiku-5-5")));
		Instant respondida = Instant.now().minusSeconds(60);
		when(auditQuery.porPeriodo(any(), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(
				consulta(respondida, "RESPUESTA", null),
				new AuditEventSummary(2, ORG, null, 5L, "OTRO_EVENTO", "X", null, null, null, Map.of(), null, null,
						Instant.now()))));

		var vista = servicio.ver(ORG, ADMIN);

		assertThat(vista.estado()).isEqualTo(IaDePlataformaService.Estado.ACTIVA);
		assertThat(vista.clave().ultimos4()).isEqualTo("igAA");
		assertThat(vista.modelo()).isEqualTo("claude-haiku-5-5");
		assertThat(vista.ultimaConsultaRespondida()).isEqualTo(respondida);
		assertThat(vista.ultimoError()).isNull();
	}

	@Test
	void si_la_ultima_consulta_fallo_el_estado_es_no_funciona_con_el_error() {
		when(credenciales.buscar(ORG)).thenReturn(Optional.of(credencial(CLAVE, null)));
		Instant ok = Instant.now().minusSeconds(600);
		Instant fallo = Instant.now().minusSeconds(30);
		when(auditQuery.porPeriodo(any(), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(
				consulta(ok, "RESPUESTA", null), consulta(fallo, "ERROR", "AsistenteSinServicioException"))));

		var vista = servicio.ver(ORG, ADMIN);

		assertThat(vista.estado()).isEqualTo(IaDePlataformaService.Estado.NO_FUNCIONA);
		assertThat(vista.ultimoError().detalle()).isEqualTo("AsistenteSinServicioException");
		assertThat(vista.ultimoError().ocurridoEn()).isEqualTo(fallo);
		assertThat(vista.ultimaConsultaRespondida()).isEqualTo(ok);
	}

	@Test
	void una_clave_que_no_se_descifra_es_no_funciona() {
		when(credenciales.buscar(ORG)).thenReturn(Optional.of(credencial(null, null)));

		var vista = servicio.ver(ORG, ADMIN);

		assertThat(vista.estado()).isEqualTo(IaDePlataformaService.Estado.NO_FUNCIONA);
		assertThat(vista.clave().utilizable()).isFalse();
	}

	// ------------------------------------------------------------------ workspace

	@Test
	void con_admin_api_crea_el_workspace_con_el_nombre_del_centro() {
		servicio = servicio(true);
		when(admin.crearWorkspace("akine-centro-7-norte"))
				.thenReturn(new WorkspaceDeAnthropic("wrkspc_01ABC", "akine-centro-7-norte"));

		servicio.registrarWorkspace(ORG, ADMIN, null, null);

		verify(workspaces).guardar(eq(ORG), eq("wrkspc_01ABC"), eq("akine-centro-7-norte"), eq(ADMIN), any());
		assertThat(eventosAuditados()).contains("ORGANIZATION_IA_PLATAFORMA_WORKSPACE_CREADO");
	}

	@Test
	void sin_admin_api_registra_el_workspace_que_se_creo_a_mano() {
		servicio.registrarWorkspace(ORG, ADMIN, " wrkspc_manual1 ", "akine-centro-7-norte");

		verify(workspaces).guardar(eq(ORG), eq("wrkspc_manual1"), eq("akine-centro-7-norte"), eq(ADMIN), any());
		verify(admin, never()).crearWorkspace(any());
		assertThat(eventosAuditados()).contains("ORGANIZATION_IA_PLATAFORMA_WORKSPACE_REGISTRADO");
	}

	@Test
	void sin_admin_api_y_sin_id_es_un_error_de_campo() {
		assertThatThrownBy(() -> servicio.registrarWorkspace(ORG, ADMIN, null, null))
				.isInstanceOf(CampoInvalidoException.class);
	}

	@Test
	void al_volver_a_la_ia_integrada_reusa_el_workspace_conservado_sin_crear_otro() {
		servicio = servicio(true);
		when(workspaces.buscar(ORG)).thenReturn(Optional.of(new Workspace("wrkspc_1", "x", Instant.now())));

		servicio.registrarWorkspace(ORG, ADMIN, null, null);
		servicio.registrarWorkspace(ORG, ADMIN, "wrkspc_1", null);

		verify(admin, never()).crearWorkspace(any());
		verify(workspaces, never()).guardar(anyLong(), any(), any(), any(), any());
	}

	@Test
	void con_otro_id_reemplaza_el_workspace_registrado_y_audita_el_anterior() {
		when(workspaces.buscar(ORG)).thenReturn(Optional.of(new Workspace("wrkspc_1", "x", Instant.now())));

		servicio.registrarWorkspace(ORG, ADMIN, "wrkspc_2", null);

		verify(workspaces).guardar(eq(ORG), eq("wrkspc_2"), eq("wrkspc_2"), eq(ADMIN), any());
		ArgumentCaptor<AuditEntry> captor = ArgumentCaptor.forClass(AuditEntry.class);
		verify(auditTrail, org.mockito.Mockito.atLeastOnce()).record(captor.capture());
		assertThat(captor.getAllValues()).anySatisfy(e -> assertThat(e.details())
				.containsEntry("workspaceId", "wrkspc_2").containsEntry("workspaceAnterior", "wrkspc_1"));
	}

	// ------------------------------------------------------------------ clave

	@Test
	void sin_admin_api_la_clave_solo_se_verifica_y_se_guarda_como_de_plataforma() {
		servicio.cargarClave(ORG, ADMIN, "  " + CLAVE + "\n");

		verify(claude).verificar(eq(CLAVE), eq("claude-sonnet-5-5"), any());
		verify(admin, never()).listarClaves(any());
		verify(credenciales).guardar(eq(ORG), eq(IaCredencial.Origen.PLATAFORMA), eq(CLAVE), eq(ADMIN),
				any(Instant.class), eq(null), eq(null));
		verify(credenciales, never()).fijarApiKeyId(anyLong(), any());
		ArgumentCaptor<AuditEntry> captor = ArgumentCaptor.forClass(AuditEntry.class);
		verify(auditTrail, org.mockito.Mockito.atLeastOnce()).record(captor.capture());
		AuditEntry carga = captor.getAllValues().stream()
				.filter(e -> e.eventType().equals("ORGANIZATION_IA_PLATAFORMA_CLAVE_CARGADA")).findFirst().orElseThrow();
		assertThat(carga.details()).containsEntry("ultimos4", "igAA").doesNotContainValue(CLAVE);
		assertThat(carga.details().toString()).doesNotContain(CLAVE);
	}

	@Test
	void las_mismas_reglas_de_rechazo_que_la_carga_del_centro() {
		assertThatThrownBy(() -> servicio.cargarClave(ORG, ADMIN, "sk-ant-oat01-" + "a".repeat(40)))
				.isInstanceOf(ClaveDeAnthropicInvalidaException.class);
		assertThatThrownBy(() -> servicio.cargarClave(ORG, ADMIN, "sk-ant-admin01-" + "a".repeat(40)))
				.isInstanceOf(ClaveDeAnthropicInvalidaException.class);
		when(claude.verificar(anyString(), anyString(), any()))
				.thenReturn(new VerificacionDeClave(Resultado.RECHAZADA, "no la reconoce"));
		assertThatThrownBy(() -> servicio.cargarClave(ORG, ADMIN, CLAVE))
				.isInstanceOf(ClaveDeAnthropicInvalidaException.class);
		verify(credenciales, never()).guardar(anyLong(), any(), any(), any(), any(), any(), any());
	}

	@Test
	void con_admin_api_exige_workspace_registrado() {
		servicio = servicio(true);

		assertThatThrownBy(() -> servicio.cargarClave(ORG, ADMIN, CLAVE)).isInstanceOf(IaSinWorkspaceException.class);
		verify(claude, never()).verificar(any(), any(), any());
	}

	@Test
	void con_admin_api_una_clave_del_workspace_se_guarda_con_su_api_key_id() {
		servicio = servicio(true);
		when(workspaces.buscar(ORG)).thenReturn(Optional.of(new Workspace("wrkspc_01", "akine-centro-7-norte", Instant.now())));
		when(admin.listarClaves("wrkspc_01")).thenReturn(List.of(
				new ClaveDeWorkspace("apikey_zzz", "otra", "sk-ant-api03-OTR...zzzz", "active"),
				new ClaveDeWorkspace("apikey_01A", "asistente", PISTA, "active")));

		servicio.cargarClave(ORG, ADMIN, CLAVE);

		verify(credenciales).guardar(eq(ORG), eq(IaCredencial.Origen.PLATAFORMA), eq(CLAVE), eq(ADMIN),
				any(Instant.class), eq("wrkspc_01"), eq(null));
		verify(credenciales).fijarApiKeyId(ORG, "apikey_01A");
	}

	@Test
	void con_admin_api_una_clave_de_otro_workspace_se_rechaza_y_no_se_guarda() {
		servicio = servicio(true);
		when(workspaces.buscar(ORG)).thenReturn(Optional.of(new Workspace("wrkspc_01", "akine-centro-7-norte", Instant.now())));
		when(admin.listarClaves("wrkspc_01")).thenReturn(List.of(
				new ClaveDeWorkspace("apikey_01A", "asistente", PISTA, "active")));

		assertThatThrownBy(() -> servicio.cargarClave(ORG, ADMIN, OTRA))
				.isInstanceOf(ClaveDeAnthropicInvalidaException.class)
				.hasMessageContaining("no pertenece al workspace");
		verify(credenciales, never()).guardar(anyLong(), any(), any(), any(), any(), any(), any());
	}

	@Test
	void si_la_admin_api_falla_al_listar_no_se_guarda_nada() {
		servicio = servicio(true);
		when(workspaces.buscar(ORG)).thenReturn(Optional.of(new Workspace("wrkspc_01", "x", Instant.now())));
		when(admin.listarClaves(any())).thenThrow(new AdminDeAnthropicException(Motivo.SIN_RESPUESTA, "sin respuesta"));

		assertThatThrownBy(() -> servicio.cargarClave(ORG, ADMIN, CLAVE)).isInstanceOf(AdminDeAnthropicException.class);
		verify(credenciales, never()).guardar(anyLong(), any(), any(), any(), any(), any(), any());
	}

	@Test
	void la_pista_parcial_se_compara_por_comienzo_y_final() {
		assertThat(IaDePlataformaService.coincideConLaPista(CLAVE, PISTA)).isTrue();
		assertThat(IaDePlataformaService.coincideConLaPista(OTRA, PISTA)).isFalse();
		assertThat(IaDePlataformaService.coincideConLaPista(CLAVE, "sin-puntos")).isFalse();
		assertThat(IaDePlataformaService.coincideConLaPista(CLAVE, null)).isFalse();
		assertThat(IaDePlataformaService.coincideConLaPista(CLAVE, "...igAA")).isFalse();
	}

	// ------------------------------------------------------------------ prueba y modelo

	@Test
	void probar_sin_clave_es_409_y_con_clave_verifica_con_el_modelo_del_centro() {
		assertThatThrownBy(() -> servicio.probar(ORG, ADMIN)).isInstanceOf(ClaveDeIaNoCargadaException.class);

		when(credenciales.buscar(ORG)).thenReturn(Optional.of(credencial(CLAVE, "claude-haiku-5-5")));
		var resultado = servicio.probar(ORG, ADMIN);

		assertThat(resultado.resultado()).isEqualTo(Resultado.VALIDA);
		verify(claude).verificar(eq(CLAVE), eq("claude-haiku-5-5"), any());
		assertThat(eventosAuditados()).contains("ORGANIZATION_IA_PLATAFORMA_CLAVE_PROBADA");
	}

	@Test
	void el_modelo_es_de_una_lista_cerrada_y_se_verifica_antes_de_guardar() {
		when(credenciales.buscar(ORG)).thenReturn(Optional.of(credencial(CLAVE, null)));

		assertThatThrownBy(() -> servicio.cambiarModelo(ORG, ADMIN, "claude-opus-5-5"))
				.isInstanceOf(CampoInvalidoException.class);
		verify(credenciales, never()).cambiarModelo(anyLong(), any());

		servicio.cambiarModelo(ORG, ADMIN, "claude-haiku-5-5");

		verify(claude).verificar(eq(CLAVE), eq("claude-haiku-5-5"), any());
		verify(credenciales).cambiarModelo(ORG, "claude-haiku-5-5");
		assertThat(eventosAuditados()).contains("ORGANIZATION_IA_PLATAFORMA_MODELO_CAMBIADO");
	}

	@Test
	void el_modelo_se_elige_sin_clave_y_la_carga_lo_usa() {
		servicio.cambiarModelo(ORG, ADMIN, "claude-haiku-5-5");

		verify(claude, never()).verificar(anyString(), anyString(), any());
		verify(credenciales).elegirModelo(eq(ORG), eq("claude-haiku-5-5"), eq(ADMIN), any());

		when(credenciales.modeloElegido(ORG)).thenReturn(Optional.of("claude-haiku-5-5"));
		var vista = servicio.cargarClave(ORG, ADMIN, CLAVE);

		assertThat(vista.modelo()).isEqualTo("claude-haiku-5-5");
		verify(claude).verificar(eq(CLAVE), eq("claude-haiku-5-5"), any());
		verify(credenciales).guardar(eq(ORG), eq(IaCredencial.Origen.PLATAFORMA), eq(CLAVE), eq(ADMIN), any(), any(),
				eq("claude-haiku-5-5"));
	}

	@Test
	void el_limite_de_verificaciones_alcanza_a_la_carga_de_plataforma() {
		when(credenciales.buscar(ORG)).thenReturn(Optional.of(credencial(CLAVE, null)));
		for (int i = 0; i < LimiteDeVerificaciones.VERIFICACIONES_POR_VENTANA; i++) {
			servicio.probar(ORG, ADMIN);
		}

		assertThatThrownBy(() -> servicio.probar(ORG, ADMIN))
				.isInstanceOf(com.akine.organization.domain.exception.DemasiadasVerificacionesException.class);
	}

	// ------------------------------------------------------------------ dejar de ser incluida

	@Test
	void incluida_pasa_a_ser_otra_cosa_solo_cuando_deja_de_ser_incluida() {
		Set<Adicional> incluida = Set.of(Adicional.IA);
		assertThat(IaDePlataformaService.dejoDeSerIncluida(incluida, Set.of())).isTrue();
		assertThat(IaDePlataformaService.dejoDeSerIncluida(incluida, Set.of(Adicional.IA_PROPIA))).isTrue();
		assertThat(IaDePlataformaService.dejoDeSerIncluida(incluida, incluida)).isFalse();
		assertThat(IaDePlataformaService.dejoDeSerIncluida(Set.of(), incluida)).isFalse();
		assertThat(IaDePlataformaService.dejoDeSerIncluida(Set.of(Adicional.IA_PROPIA), Set.of())).isFalse();
	}

	@Test
	void con_admin_api_al_dejar_de_ser_incluida_archiva_la_key_y_borra_la_credencial() {
		servicio = servicio(true);
		when(credenciales.buscar(ORG)).thenReturn(Optional.of(credencial(CLAVE, null)));
		when(credenciales.apiKeyIdDe(ORG)).thenReturn(Optional.of("apikey_01A"));

		servicio.alDejarDeSerIncluida(ORG);

		verify(admin).archivarClave("apikey_01A");
		verify(credenciales).borrar(ORG, IaCredencial.Origen.PLATAFORMA);
		assertThat(eventosAuditados()).contains("ORGANIZATION_IA_PLATAFORMA_CLAVE_ARCHIVADA");
		// El workspace y el modelo se conservan: atribuyen el costo oficial historico.
		verify(workspaces, never()).borrar(anyLong());
		verify(credenciales, never()).elegirModelo(anyLong(), any(), any(), any());
	}

	@Test
	void sin_admin_api_borra_la_credencial_y_deja_el_aviso_para_archivar_a_mano() {
		when(credenciales.buscar(ORG)).thenReturn(Optional.of(credencial(CLAVE, null)));
		when(credenciales.apiKeyIdDe(ORG)).thenReturn(Optional.empty());

		servicio.alDejarDeSerIncluida(ORG);

		verify(admin, never()).archivarClave(any());
		verify(credenciales).borrar(ORG, IaCredencial.Origen.PLATAFORMA);
		ArgumentCaptor<AuditEntry> captor = ArgumentCaptor.forClass(AuditEntry.class);
		verify(auditTrail).record(captor.capture());
		assertThat(captor.getValue().eventType()).isEqualTo("ORGANIZATION_IA_PLATAFORMA_CLAVE_PARA_ARCHIVAR_A_MANO");
		assertThat(captor.getValue().details()).containsEntry("ultimos4", "igAA").containsEntry("motivo", "NO_CONFIGURADA");
		assertThat(captor.getValue().details().toString()).doesNotContain(CLAVE);
	}

	@Test
	void si_la_admin_api_falla_igual_borra_la_credencial_y_avisa_y_nunca_lanza() {
		servicio = servicio(true);
		when(credenciales.buscar(ORG)).thenReturn(Optional.of(credencial(CLAVE, null)));
		when(credenciales.apiKeyIdDe(ORG)).thenReturn(Optional.of("apikey_01A"));
		org.mockito.Mockito.doThrow(new AdminDeAnthropicException(Motivo.SIN_RESPUESTA, "caida"))
				.when(admin).archivarClave("apikey_01A");

		servicio.alDejarDeSerIncluida(ORG);

		verify(credenciales).borrar(ORG, IaCredencial.Origen.PLATAFORMA);
		assertThat(eventosAuditados()).contains("ORGANIZATION_IA_PLATAFORMA_CLAVE_PARA_ARCHIVAR_A_MANO");
	}

	@Test
	void sin_credencial_de_plataforma_no_hace_nada_y_un_error_de_base_no_se_propaga() {
		servicio.alDejarDeSerIncluida(ORG);
		verify(credenciales, never()).borrar(anyLong(), any());

		when(credenciales.buscar(ORG)).thenThrow(new IllegalStateException("base caida"));
		servicio.alDejarDeSerIncluida(ORG);
	}
}
