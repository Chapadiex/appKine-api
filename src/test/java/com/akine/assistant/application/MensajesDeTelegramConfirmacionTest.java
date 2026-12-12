package com.akine.assistant.application;

import com.akine.assistant.application.RespuestaDelAsistente.AccionParaConfirmar;
import com.akine.assistant.application.RespuestaDelAsistente.Resultado;
import com.akine.assistant.domain.BotDeTelegram;
import com.akine.assistant.domain.TelegramAjustes;
import com.akine.assistant.domain.VinculoDeTelegram;
import com.akine.assistant.domain.exception.AccionNoVigenteException;
import com.akine.assistant.domain.port.ClienteDeTelegram;
import com.akine.assistant.domain.port.ClienteDeTelegram.Boton;
import com.akine.assistant.domain.port.ClienteDeTelegram.Novedad;
import com.akine.assistant.domain.port.VinculosDeTelegram;
import com.akine.assistant.spi.ResultadoDeAccion;
import com.akine.assistant.spi.Tarjeta;
import com.akine.assistant.spi.Tarjeta.ImputacionEnTarjeta;
import com.akine.assistant.spi.Tarjeta.TarjetaDePago;
import com.akine.assistant.spi.TipoDeAccion;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.platform.spi.identity.AccountIdentityDirectory;
import com.akine.platform.spi.tenant.MembershipDirectory;
import com.akine.platform.spi.tenant.TenantContextHolder;
import com.akine.platform.spi.tenant.TenantMembership;
import com.akine.platform.spi.tenant.TenantOperationalStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Desde Telegram nada se graba sin tocar "Confirmar": el bot muestra lo que entendio y solo quien
 * mando el mensaje puede confirmarlo o descartarlo.
 */
class MensajesDeTelegramConfirmacionTest {

	private static final long ORG = 1L;
	private static final long CUENTA = 2L;
	private static final long SEDE = 3L;
	private static final long USUARIO = 5L;
	private static final long OTRO_USUARIO = 6L;
	private static final long CHAT = 10L;
	private static final long MENSAJE_DEL_BOT = 50L;
	/** El «Leyendo tu mensaje…» que se convierte en la respuesta. */
	private static final long PROGRESO = 60L;
	private static final BotDeTelegram BOT = new BotDeTelegram(ORG, "t", 4L, "kine_bot", true, 0L, null, null);

	private final ClienteDeTelegram telegram = mock(ClienteDeTelegram.class);
	private final VinculosDeTelegram vinculos = mock(VinculosDeTelegram.class);
	private final MembershipDirectory memberships = mock(MembershipDirectory.class);
	private final AsistenteService asistente = mock(AsistenteService.class);
	private final AccionesDelAsistente acciones = mock(AccionesDelAsistente.class);
	private MensajesDeTelegram mensajes;

	@BeforeEach
	void armar() {
		when(vinculos.delUsuario(ORG, USUARIO)).thenReturn(Optional.of(
				new VinculoDeTelegram(ORG, CUENTA, SEDE, null, null, USUARIO, "Ana", Instant.now())));
		when(vinculos.delUsuario(ORG, OTRO_USUARIO)).thenReturn(Optional.of(
				new VinculoDeTelegram(ORG, 99L, SEDE, null, null, OTRO_USUARIO, "Beto", Instant.now())));
		when(memberships.resolveMembership(anyLong(), eq(ORG), eq(SEDE), any())).thenReturn(Optional.of(
				new TenantMembership(9L, "PROFESIONAL", TenantOperationalStatus.ACTIVA)));
		when(telegram.enviar(anyString(), anyLong(), any(), anyString(), any())).thenReturn(PROGRESO);
		mensajes = new MensajesDeTelegram(new TelegramAjustes(true, "https://akine.test", 1000), telegram, vinculos,
				memberships, mock(TenantContextHolder.class), asistente, acciones, mock(DictadoService.class),
				mock(AccountIdentityDirectory.class), mock(ConsultorioDirectory.class),
				mock(AuditoriaDelAsistente.class));
	}

	private static TarjetaDePago pago(String medio) {
		return new TarjetaDePago(7L, "Juan Strudel", new BigDecimal("4500"), medio, "ARS",
				List.of(new ImputacionEnTarjeta(70L, "Sesión de kinesiología", LocalDate.of(2026, 12, 10),
						new BigDecimal("4500"), new BigDecimal("4500"))),
				BigDecimal.ZERO, true);
	}

	private void elAsistentePropone(Tarjeta tarjeta, List<String> bloqueos) {
		AccionParaConfirmar accion = new AccionParaConfirmar(40L, TipoDeAccion.PAGO, "Pago de Juan Strudel",
				Instant.now().plus(15, ChronoUnit.MINUTES), tarjeta, List.of(), bloqueos);
		when(asistente.consultar(any(), eq(SEDE), any(), any(), any(), any(), any())).thenReturn(new RespuestaDelAsistente(
				"Entendí esto", null, null, null, null, null, Resultado.PROPUESTA, null, accion));
	}

	private void escribe(String texto) {
		mensajes.procesar(BOT, new Novedad(1L, CHAT, 11L, USUARIO, "Ana", texto, null, null, null, null, null));
	}

	private void toca(long usuario, String datos) {
		mensajes.procesar(BOT, new Novedad(2L, CHAT, MENSAJE_DEL_BOT, usuario, "Ana", null, null, null, null, "cb",
				datos));
	}

	/** Manda el mensaje y devuelve los botones de la propuesta. */
	@SuppressWarnings("unchecked")
	private List<Boton> propuesta() {
		escribe("Juan Strudel pagó 4500 en efectivo");
		ArgumentCaptor<List<Boton>> botones = ArgumentCaptor.forClass(List.class);
		verify(telegram).editar(eq("t"), eq(CHAT), eq(PROGRESO), anyString(), botones.capture());
		return botones.getValue();
	}

	@Test
	void la_propuesta_muestra_lo_entendido_con_botones_y_no_graba() {
		elAsistentePropone(pago("EFECTIVO"), List.of());

		escribe("Juan Strudel pagó 4500 en efectivo");

		ArgumentCaptor<String> texto = ArgumentCaptor.forClass(String.class);
		verify(telegram).editar(eq("t"), eq(CHAT), eq(PROGRESO), texto.capture(), any());
		assertThat(texto.getValue()).contains("Pago de Juan Strudel", "Monto: $ 4.500", "Medio: Efectivo",
				"¿Lo cargo?");
		verify(acciones, never()).confirmar(any(), anyLong(), anyLong(), any());
	}

	private static Tarjeta.TarjetaDeTurno turno(Instant inicio, List<Tarjeta.OpcionDeTarjeta> horarios) {
		return new Tarjeta.TarjetaDeTurno(7L, "Juan Strudel", 70L,
				List.of(new Tarjeta.OpcionDeTarjeta(70L, "Kinesiología · 45 min")), 11L,
				List.of(new Tarjeta.OpcionDeTarjeta(11L, "Laura Gómez")), LocalDate.of(2026, 12, 16), inicio, horarios,
				null, "10:00", true);
	}

	@Test
	void un_turno_libre_pregunta_si_lo_reserva_con_los_botones() {
		elAsistentePropone(turno(Instant.parse("2026-12-16T13:00:00Z"), List.of()), List.of());

		List<Boton> botones = propuesta();

		ArgumentCaptor<String> texto = ArgumentCaptor.forClass(String.class);
		verify(telegram).editar(eq("t"), eq(CHAT), eq(PROGRESO), texto.capture(), any());
		assertThat(texto.getValue()).contains("Servicio: Kinesiología · 45 min", "Profesional: Laura Gómez",
				"Juan Strudel recibe el aviso por mail", "¿Lo reservo?").doesNotContain("¿Lo cargo?");
		assertThat(botones).extracting(Boton::texto).containsExactly("✅ Confirmar", "✖️ Descartar");
	}

	@Test
	void un_turno_ocupado_no_ofrece_confirmar_y_pide_el_horario() {
		Instant once = Instant.parse("2026-12-16T14:30:00Z");
		elAsistentePropone(turno(null, List.of(new Tarjeta.OpcionDeTarjeta(once.toEpochMilli(), "11:30"))), List.of());

		escribe("Agendale a Juan Strudel kinesiología el martes a las 10 con Laura");

		ArgumentCaptor<String> texto = ArgumentCaptor.forClass(String.class);
		verify(telegram).editar(eq("t"), eq(CHAT), eq(PROGRESO), texto.capture(), eq(List.of()));
		assertThat(texto.getValue()).isEqualTo("A las 10:00 Laura Gómez ya tiene un turno. Ese día tiene libre: 11:30. "
				+ "Mandá el mensaje de nuevo con el horario, o reservalo desde AKINE.");
	}

	@Test
	void confirmar_graba_y_deja_el_resultado_sin_botones() {
		elAsistentePropone(pago("EFECTIVO"), List.of());
		when(acciones.confirmar(any(), eq(SEDE), eq(40L), any()))
				.thenReturn(ResultadoDeAccion.confirmada("Cobro registrado.", "/cobros/1", Map.of()));
		List<Boton> botones = propuesta();
		assertThat(botones).extracting(Boton::texto).containsExactly("✅ Confirmar", "✖️ Descartar");

		toca(USUARIO, botones.get(0).datos());

		verify(acciones).confirmar(any(), eq(SEDE), eq(40L), any());
		ArgumentCaptor<String> texto = ArgumentCaptor.forClass(String.class);
		verify(telegram).editar(eq("t"), eq(CHAT), eq(MENSAJE_DEL_BOT), texto.capture(), eq(List.of()));
		assertThat(texto.getValue()).contains("Monto: $ 4.500", "✅ Cobro registrado.", "https://akine.test/cobros/1")
				.doesNotContain("¿Lo cargo?");
	}

	@Test
	void otro_del_grupo_no_puede_confirmar_y_la_propuesta_sigue_esperando() {
		elAsistentePropone(pago("EFECTIVO"), List.of());
		when(acciones.confirmar(any(), eq(SEDE), eq(40L), any()))
				.thenReturn(ResultadoDeAccion.confirmada("Cobro registrado.", null, Map.of()));
		List<Boton> botones = propuesta();

		toca(OTRO_USUARIO, botones.get(0).datos());

		verify(telegram).contestarBoton("t", "cb", MensajesDeTelegram.SOLO_QUIEN_LO_MANDO);
		verify(acciones, never()).confirmar(any(), anyLong(), anyLong(), any());

		toca(USUARIO, botones.get(0).datos());
		verify(acciones).confirmar(any(), eq(SEDE), eq(40L), any());
	}

	@Test
	void dos_toques_seguidos_confirman_una_sola_vez() {
		elAsistentePropone(pago("EFECTIVO"), List.of());
		when(acciones.confirmar(any(), eq(SEDE), eq(40L), any()))
				.thenReturn(ResultadoDeAccion.confirmada("Cobro registrado.", null, Map.of()));
		List<Boton> botones = propuesta();

		toca(USUARIO, botones.get(0).datos());
		toca(USUARIO, botones.get(0).datos());

		verify(acciones, times(1)).confirmar(any(), anyLong(), anyLong(), any());
		verify(telegram).contestarBoton("t", "cb", MensajesDeTelegram.NO_VIGENTE);
	}

	@Test
	void descartar_no_graba() {
		elAsistentePropone(pago("EFECTIVO"), List.of());
		List<Boton> botones = propuesta();

		toca(USUARIO, botones.get(1).datos());

		verify(acciones).descartar(any(), eq(SEDE), eq(40L));
		verify(acciones, never()).confirmar(any(), anyLong(), anyLong(), any());
		ArgumentCaptor<String> texto = ArgumentCaptor.forClass(String.class);
		verify(telegram).editar(eq("t"), eq(CHAT), eq(MENSAJE_DEL_BOT), texto.capture(), eq(List.of()));
		assertThat(texto.getValue()).contains("Descartado");
	}

	@Test
	void un_rechazo_del_modulo_devuelve_los_botones_para_reintentar() {
		elAsistentePropone(pago("EFECTIVO"), List.of());
		when(acciones.confirmar(any(), eq(SEDE), eq(40L), any()))
				.thenReturn(ResultadoDeAccion.rechazada("La caja está cerrada."))
				.thenReturn(ResultadoDeAccion.confirmada("Cobro registrado.", null, Map.of()));
		List<Boton> botones = propuesta();

		toca(USUARIO, botones.get(0).datos());

		ArgumentCaptor<String> texto = ArgumentCaptor.forClass(String.class);
		verify(telegram).editar(eq("t"), eq(CHAT), eq(MENSAJE_DEL_BOT), texto.capture(), eq(botones));
		assertThat(texto.getValue()).contains("No lo cargué: La caja está cerrada.");

		toca(USUARIO, botones.get(0).datos());
		verify(acciones, times(2)).confirmar(any(), eq(SEDE), eq(40L), any());
	}

	@Test
	void si_vencio_en_la_base_lo_dice_y_no_ofrece_reintentar() {
		elAsistentePropone(pago("EFECTIVO"), List.of());
		when(acciones.confirmar(any(), eq(SEDE), eq(40L), any())).thenThrow(new AccionNoVigenteException());
		List<Boton> botones = propuesta();

		toca(USUARIO, botones.get(0).datos());

		ArgumentCaptor<String> texto = ArgumentCaptor.forClass(String.class);
		verify(telegram).editar(eq("t"), eq(CHAT), eq(MENSAJE_DEL_BOT), texto.capture(), eq(List.of()));
		assertThat(texto.getValue()).contains("Ya no estaba vigente");
	}

	@Test
	void sin_medio_de_pago_no_ofrece_confirmar() {
		elAsistentePropone(pago(null), List.of());

		escribe("Juan Strudel pagó 4500");

		ArgumentCaptor<String> texto = ArgumentCaptor.forClass(String.class);
		verify(telegram).editar(eq("t"), eq(CHAT), eq(PROGRESO), texto.capture(), eq(List.of()));
		assertThat(texto.getValue()).contains("medio de pago");
	}

	@Test
	void con_bloqueos_no_ofrece_confirmar() {
		elAsistentePropone(pago("EFECTIVO"), List.of("No tenés permiso para cobrar."));

		escribe("Juan Strudel pagó 4500 en efectivo");

		verify(telegram).editar(eq("t"), eq(CHAT), eq(PROGRESO), eq("No lo puedo cargar: No tenés permiso para cobrar."),
				eq(List.of()));
	}

	@Test
	void un_boton_de_una_propuesta_que_no_esta_en_memoria_avisa_que_no_esta_vigente() {
		toca(USUARIO, "a:deadbeef:c");

		verify(telegram).contestarBoton("t", "cb", MensajesDeTelegram.NO_VIGENTE);
		verify(acciones, never()).confirmar(any(), anyLong(), anyLong(), any());
		verify(telegram, never()).enviar(anyString(), anyLong(), isNull(), anyString(), any());
	}
}
