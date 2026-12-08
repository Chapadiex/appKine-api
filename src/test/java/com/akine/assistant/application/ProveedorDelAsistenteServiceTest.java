package com.akine.assistant.application;

import com.akine.assistant.domain.AsistenteAjustes;
import com.akine.assistant.domain.EleccionDeProveedor;
import com.akine.assistant.domain.ProveedorDelCentro;
import com.akine.assistant.domain.exception.AsistenteDeshabilitadoException;
import com.akine.assistant.domain.exception.AsistenteSinClaveException;
import com.akine.assistant.domain.exception.ClaveDeAnthropicInvalidaException;
import com.akine.assistant.domain.exception.ClaveNoVerificadaException;
import com.akine.assistant.domain.exception.DemasiadasVerificacionesException;
import com.akine.assistant.domain.exception.SedeNoEncontradaException;
import com.akine.assistant.domain.port.ProveedoresDeLosCentros;
import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.organization.spi.PermissionGuard;
import com.akine.platform.spi.identity.AccountIdentityDirectory;
import com.akine.platform.spi.modelo.agente.ConfiguracionDelAgente;
import com.akine.platform.spi.modelo.agente.ConfiguracionDelAgente.ProveedorConfigurado;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude.VerificacionDeClave;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude.VerificacionDeClave.Resultado;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** La clave entra solo verificada, nunca sale y no se audita entera. */
class ProveedorDelAsistenteServiceTest {

	private static final long ORG = 7L;
	private static final String CLAVE = "sk-ant-api03-claveSinteticaSoloParaTests_abcdefghijklmnopqrstuvwxyzW9xY";
	private static final ActorDelAsistente ADMIN = new ActorDelAsistente(11L, false, ORG, 3L, "ORG_ADMIN");

	private final ProveedoresDeLosCentros centros = mock(ProveedoresDeLosCentros.class);
	private final FabricaDeClaude claude = mock(FabricaDeClaude.class);
	private final ConfiguracionDelAgente servidor = mock(ConfiguracionDelAgente.class);
	private final PermissionGuard guard = mock(PermissionGuard.class);
	private final AccountIdentityDirectory identidades = mock(AccountIdentityDirectory.class);
	private final AuditoriaDelAsistente auditoria = mock(AuditoriaDelAsistente.class);
	private ProveedorDelAsistenteService servicio;

	@BeforeEach
	void armar() {
		when(claude.modelo()).thenReturn("claude-opus-5-5");
		when(servidor.principal()).thenReturn(new ProveedorConfigurado("compatible", "qwen3.6:35b-a3b", false));
		when(centros.buscar(ORG)).thenReturn(Optional.empty());
		when(identidades.identidadesDe(any())).thenReturn(Map.of());
		servicio = servicio(true);
	}

	private ProveedorDelAsistenteService servicio(boolean asistentePrendido) {
		return new ProveedorDelAsistenteService(new AsistenteAjustes(asistentePrendido, Duration.ofSeconds(30)), centros,
				claude, servidor, guard, identidades, auditoria, Clock.systemUTC());
	}

	private void anthropicResponde(Resultado resultado) {
		when(claude.verificar(anyString(), any())).thenReturn(new VerificacionDeClave(resultado, "detalle " + resultado));
	}

	@Test
	void una_clave_que_anthropic_acepta_se_guarda_y_se_audita_solo_con_sus_ultimos_cuatro() {
		anthropicResponde(Resultado.VALIDA);

		servicio.cargarClave(ADMIN, ORG, "  " + CLAVE + "\n");

		verify(centros).guardarClave(eq(ORG), eq(CLAVE), eq(11L), any(Instant.class));
		verify(auditoria).registrarAccion("ASISTENTE_CLAVE_ANTHROPIC_CARGADA", ORG, 3L, 11L, Map.of("ultimos4", "W9xY"));
	}

	@Test
	void una_clave_que_anthropic_rechaza_o_no_pudo_verificar_no_se_guarda() {
		anthropicResponde(Resultado.RECHAZADA);
		assertThatThrownBy(() -> servicio.cargarClave(ADMIN, ORG, CLAVE))
				.isInstanceOf(ClaveDeAnthropicInvalidaException.class).hasMessage("detalle RECHAZADA");

		anthropicResponde(Resultado.SIN_MODELO);
		assertThatThrownBy(() -> servicio.cargarClave(ADMIN, ORG, CLAVE))
				.isInstanceOf(ClaveDeAnthropicInvalidaException.class);

		anthropicResponde(Resultado.SIN_RESPUESTA);
		assertThatThrownBy(() -> servicio.cargarClave(ADMIN, ORG, CLAVE)).isInstanceOf(ClaveNoVerificadaException.class);

		verify(centros, never()).guardarClave(anyLong(), anyString(), anyLong(), any());
	}

	@Test
	void tokens_de_suscripcion_claves_de_administracion_y_basura_se_rechazan_sin_llamar_a_anthropic() {
		for (String noEsClaveDeApi : new String[] {"sk-ant-oat01-tokenDeSuscripcionSintetico_abcdefghijklmnop",
				"sk-ant-admin01-claveDeAdministracionSintetica_abcdefghijklm", "hola", "sk-ant-api03-corta"}) {
			assertThatThrownBy(() -> servicio.cargarClave(ADMIN, ORG, noEsClaveDeApi))
					.isInstanceOf(ClaveDeAnthropicInvalidaException.class)
					.message().doesNotContain(noEsClaveDeApi);
		}
		assertThatThrownBy(() -> servicio.cargarClave(ADMIN, ORG, "sk-ant-oat01-tokenDeSuscripcionSintetico_abcdefghijklmnop"))
				.hasMessageContaining("suscripción");
		verify(claude, never()).verificar(anyString(), any());
	}

	@Test
	void una_clave_copiada_partida_entre_comillas_o_desde_un_env_se_limpia_antes_de_verificar() {
		anthropicResponde(Resultado.VALIDA);
		String partida = CLAVE.substring(0, 30) + "\n  " + CLAVE.substring(30);

		for (String pegada : new String[] {partida, "\"" + CLAVE + "\"", "ANTHROPIC_API_KEY=" + CLAVE,
				" '" + CLAVE + "' "}) {
			servicio.cargarClave(ADMIN, ORG, pegada);
		}

		verify(centros, org.mockito.Mockito.times(4)).guardarClave(eq(ORG), eq(CLAVE), eq(11L), any(Instant.class));
	}

	@Test
	void un_formato_nuevo_de_clave_que_empieza_con_sk_ant_lo_decide_anthropic() {
		anthropicResponde(Resultado.VALIDA);

		servicio.cargarClave(ADMIN, ORG, "sk-ant-api04-otroFormatoDeClaveSintetico_abcdefghijklmnop");

		verify(claude).verificar(eq("sk-ant-api04-otroFormatoDeClaveSintetico_abcdefghijklmnop"), any());
	}

	@Test
	void despues_de_seis_verificaciones_en_diez_minutos_responde_429_sin_llamar_a_anthropic() {
		anthropicResponde(Resultado.RECHAZADA);
		for (int i = 0; i < ProveedorDelAsistenteService.VERIFICACIONES_POR_VENTANA; i++) {
			assertThatThrownBy(() -> servicio.cargarClave(ADMIN, ORG, CLAVE))
					.isInstanceOf(ClaveDeAnthropicInvalidaException.class);
		}
		assertThatThrownBy(() -> servicio.cargarClave(ADMIN, ORG, CLAVE))
				.isInstanceOf(DemasiadasVerificacionesException.class);
	}

	@Test
	void elegir_claude_sin_una_clave_que_se_pueda_descifrar_es_409() {
		assertThatThrownBy(() -> servicio.elegir(ADMIN, ORG, EleccionDeProveedor.CLAUDE))
				.isInstanceOf(AsistenteSinClaveException.class);

		when(centros.buscar(ORG)).thenReturn(Optional.of(
				new ProveedorDelCentro(ORG, EleccionDeProveedor.SERVIDOR, null, "W9xY", 11L, Instant.now(), 1)));
		assertThatThrownBy(() -> servicio.elegir(ADMIN, ORG, EleccionDeProveedor.CLAUDE))
				.isInstanceOf(AsistenteSinClaveException.class);
		verify(centros, never()).elegir(anyLong(), any(), any());

		when(centros.buscar(ORG)).thenReturn(Optional.of(
				new ProveedorDelCentro(ORG, EleccionDeProveedor.SERVIDOR, CLAVE, "W9xY", 11L, Instant.now(), 1)));
		servicio.elegir(ADMIN, ORG, EleccionDeProveedor.CLAUDE);
		verify(centros).elegir(eq(ORG), eq(EleccionDeProveedor.CLAUDE), any());
	}

	@Test
	void el_estado_muestra_los_ultimos_cuatro_y_el_modelo_del_servidor_pero_nunca_la_clave() {
		when(centros.buscar(ORG)).thenReturn(Optional.of(
				new ProveedorDelCentro(ORG, EleccionDeProveedor.CLAUDE, CLAVE, "W9xY", 11L, Instant.now(), 2)));

		ProveedorDelAsistenteService.EstadoDelProveedor estado = servicio.ver(ADMIN, ORG);

		assertThat(estado.ultimos4()).isEqualTo("W9xY");
		assertThat(estado.claveUtilizable()).isTrue();
		assertThat(estado.modeloDelServidor()).isEqualTo("qwen3.6:35b-a3b");
		assertThat(estado.toString()).doesNotContain(CLAVE);
		assertThat(centros.buscar(ORG).orElseThrow().toString()).doesNotContain(CLAVE);
	}

	@Test
	void otra_organizacion_no_existe_sin_permiso_no_entra_y_con_el_asistente_apagado_es_409() {
		assertThatThrownBy(() -> servicio.ver(ADMIN, 99L)).isInstanceOf(SedeNoEncontradaException.class);

		doThrow(new AccessDeniedException("sin tenant:update")).when(guard).requirePermission(any());
		assertThatThrownBy(() -> servicio.cargarClave(ADMIN, ORG, CLAVE)).isInstanceOf(AccessDeniedException.class);
		verify(claude, never()).verificar(anyString(), any());

		assertThatThrownBy(() -> servicio(false).ver(ADMIN, ORG)).isInstanceOf(AsistenteDeshabilitadoException.class);
	}
}
