package com.akine.assistant.application;

import com.akine.assistant.spi.Tarjeta;
import com.akine.assistant.spi.Tarjeta.OpcionDeTarjeta;
import com.akine.assistant.spi.Tarjeta.TarjetaDeAtencion;
import com.akine.assistant.spi.Tarjeta.TratamientoEnTarjeta;
import org.junit.jupiter.api.Test;

import com.akine.assistant.domain.BotDeTelegram;
import com.akine.assistant.domain.TelegramAjustes;
import com.akine.assistant.domain.VinculoDeTelegram;
import com.akine.assistant.domain.exception.AsistenteCupoAgotadoException;
import com.akine.assistant.domain.exception.AsistenteSinServicioException;
import com.akine.assistant.domain.exception.DictadoNoDisponibleException;
import com.akine.platform.spi.modelo.ModeloSinServicioException;
import org.mockito.ArgumentCaptor;
import com.akine.assistant.domain.port.ClienteDeTelegram;
import com.akine.assistant.domain.port.ClienteDeTelegram.Novedad;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.platform.spi.identity.AccountIdentityDirectory;
import com.akine.platform.spi.tenant.TenantContextHolder;
import com.akine.platform.spi.tenant.TenantMembership;
import com.akine.platform.spi.tenant.TenantOperationalStatus;
import com.akine.assistant.domain.port.VinculosDeTelegram;
import com.akine.platform.spi.tenant.MembershipDirectory;
import java.time.Instant;
import java.util.Optional;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Lo que decide si una propuesta del asistente se puede ofrecer para confirmar desde Telegram. */
class MensajesDeTelegramTest {

	private static TarjetaDeAtencion atencion(Long turnoId, List<OpcionDeTarjeta> turnos, Long ofertaId,
			Long casoId, List<OpcionDeTarjeta> casos, List<TratamientoEnTarjeta> tratamientos) {
		return new TarjetaDeAtencion(7L, "Juan Strudel", turnoId, turnos, ofertaId, List.of(), casoId, casos,
				tratamientos, "Juan hizo movilidad de hombro", true, 0);
	}

	@Test
	void una_atencion_con_turno_unico_no_deja_nada_para_elegir() {
		assertThat(MensajesDeTelegram.eleccionPendiente(atencion(10L, List.of(), null, null, List.of(), List.of())))
				.isNull();
	}

	@Test
	void varios_turnos_hoy_piden_la_hora() {
		Tarjeta tarjeta = atencion(null, List.of(new OpcionDeTarjeta(1, "09:00"), new OpcionDeTarjeta(2, "11:00")),
				null, null, List.of(), List.of());
		assertThat(MensajesDeTelegram.eleccionPendiente(tarjeta)).contains("más de un turno");
	}

	@Test
	void varios_casos_abiertos_sin_elegir_piden_cual() {
		Tarjeta tarjeta = atencion(10L, List.of(), null, null,
				List.of(new OpcionDeTarjeta(3, "Caso N.º 1"), new OpcionDeTarjeta(4, "Caso N.º 2")), List.of());
		assertThat(MensajesDeTelegram.eleccionPendiente(tarjeta)).contains("caso clínico");
	}

	@Test
	void los_tratamientos_no_reconocidos_se_sacan_y_la_nota_queda() {
		TarjetaDeAtencion tarjeta = atencion(10L, List.of(), null, null, List.of(), List.of(
				new TratamientoEnTarjeta("movilidad de hombro", 5L, "Movilidad articular"),
				new TratamientoEnTarjeta("algo raro", null, null)));

		TarjetaDeAtencion limpia = (TarjetaDeAtencion) MensajesDeTelegram.sinTratamientosSueltos(tarjeta);

		assertThat(limpia.tratamientos()).extracting(TratamientoEnTarjeta::practicaId).containsExactly(5L);
		assertThat(limpia.nota()).isEqualTo(tarjeta.nota());
		assertThat(limpia.cerrar()).isTrue();
	}

	@Test
	void reconoce_los_comandos_propios_y_no_los_de_otros_bots() {
		assertThat(MensajesDeTelegram.comando("/vincular 123456", "kine_bot")).isEqualTo("vincular");
		assertThat(MensajesDeTelegram.comando("/Vincular@Kine_Bot 123456", "kine_bot")).isEqualTo("vincular");
		assertThat(MensajesDeTelegram.comando("/vincular@otro_bot 123456", "kine_bot")).isEmpty();
		assertThat(MensajesDeTelegram.comando("Juan hizo 3 series", "kine_bot")).isNull();
	}

	@Test
	void con_el_cupo_agotado_contesta_el_mensaje_del_cupo() {
		assertThat(contestaAnte(new AsistenteCupoAgotadoException(new IllegalStateException())))
				.isEqualTo(AsistenteCupoAgotadoException.MENSAJE_AL_USUARIO);
	}

	@Test
	void sin_servicio_contesta_lo_mismo_que_el_asistente_y_no_que_pruebe_de_nuevo() {
		assertThat(contestaAnte(new AsistenteSinServicioException(AsistenteSinServicioException.Motivo.SIN_IA)))
				.isEqualTo(AsistenteSinServicioException.MENSAJE_AL_USUARIO);
		assertThat(contestaAnte(new DictadoNoDisponibleException(
				new ModeloSinServicioException(ModeloSinServicioException.Motivo.CUPO_AGOTADO))))
				.isEqualTo(ModeloSinServicioException.MENSAJE_CUPO_AGOTADO);
		assertThat(contestaAnte(new DictadoNoDisponibleException(
				new ModeloSinServicioException(ModeloSinServicioException.Motivo.SIN_CREDENCIAL))))
				.isEqualTo(ModeloSinServicioException.MENSAJE_AL_USUARIO);
	}

	@Test
	void una_caida_del_modelo_si_pide_probar_de_nuevo() {
		assertThat(contestaAnte(new DictadoNoDisponibleException(new IllegalStateException())))
				.isEqualTo(MensajesDeTelegram.REINTENTAR);
		assertThat(contestaAnte(new com.akine.assistant.domain.exception.ModeloNoDisponibleException(
				new IllegalStateException()))).isEqualTo(MensajesDeTelegram.REINTENTAR);
	}

	/** Lo que el bot contesta a un mensaje de texto cuando el asistente lanza {@code error}. */
	private static String contestaAnte(RuntimeException error) {
		var telegram = mock(ClienteDeTelegram.class);
		var vinculos = mock(VinculosDeTelegram.class);
		var memberships = mock(MembershipDirectory.class);
		var asistente = mock(AsistenteService.class);
		when(vinculos.delUsuario(1L, 5L)).thenReturn(Optional.of(
				new VinculoDeTelegram(1L, 2L, 3L, null, null, 5L, "Ana", Instant.now())));
		when(memberships.resolveMembership(eq(2L), eq(1L), eq(3L), any())).thenReturn(Optional.of(
				new TenantMembership(9L, "PROFESIONAL", TenantOperationalStatus.ACTIVA)));
		when(asistente.consultar(any(), eq(3L), any(), any(), any(), any(), any())).thenThrow(error);
		when(telegram.enviar(any(), org.mockito.ArgumentMatchers.anyLong(), any(), any(), any())).thenReturn(60L);
		var mensajes = new MensajesDeTelegram(new TelegramAjustes(true, "", 1000), telegram, vinculos, memberships,
				mock(TenantContextHolder.class), asistente, mock(AccionesDelAsistente.class), mock(DictadoService.class),
				mock(AccountIdentityDirectory.class), mock(ConsultorioDirectory.class), mock(AuditoriaDelAsistente.class));

		mensajes.procesar(new BotDeTelegram(1L, "t", 4L, "kine_bot", true, 0L, null, null),
				new Novedad(1L, 10L, 11L, 5L, "Ana", "turnos de hoy", null, null, null, null, null));

		// La respuesta convierte al «Leyendo tu mensaje…» (id 60) en el mensaje final.
		ArgumentCaptor<String> texto = ArgumentCaptor.forClass(String.class);
		verify(telegram).enviar(eq("t"), eq(10L), eq(11L), eq(MensajesDeTelegram.LEYENDO), eq(List.of()));
		verify(telegram).editar(eq("t"), eq(10L), eq(60L), texto.capture(), eq(List.of()));
		return texto.getValue();
	}
}
