package com.akine.assistant.application;

import com.akine.assistant.application.RespuestaDelAsistente.Resultado;
import com.akine.assistant.domain.BotDeTelegram;
import com.akine.assistant.domain.TelegramAjustes;
import com.akine.assistant.domain.VinculoDeTelegram;
import com.akine.assistant.domain.port.ClienteDeTelegram;
import com.akine.assistant.domain.port.ClienteDeTelegram.Novedad;
import com.akine.assistant.domain.port.VinculosDeTelegram;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.platform.spi.identity.AccountIdentityDirectory;
import com.akine.platform.spi.tenant.MembershipDirectory;
import com.akine.platform.spi.tenant.TenantContextHolder;
import com.akine.platform.spi.tenant.TenantMembership;
import com.akine.platform.spi.tenant.TenantOperationalStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * La señal de vida del bot y su memoria: «Leyendo tu mensaje…» apenas llega, los pasos reales en ese
 * mismo mensaje, la respuesta en su lugar, y las ultimas preguntas de la charla para el asistente.
 */
class MensajesDeTelegramProgresoTest {

	private static final long ORG = 1L;
	private static final long CUENTA = 2L;
	private static final long SEDE = 3L;
	private static final long USUARIO = 5L;
	private static final long CHAT = 10L;
	private static final long PROGRESO = 60L;
	private static final BotDeTelegram BOT = new BotDeTelegram(ORG, "t", 4L, "kine_bot", true, 0L, null, null);

	private final ClienteDeTelegram telegram = mock(ClienteDeTelegram.class);
	private final VinculosDeTelegram vinculos = mock(VinculosDeTelegram.class);
	private final MembershipDirectory memberships = mock(MembershipDirectory.class);
	private final AsistenteService asistente = mock(AsistenteService.class);
	private MensajesDeTelegram mensajes;

	@BeforeEach
	void armar() {
		when(vinculos.delUsuario(ORG, USUARIO)).thenReturn(Optional.of(
				new VinculoDeTelegram(ORG, CUENTA, SEDE, null, null, USUARIO, "Ana", Instant.now())));
		when(memberships.resolveMembership(anyLong(), eq(ORG), eq(SEDE), any())).thenReturn(Optional.of(
				new TenantMembership(9L, "PROFESIONAL", TenantOperationalStatus.ACTIVA)));
		when(telegram.enviar(anyString(), anyLong(), any(), anyString(), any())).thenReturn(PROGRESO);
		mensajes = new MensajesDeTelegram(new TelegramAjustes(true, "", 1000), telegram, vinculos, memberships,
				mock(TenantContextHolder.class), asistente, mock(AccionesDelAsistente.class),
				mock(DictadoService.class), mock(AccountIdentityDirectory.class), mock(ConsultorioDirectory.class),
				mock(AuditoriaDelAsistente.class));
	}

	private static Novedad mensaje(long id, String texto) {
		return new Novedad(id, CHAT, id + 100, USUARIO, "Ana", texto, null, null, null, null, null);
	}

	private static RespuestaDelAsistente respuesta(String texto) {
		return new RespuestaDelAsistente(texto, null, null, null, null, null, Resultado.RESPONDIDA);
	}

	@Test
	void acusa_enseguida_y_la_respuesta_reemplaza_al_acuse() {
		when(asistente.consultar(any(), eq(SEDE), any(), any(), any(), any(), any()))
				.thenReturn(respuesta("Juan Strudel debe $ 4.500."));
		Novedad novedad = mensaje(1, "¿Cuánto debe Juan Strudel?");

		mensajes.acusar(BOT, novedad);
		mensajes.procesar(BOT, novedad);

		InOrder orden = inOrder(telegram);
		orden.verify(telegram).enviar("t", CHAT, 101L, MensajesDeTelegram.LEYENDO, List.of());
		orden.verify(telegram).editar("t", CHAT, PROGRESO, "Juan Strudel debe $ 4.500.", List.of());
		// Un solo mensaje del bot: el acuse se usa, no se manda otro.
		verify(telegram, times(1)).enviar(anyString(), anyLong(), any(), anyString(), any());
	}

	@Test
	void cada_paso_real_del_asistente_se_ve_en_el_mensaje_de_progreso() {
		when(asistente.consultar(any(), eq(SEDE), any(), any(), any(), any(), any())).thenAnswer(inv -> {
			PasosDeLaConsulta pasos = inv.getArgument(6);
			pasos.paso("Buscando a Juan Strudel entre las personas de la sede");
			return respuesta("Listo.");
		});

		mensajes.procesar(BOT, mensaje(1, "¿Cuánto debe Juan Strudel?"));

		verify(telegram).editar("t", CHAT, PROGRESO, "⏳ Buscando a Juan Strudel entre las personas de la sede…",
				List.of());
		verify(telegram).editar("t", CHAT, PROGRESO, "Listo.", List.of());
	}

	@Test
	void pasos_seguidos_no_se_editan_mas_de_una_vez_por_segundo_y_medio() {
		when(asistente.consultar(any(), eq(SEDE), any(), any(), any(), any(), any())).thenAnswer(inv -> {
			PasosDeLaConsulta pasos = inv.getArgument(6);
			pasos.paso("Leyendo tu consulta");
			pasos.paso("Revisando la agenda");
			return respuesta("Listo.");
		});

		mensajes.procesar(BOT, mensaje(1, "¿Quiénes vienen hoy?"));

		verify(telegram).editar("t", CHAT, PROGRESO, "⏳ Leyendo tu consulta…", List.of());
		verify(telegram, never()).editar("t", CHAT, PROGRESO, "⏳ Revisando la agenda…", List.of());
	}

	@Test
	void si_no_se_puede_editar_la_respuesta_va_como_mensaje_nuevo() {
		when(asistente.consultar(any(), eq(SEDE), any(), any(), any(), any(), any())).thenReturn(respuesta("Listo."));
		org.mockito.Mockito.doThrow(new ClienteDeTelegram.FalloDeTelegram("editMessageText: 400", false))
				.when(telegram).editar(anyString(), anyLong(), anyLong(), anyString(), any());

		mensajes.procesar(BOT, mensaje(1, "¿Quiénes vienen hoy?"));

		verify(telegram).enviar("t", CHAT, 101L, "Listo.", List.of());
	}

	@SuppressWarnings("unchecked")
	@Test
	void el_asistente_recibe_las_preguntas_anteriores_con_lo_que_se_respondio() {
		when(asistente.consultar(any(), eq(SEDE), any(), any(), any(), any(), any()))
				.thenReturn(respuesta("Juan Strudel tiene turno el martes. Ver ficha: /pacientes/7"))
				.thenReturn(respuesta("Debe $ 4.500."));

		mensajes.procesar(BOT, mensaje(1, "¿Cuándo viene Juan Strudel?"));
		mensajes.procesar(BOT, mensaje(2, "¿Y cuánto debe?"));

		ArgumentCaptor<List<TurnoPrevio>> historial = ArgumentCaptor.forClass(List.class);
		verify(asistente, times(2)).consultar(any(), eq(SEDE), any(), historial.capture(), any(), any(), any());
		assertThat(historial.getAllValues().get(0)).isEmpty();
		assertThat(historial.getAllValues().get(1)).singleElement().satisfies(t -> {
			assertThat(t.pregunta()).isEqualTo("¿Cuándo viene Juan Strudel?");
			assertThat(t.respuesta()).startsWith("Juan Strudel tiene turno el martes.");
			assertThat(t.personaIds()).containsExactly(7L);
		});
	}

	@SuppressWarnings("unchecked")
	@Test
	void nueva_borra_la_memoria_y_el_progreso_no_entra_en_ella() {
		when(asistente.consultar(any(), eq(SEDE), any(), any(), any(), any(), any())).thenAnswer(inv -> {
			PasosDeLaConsulta pasos = inv.getArgument(6);
			pasos.paso("Leyendo tu consulta");
			return respuesta("Respuesta.");
		});

		mensajes.procesar(BOT, mensaje(1, "Primera"));
		mensajes.procesar(BOT, mensaje(2, "/nueva"));
		mensajes.procesar(BOT, mensaje(3, "Segunda"));

		verify(telegram).enviar("t", CHAT, 102L, MensajesDeTelegram.DE_CERO, List.of());
		ArgumentCaptor<List<TurnoPrevio>> historial = ArgumentCaptor.forClass(List.class);
		verify(asistente, times(2)).consultar(any(), eq(SEDE), any(), historial.capture(), any(), any(), any());
		assertThat(historial.getAllValues().get(1)).isEmpty();
	}

	@Test
	void no_acusa_comandos_ni_a_quien_no_esta_vinculado() {
		mensajes.acusar(BOT, mensaje(1, "/ayuda"));
		mensajes.acusar(BOT, new Novedad(2, CHAT, 102L, 99L, "Otro", "hola", null, null, null, null, null));

		verify(telegram, never()).enviar(anyString(), anyLong(), any(), anyString(), any());
		verify(telegram, never()).enviar(anyString(), anyLong(), isNull(), anyString(), any());
	}
}
