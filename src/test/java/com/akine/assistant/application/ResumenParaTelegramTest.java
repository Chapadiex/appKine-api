package com.akine.assistant.application;

import com.akine.assistant.spi.DatosDePersona;
import com.akine.assistant.spi.Tarjeta.ImputacionEnTarjeta;
import com.akine.assistant.spi.Tarjeta.OpcionDeTarjeta;
import com.akine.assistant.spi.Tarjeta.TarjetaDeAtencion;
import com.akine.assistant.spi.Tarjeta.TarjetaDeLlegada;
import com.akine.assistant.spi.Tarjeta.TarjetaDePaciente;
import com.akine.assistant.spi.Tarjeta.TarjetaDePago;
import com.akine.assistant.spi.Tarjeta.TarjetaDeTurno;
import com.akine.assistant.spi.Tarjeta.TratamientoEnTarjeta;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Lo que el bot de Telegram muestra antes de confirmar: todo lo que se va a grabar, sin ids. */
class ResumenParaTelegramTest {

	private static final ZoneId BUENOS_AIRES = ZoneId.of("America/Argentina/Buenos_Aires");

	@Test
	void un_pago_dice_monto_medio_y_a_que_se_aplica() {
		TarjetaDePago pago = new TarjetaDePago(7L, "Juan Strudel", new BigDecimal("12500.50"), "TRANSFERENCIA", "ARS",
				List.of(new ImputacionEnTarjeta(70L, "Sesión", LocalDate.of(2026, 12, 10), new BigDecimal("10000"),
						new BigDecimal("10000")),
						new ImputacionEnTarjeta(71L, "Sesión", LocalDate.of(2026, 12, 11), new BigDecimal("5000"),
								BigDecimal.ZERO)),
				new BigDecimal("2500.50"), true);

		assertThat(ResumenParaTelegram.lineas(pago, BUENOS_AIRES)).containsExactly(
				"Paciente: Juan Strudel",
				"Monto: $ 12.500,5",
				"Medio: Transferencia",
				"Se aplica a Sesión del 10/12: $ 10.000",
				"Queda a favor: $ 2.500,5");
	}

	@Test
	void una_atencion_dice_turno_tratamientos_nota_y_si_cierra() {
		TarjetaDeAtencion atencion = new TarjetaDeAtencion(7L, "Juan Strudel", 10L,
				List.of(new OpcionDeTarjeta(10L, "10:30 · Kinesiología")), null, List.of(), null, List.of(),
				List.of(new TratamientoEnTarjeta("movilidad", 5L, "Movilidad articular")),
				"Movilidad de hombro, dolor 4 de 10", true, 0);

		assertThat(ResumenParaTelegram.lineas(atencion, BUENOS_AIRES)).containsExactly(
				"Paciente: Juan Strudel",
				"Turno: 10:30 · Kinesiología",
				"Tratamientos: Movilidad articular",
				"Nota: Movilidad de hombro, dolor 4 de 10",
				"Cierra la sesión");
	}

	@Test
	void la_llegada_dice_la_hora_en_la_zona_de_la_sede() {
		TarjetaDeLlegada llegada = new TarjetaDeLlegada(7L, "Juan Strudel", 10L, Instant.parse("2026-12-10T13:30:00Z"));

		assertThat(ResumenParaTelegram.lineas(llegada, BUENOS_AIRES))
				.containsExactly("Paciente: Juan Strudel", "Turno de las 10:30");
	}

	@Test
	void el_alta_lista_los_datos_dichos_y_el_cambio_muestra_antes_y_despues() {
		TarjetaDePaciente alta = new TarjetaDePaciente(null, null,
				new DatosDePersona("Ana", "Pérez", "30111222", "1155550000", null, LocalDate.of(1990, 5, 2)), "DNI",
				null, List.of(), false);
		assertThat(ResumenParaTelegram.lineas(alta, BUENOS_AIRES)).containsExactly(
				"Nombre: Ana Pérez", "Documento: DNI 30111222", "Teléfono: 1155550000", "Nacimiento: 02/05/1990");

		TarjetaDePaciente cambio = new TarjetaDePaciente(8L, 1L,
				new DatosDePersona(null, null, null, "1144440000", null, null), null,
				new DatosDePersona("Ana", "Pérez", null, "1155550000", null, null), List.of(), false);
		assertThat(ResumenParaTelegram.lineas(cambio, BUENOS_AIRES))
				.containsExactly("Teléfono: 1155550000 → 1144440000");
	}

	@Test
	void nombra_lo_que_no_se_reconocio_como_practica() {
		TarjetaDeAtencion atencion = new TarjetaDeAtencion(7L, "Juan", 10L, List.of(), null, List.of(), null,
				List.of(), List.of(new TratamientoEnTarjeta("algo raro", null, null)), "nota", true, 0);

		assertThat(ResumenParaTelegram.sinReconocer(atencion)).containsExactly("algo raro");
	}

	// Turno (maqueta del 10/12/2026): martes 15/12/2026 a las 10:00 en la sede.
	private static final LocalDate MARTES = LocalDate.of(2026, 12, 15);
	private static final Instant DIEZ = MARTES.atTime(10, 0).atZone(BUENOS_AIRES).toInstant();
	private static final List<OpcionDeTarjeta> SERVICIOS = List.of(new OpcionDeTarjeta(70L, "Kinesiología · 45 min"));
	private static final List<OpcionDeTarjeta> DOS = List.of(new OpcionDeTarjeta(11L, "Laura Gómez"),
			new OpcionDeTarjeta(12L, "Martín Ruiz"));

	private static OpcionDeTarjeta horario(int hora, int minuto) {
		Instant desde = MARTES.atTime(hora, minuto).atZone(BUENOS_AIRES).toInstant();
		return new OpcionDeTarjeta(desde.toEpochMilli(), String.format("%02d:%02d", hora, minuto));
	}

	private static TarjetaDeTurno turno(Long profesionalId, List<OpcionDeTarjeta> profesionales, Instant inicio,
			List<OpcionDeTarjeta> horarios, boolean conMail) {
		return new TarjetaDeTurno(7L, "Juan Strudel", 70L, SERVICIOS, profesionalId, profesionales, MARTES, inicio,
				horarios, null, "10:00", conMail);
	}

	@Test
	void un_turno_dice_servicio_profesional_dia_y_si_le_llega_el_aviso() {
		assertThat(ResumenParaTelegram.lineas(turno(11L, DOS, DIEZ, List.of(horario(10, 0)), true), BUENOS_AIRES))
				.containsExactly(
						"Servicio: Kinesiología · 45 min",
						"Profesional: Laura Gómez",
						"Día: martes 15/12/2026 a las 10:00",
						"Juan Strudel recibe el aviso por mail");
		assertThat(ResumenParaTelegram.lineas(turno(11L, DOS, DIEZ, List.of(), false), BUENOS_AIRES))
				.last().isEqualTo("Juan Strudel no tiene mail cargado: no le llega el aviso");
		assertThat(ResumenParaTelegram.eleccionDeTurno(turno(11L, DOS, DIEZ, List.of(horario(10, 0)), true))).isNull();
	}

	@Test
	void un_turno_ocupado_nombra_los_libres_del_dia_y_no_se_confirma() {
		String texto = ResumenParaTelegram.eleccionDeTurno(turno(11L, DOS, null,
				List.of(horario(9, 0), horario(11, 30), horario(12, 15), horario(16, 0)), true));

		assertThat(texto).isEqualTo("A las 10:00 Laura Gómez ya tiene un turno. Ese día tiene libre: 09:00, 11:30, "
				+ "12:15 y 16:00. Mandá el mensaje de nuevo con el horario, o reservalo desde AKINE.");
		assertThat(MensajesDeTelegram.eleccionPendiente(turno(11L, DOS, null, List.of(horario(9, 0)), true)))
				.startsWith("A las 10:00 Laura Gómez ya tiene un turno.");
	}

	@Test
	void un_turno_sin_profesional_dice_quienes_pueden_atender() {
		assertThat(ResumenParaTelegram.eleccionDeTurno(turno(null, DOS, DIEZ, List.of(horario(10, 0)), true)))
				.isEqualTo("Kinesiología el martes 15/12 a las 10:00 lo pueden atender Laura Gómez y Martín Ruiz. "
						+ "Mandá el mensaje de nuevo diciendo con quién.");
	}

	@Test
	void un_turno_sin_servicio_o_sin_libres_dice_que_falta() {
		TarjetaDeTurno sinServicio = new TarjetaDeTurno(7L, "Juan Strudel", null, List.of(
				new OpcionDeTarjeta(70L, "Kinesiología · 45 min"), new OpcionDeTarjeta(71L, "Fisioterapia · 30 min")),
				null, List.of(), MARTES, null, List.of(), null, "10:00", true);
		assertThat(ResumenParaTelegram.eleccionDeTurno(sinServicio))
				.contains("puede ser Kinesiología y Fisioterapia").endsWith("reservalo desde AKINE.");
		assertThat(ResumenParaTelegram.eleccionDeTurno(turno(11L, DOS, null, List.of(), true)))
				.isEqualTo("El martes 15/12 no hay horarios libres para Kinesiología con Laura Gómez. "
						+ "Mandá el mensaje de nuevo con otro día, o reservalo desde AKINE.");
	}
}
