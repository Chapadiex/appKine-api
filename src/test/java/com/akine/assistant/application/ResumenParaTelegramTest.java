package com.akine.assistant.application;

import com.akine.assistant.spi.DatosDePersona;
import com.akine.assistant.spi.Tarjeta.ImputacionEnTarjeta;
import com.akine.assistant.spi.Tarjeta.OpcionDeTarjeta;
import com.akine.assistant.spi.Tarjeta.TarjetaDeAtencion;
import com.akine.assistant.spi.Tarjeta.TarjetaDeLlegada;
import com.akine.assistant.spi.Tarjeta.TarjetaDePaciente;
import com.akine.assistant.spi.Tarjeta.TarjetaDePago;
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
}
