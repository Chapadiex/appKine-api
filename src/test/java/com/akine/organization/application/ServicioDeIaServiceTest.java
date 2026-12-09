package com.akine.organization.application;

import com.akine.organization.domain.IaCredencial;
import com.akine.organization.domain.exception.ClaveDeAnthropicInvalidaException;
import com.akine.organization.domain.exception.ClaveDeIaNoCargadaException;
import com.akine.organization.domain.exception.ClaveNoVerificadaException;
import com.akine.organization.domain.exception.DemasiadasVerificacionesException;
import com.akine.organization.domain.exception.IaModalidadNoPermiteClaveException;
import com.akine.organization.domain.port.IaCredencialRepositoryPort;
import com.akine.organization.spi.NivelIa;
import com.akine.organization.spi.PermissionDecision;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import com.akine.platform.spi.identity.AccountIdentityDirectory;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude.VerificacionDeClave;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude.VerificacionDeClave.Resultado;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * El servicio de IA del centro: la clave solo se carga con IA propia, entra verificada, nunca sale y no se
 * audita entera; con IA integrada o sin IA no hay nada de ninguna clave que ver ni cambiar.
 */
class ServicioDeIaServiceTest {

	private static final long ORG = 7L;
	private static final long ADMIN = 11L;
	private static final String CLAVE = "sk-ant-api03-claveSinteticaSoloParaTests_abcdefghijklmnopqrstuvwxyzW9xY";
	private static final String DE_PLATAFORMA = "sk-ant-api03-claveDePlataformaSintetica_abcdefghijklmnopqrstuvwxyzQ1w2";

	private final IaDelCentroService ia = mock(IaDelCentroService.class);
	private final IaCredencialRepositoryPort credenciales = mock(IaCredencialRepositoryPort.class);
	private final FabricaDeClaude claude = mock(FabricaDeClaude.class);
	private final PermissionEvaluator permisos = mock(PermissionEvaluator.class);
	private final AccountIdentityDirectory identidades = mock(AccountIdentityDirectory.class);
	private final AuditTrail auditTrail = mock(AuditTrail.class);
	private ServicioDeIaService servicio;

	@BeforeEach
	void armar() {
		when(ia.nivel(ORG)).thenReturn(NivelIa.PROPIA);
		when(ia.modeloPorDefecto()).thenReturn("claude-sonnet-5-5");
		when(identidades.identidadesDe(any())).thenReturn(Map.of());
		when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("TENANT", false));
		when(credenciales.buscar(ORG)).thenReturn(Optional.empty());
		servicio = new ServicioDeIaService(ia, credenciales, claude, permisos, identidades, auditTrail,
				new TransactionTemplate(mock(PlatformTransactionManager.class)), Clock.systemUTC());
	}

	private void anthropicResponde(Resultado resultado) {
		when(claude.verificar(anyString(), anyString(), any()))
				.thenReturn(new VerificacionDeClave(resultado, "detalle " + resultado));
	}

	private static IaCredencial credencial(IaCredencial.Origen origen, String clave) {
		return new IaCredencial(ORG, origen, IaCredencial.ANTHROPIC, clave, "W9xY", ADMIN, Instant.now(),
				origen == IaCredencial.Origen.PLATAFORMA ? "wrkspc_x" : null,
				origen == IaCredencial.Origen.PLATAFORMA ? "claude-opus-5-5" : null, 5);
	}

	@Test
	void una_clave_que_anthropic_acepta_se_guarda_como_del_centro_y_se_audita_solo_con_sus_ultimos_cuatro() {
		anthropicResponde(Resultado.VALIDA);

		servicio.cargarClave(ORG, ADMIN, "  " + CLAVE + "\n");

		verify(credenciales).guardar(eq(ORG), eq(IaCredencial.Origen.CENTRO), eq(CLAVE), eq(ADMIN), any(Instant.class),
				eq(null), eq(null));
		// Se verifica con el modelo con el que se va a atender, no con el del despliegue del agente.
		verify(claude).verificar(eq(CLAVE), eq("claude-sonnet-5-5"), any());
		ArgumentCaptor<AuditEntry> auditado = ArgumentCaptor.forClass(AuditEntry.class);
		verify(auditTrail).record(auditado.capture());
		assertThat(auditado.getValue().eventType()).isEqualTo("ORGANIZATION_IA_CLAVE_CARGADA");
		assertThat(auditado.getValue().details()).containsOnly(Map.entry("ultimos4", "W9xY"));
		assertThat(auditado.getValue().toString()).doesNotContain(CLAVE);
	}

	@Test
	void una_clave_que_anthropic_rechaza_o_no_pudo_verificar_no_se_guarda() {
		anthropicResponde(Resultado.RECHAZADA);
		assertThatThrownBy(() -> servicio.cargarClave(ORG, ADMIN, CLAVE))
				.isInstanceOf(ClaveDeAnthropicInvalidaException.class).hasMessage("detalle RECHAZADA");

		anthropicResponde(Resultado.SIN_MODELO);
		assertThatThrownBy(() -> servicio.cargarClave(ORG, ADMIN, CLAVE))
				.isInstanceOf(ClaveDeAnthropicInvalidaException.class);

		anthropicResponde(Resultado.SIN_RESPUESTA);
		assertThatThrownBy(() -> servicio.cargarClave(ORG, ADMIN, CLAVE)).isInstanceOf(ClaveNoVerificadaException.class);

		verify(credenciales, never()).guardar(anyLong(), any(), anyString(), any(), any(), any(), any());
	}

	@Test
	void tokens_de_suscripcion_claves_de_administracion_y_basura_se_rechazan_sin_llamar_a_anthropic() {
		for (String noEsClaveDeApi : new String[] {"sk-ant-oat01-tokenDeSuscripcionSintetico_abcdefghijklmnop",
				"sk-ant-admin01-claveDeAdministracionSintetica_abcdefghijklm", "hola", "sk-ant-api03-corta"}) {
			assertThatThrownBy(() -> servicio.cargarClave(ORG, ADMIN, noEsClaveDeApi))
					.isInstanceOf(ClaveDeAnthropicInvalidaException.class)
					.message().doesNotContain(noEsClaveDeApi);
		}
		assertThatThrownBy(() -> servicio.cargarClave(ORG, ADMIN, "sk-ant-oat01-tokenDeSuscripcionSintetico_abcdefghijklmnop"))
				.hasMessageContaining("suscripción");
		verify(claude, never()).verificar(anyString(), anyString(), any());
	}

	@Test
	void una_clave_copiada_partida_entre_comillas_o_desde_un_env_se_limpia_antes_de_verificar() {
		anthropicResponde(Resultado.VALIDA);
		String partida = CLAVE.substring(0, 30) + "\n  " + CLAVE.substring(30);

		for (String pegada : new String[] {partida, "\"" + CLAVE + "\"", "ANTHROPIC_API_KEY=" + CLAVE,
				" '" + CLAVE + "' "}) {
			servicio.cargarClave(ORG, ADMIN, pegada);
		}

		verify(credenciales, times(4)).guardar(eq(ORG), eq(IaCredencial.Origen.CENTRO), eq(CLAVE), eq(ADMIN),
				any(Instant.class), eq(null), eq(null));
	}

	@Test
	void despues_de_seis_verificaciones_en_diez_minutos_responde_429_sin_llamar_a_anthropic() {
		anthropicResponde(Resultado.RECHAZADA);
		for (int i = 0; i < LimiteDeVerificaciones.VERIFICACIONES_POR_VENTANA; i++) {
			assertThatThrownBy(() -> servicio.cargarClave(ORG, ADMIN, CLAVE))
					.isInstanceOf(ClaveDeAnthropicInvalidaException.class);
		}
		assertThatThrownBy(() -> servicio.cargarClave(ORG, ADMIN, CLAVE))
				.isInstanceOf(DemasiadasVerificacionesException.class);
		verify(claude, times(LimiteDeVerificaciones.VERIFICACIONES_POR_VENTANA)).verificar(anyString(), anyString(), any());
	}

	@Test
	void con_ia_incluida_o_sin_ia_cargar_borrar_y_probar_la_clave_es_409_y_no_toca_nada() {
		for (NivelIa nivelIa : new NivelIa[] {NivelIa.INTEGRADA, NivelIa.NINGUNA}) {
			when(ia.nivel(ORG)).thenReturn(nivelIa);

			assertThatThrownBy(() -> servicio.cargarClave(ORG, ADMIN, CLAVE))
					.isInstanceOf(IaModalidadNoPermiteClaveException.class)
					.satisfies(e -> assertThat(((IaModalidadNoPermiteClaveException) e).getNivelIa()).isEqualTo(nivelIa));
			assertThatThrownBy(() -> servicio.borrarClave(ORG, ADMIN)).isInstanceOf(IaModalidadNoPermiteClaveException.class);
			assertThatThrownBy(() -> servicio.probar(ORG)).isInstanceOf(IaModalidadNoPermiteClaveException.class);
		}
		verify(claude, never()).verificar(anyString(), anyString(), any());
		verify(credenciales, never()).guardar(anyLong(), any(), anyString(), any(), any(), any(), any());
		verify(credenciales, never()).borrar(anyLong(), any());
		verify(auditTrail, never()).record(any());
	}

	@Test
	void borrar_la_clave_borra_solo_la_del_centro_y_se_audita() {
		when(credenciales.borrar(ORG, IaCredencial.Origen.CENTRO)).thenReturn(true);

		ServicioDeIaService.Estado estado = servicio.borrarClave(ORG, ADMIN);

		assertThat(estado.clave()).isNull();
		ArgumentCaptor<AuditEntry> auditado = ArgumentCaptor.forClass(AuditEntry.class);
		verify(auditTrail).record(auditado.capture());
		assertThat(auditado.getValue().eventType()).isEqualTo("ORGANIZATION_IA_CLAVE_BORRADA");
	}

	@Test
	void probar_sin_una_clave_del_centro_es_409_y_con_una_la_vuelve_a_verificar_sin_cambiar_nada() {
		assertThatThrownBy(() -> servicio.probar(ORG)).isInstanceOf(ClaveDeIaNoCargadaException.class);
		// Una credencial de plataforma no es la clave del centro: no se prueba.
		when(credenciales.buscar(ORG)).thenReturn(Optional.of(credencial(IaCredencial.Origen.PLATAFORMA, DE_PLATAFORMA)));
		assertThatThrownBy(() -> servicio.probar(ORG)).isInstanceOf(ClaveDeIaNoCargadaException.class);
		verify(claude, never()).verificar(anyString(), anyString(), any());

		when(credenciales.buscar(ORG)).thenReturn(Optional.of(credencial(IaCredencial.Origen.CENTRO, CLAVE)));
		anthropicResponde(Resultado.VALIDA);
		assertThat(servicio.probar(ORG).resultado()).isEqualTo(Resultado.VALIDA);
		verify(credenciales, never()).guardar(anyLong(), any(), anyString(), any(), any(), any(), any());
	}

	@Test
	void con_cuenta_propia_el_admin_ve_los_ultimos_cuatro_y_el_modelo_pero_nunca_la_clave() {
		when(credenciales.buscar(ORG)).thenReturn(Optional.of(credencial(IaCredencial.Origen.CENTRO, CLAVE)));

		ServicioDeIaService.Estado estado = servicio.ver(ORG, ADMIN);

		assertThat(estado.nivelIa()).isEqualTo(NivelIa.PROPIA);
		assertThat(estado.clave().ultimos4()).isEqualTo("W9xY");
		assertThat(estado.clave().utilizable()).isTrue();
		assertThat(estado.modelo()).isEqualTo("claude-sonnet-5-5");
		assertThat(estado.toString()).doesNotContain(CLAVE);
		assertThat(credenciales.buscar(ORG).orElseThrow().toString()).doesNotContain(CLAVE);
	}

	@Test
	void un_miembro_que_no_es_admin_ve_la_modalidad_y_nada_de_la_clave() {
		when(credenciales.buscar(ORG)).thenReturn(Optional.of(credencial(IaCredencial.Origen.CENTRO, CLAVE)));
		when(permisos.evaluate(any())).thenReturn(PermissionDecision.rechazada(com.akine.organization.spi.DenialKind.NO_PERMISSION));

		ServicioDeIaService.Estado estado = servicio.ver(ORG, 99L);

		assertThat(estado).isEqualTo(new ServicioDeIaService.Estado(NivelIa.PROPIA, null, null));
	}

	/** Privacidad: la credencial de plataforma no la ve el centro, ni su admin, ni siquiera para saber que existe. */
	@Test
	void un_centro_con_ia_incluida_o_sin_ia_no_ve_nada_de_la_credencial_de_plataforma_ni_siquiera_su_admin() {
		when(credenciales.buscar(ORG)).thenReturn(Optional.of(credencial(IaCredencial.Origen.PLATAFORMA, DE_PLATAFORMA)));
		for (NivelIa nivelIa : new NivelIa[] {NivelIa.INTEGRADA, NivelIa.NINGUNA}) {
			when(ia.nivel(ORG)).thenReturn(nivelIa);

			ServicioDeIaService.Estado estado = servicio.ver(ORG, ADMIN);

			assertThat(estado).isEqualTo(new ServicioDeIaService.Estado(nivelIa, null, null));
		}
		verify(credenciales, never()).buscar(ORG);
	}

	@Test
	void un_centro_que_paso_a_cuenta_propia_no_ve_la_clave_que_cargo_la_plataforma_como_suya() {
		when(credenciales.buscar(ORG)).thenReturn(Optional.of(credencial(IaCredencial.Origen.PLATAFORMA, DE_PLATAFORMA)));

		ServicioDeIaService.Estado estado = servicio.ver(ORG, ADMIN);

		assertThat(estado.nivelIa()).isEqualTo(NivelIa.PROPIA);
		assertThat(estado.clave()).isNull();
	}

	private ServicioDeIaService conConsumo(IaConsumoService consumo) {
		return new ServicioDeIaService(ia, credenciales, claude, permisos, identidades, auditTrail,
				new TransactionTemplate(mock(PlatformTransactionManager.class)), Clock.systemUTC(), consumo);
	}

	private static IaConsumoService.ConsumoDelMes consumoDe(String cupo) {
		return new IaConsumoService.ConsumoDelMes(java.time.YearMonth.of(2026, 12), 10, new java.math.BigDecimal("4"),
				false, null, cupo == null ? null : new java.math.BigDecimal(cupo), null, null, false, false, null, null);
	}

	@Test
	void con_ia_incluida_cualquier_miembro_ve_el_consumo_y_ningun_dato_de_clave() {
		IaConsumoService consumo = mock(IaConsumoService.class);
		when(ia.nivel(ORG)).thenReturn(NivelIa.INTEGRADA);
		when(consumo.mesEnCurso(ORG, NivelIa.INTEGRADA)).thenReturn(consumoDe("20"));
		when(permisos.evaluate(any())).thenReturn(PermissionDecision.rechazada(com.akine.organization.spi.DenialKind.NO_PERMISSION));

		var estado = conConsumo(consumo).ver(ORG, 99L);

		assertThat(estado.consumo().cupoUsd()).isEqualByComparingTo("20");
		assertThat(estado.clave()).isNull();
		assertThat(estado.modelo()).isNull();
	}

	@Test
	void con_cuenta_propia_solo_el_org_admin_ve_el_consumo_estimado() {
		IaConsumoService consumo = mock(IaConsumoService.class);
		when(consumo.mesEnCurso(ORG, NivelIa.PROPIA)).thenReturn(consumoDe(null));

		assertThat(conConsumo(consumo).ver(ORG, ADMIN).consumo()).isNotNull();
		assertThat(conConsumo(consumo).ver(ORG, ADMIN).consumo().cupoUsd()).isNull();

		when(permisos.evaluate(any())).thenReturn(PermissionDecision.rechazada(com.akine.organization.spi.DenialKind.NO_PERMISSION));
		assertThat(conConsumo(consumo).ver(ORG, 99L).consumo()).isNull();
		org.mockito.Mockito.verify(consumo, org.mockito.Mockito.times(2)).mesEnCurso(ORG, NivelIa.PROPIA);
	}
}
