package com.akine.notification.domain;

import com.akine.notification.spi.NotificationType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Redaccion de los mails de 01.02 (RF-M26-001).
 *
 * <p>Dos cosas se prueban aca y no en otro lado: que ningun tipo que necesita enlace pueda
 * redactarse sin uno —un mail de activacion sin enlace es un mail inutil que igual consume el
 * token—, y que el aviso "ya tenes cuenta" no lleve ningun enlace, porque es el que se manda a
 * un email que quizas no le pertenece a quien disparo el registro (challenge D-4).
 */
class EmailTemplatesTest {

	private static final String DESTINATARIO = "ana.gomez@ejemplo.test";
	private static final String ENLACE = "https://app.akine.test/activar?token=SINTETICO";

	@ParameterizedTest(name = "{0}")
	@EnumSource(value = NotificationType.class, names = {
			"ACTIVACION_CUENTA", "INVITACION_COLABORADOR", "RECUPERACION_PASSWORD"})
	@DisplayName("un tipo que necesita enlace no se puede redactar sin uno")
	void sin_enlace_no_se_redacta(NotificationType tipo) {
		// El token de un solo uso ya se emitio cuando se llega aca. Mandar el mail sin el enlace
		// quema el token y obliga a la persona a pedir otro sin entender por que.
		assertThatThrownBy(() -> EmailTemplates.render(tipo, DESTINATARIO, SanitizedPayload.vacio(), null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining(tipo.name());

		assertThatThrownBy(() -> EmailTemplates.render(tipo, DESTINATARIO, SanitizedPayload.vacio(), "  "))
				.isInstanceOf(IllegalArgumentException.class);
	}

	/** U-46 (d): el aviso de clase dice fecha, hora y sede; el titulo releido de una fila vieja no. */
	@ParameterizedTest(name = "{0}")
	@EnumSource(value = NotificationType.class, names = {"CLASE_MODIFICADA", "CUPO_LIBERADO"})
	@DisplayName("los avisos de clase no nombran la clase")
	void los_avisos_de_clase_no_nombran_la_clase(NotificationType tipo) {
		SanitizedPayload filaVieja = SanitizedPayload.fromJson(
				"{\"nombre\":\"Ana\",\"claseTitulo\":\"Rehabilitacion post-ACV\","
						+ "\"claseInicio\":\"20/10/2026 a las 18:00\","
						+ "\"consultorioNombre\":\"Sede Centro\"}");

		EmailMessage mensaje = EmailTemplates.render(tipo, DESTINATARIO, filaVieja, null);

		assertThat(mensaje.asunto() + mensaje.cuerpo()).doesNotContain("Rehabilitacion");
		assertThat(mensaje.cuerpo())
				.startsWith("Hola Ana,")
				.contains("clase del 20/10/2026 a las 18:00 en Sede Centro.");
	}

	@Test
	@DisplayName("la activacion lleva el enlace y avisa que se usa una sola vez")
	void la_activacion_lleva_el_enlace() {
		EmailMessage mensaje = EmailTemplates.render(
				NotificationType.ACTIVACION_CUENTA,
				DESTINATARIO,
				SanitizedPayload.of(Map.of("nombre", "Ana")),
				ENLACE);

		assertThat(mensaje.destinatario()).isEqualTo(DESTINATARIO);
		assertThat(mensaje.asunto()).isEqualTo("Activa tu cuenta de AKINE");
		assertThat(mensaje.cuerpo())
				.startsWith("Hola Ana,")
				.contains(ENLACE)
				.contains("una sola vez")
				.endsWith("El equipo de AKINE");
	}

	@Test
	@DisplayName("la invitacion nombra a quien invita y a la organizacion")
	void la_invitacion_nombra_al_que_invita() {
		EmailMessage mensaje = EmailTemplates.render(
				NotificationType.INVITACION_COLABORADOR,
				DESTINATARIO,
				SanitizedPayload.of(Map.of(
						"nombre", "Ana",
						"organizacionNombre", "Kine Sur",
						"invitadoPor", "Dr. Ruiz")),
				ENLACE);

		assertThat(mensaje.asunto()).isEqualTo("Te invitaron a trabajar en Kine Sur");
		assertThat(mensaje.cuerpo())
				.contains("Dr. Ruiz")
				.contains("Kine Sur")
				.contains(ENLACE);
	}

	@Test
	@DisplayName("la invitacion del duenio de un centro nuevo le da la bienvenida y no nombra a quien invita")
	void la_invitacion_del_duenio_da_la_bienvenida() {
		EmailMessage mensaje = EmailTemplates.render(
				NotificationType.INVITACION_COLABORADOR,
				DESTINATARIO,
				SanitizedPayload.of(Map.of(
						"organizacionNombre", "Kine Sur",
						"invitadoPor", "Soporte AKINE",
						"altaDeCentro", "si")),
				ENLACE);

		assertThat(mensaje.asunto()).isEqualTo("Tu centro Kine Sur ya esta en AKINE");
		assertThat(mensaje.cuerpo())
				.contains("bienvenida")
				.contains("Kine Sur")
				.contains(ENLACE)
				.doesNotContain("Soporte AKINE")
				.doesNotContain("te invito");
	}

	@Test
	@DisplayName("la invitacion de un paciente habla del portal y pide el documento, no de trabajo")
	void la_invitacion_del_paciente_habla_del_portal() {
		EmailMessage mensaje = EmailTemplates.render(
				NotificationType.INVITACION_COLABORADOR,
				DESTINATARIO,
				SanitizedPayload.of(Map.of(
						"organizacionNombre", "Kine Sur",
						"invitadoPor", "Ana Recepcion",
						"paraPaciente", "si")),
				ENLACE);

		assertThat(mensaje.asunto()).isEqualTo("Tu acceso a Kine Sur");
		assertThat(mensaje.cuerpo())
				.contains("portal para pacientes")
				.contains("numero de documento")
				.contains(ENLACE)
				.doesNotContain("trabajar");
	}

	@Test
	@DisplayName("la invitacion sin datos de render usa textos neutros y no imprime null")
	void la_invitacion_sin_datos_usa_textos_neutros() {
		// "Hola null," y "null te invito a null" es el bug clasico de un template con getters
		// directos sobre un payload incompleto, y se ve recien cuando ya salio el mail.
		EmailMessage mensaje = EmailTemplates.render(
				NotificationType.INVITACION_COLABORADOR,
				DESTINATARIO,
				SanitizedPayload.vacio(),
				ENLACE);

		assertThat(mensaje.asunto()).isEqualTo("Te invitaron a trabajar en AKINE");
		assertThat(mensaje.cuerpo())
				.doesNotContain("null")
				.startsWith("Hola,")
				.contains("Un administrador")
				.contains("su organizacion");
	}

	@Test
	@DisplayName("la recuperacion no afirma que la contrasena haya cambiado")
	void la_recuperacion_no_afirma_el_cambio() {
		EmailMessage mensaje = EmailTemplates.render(
				NotificationType.RECUPERACION_PASSWORD,
				DESTINATARIO,
				SanitizedPayload.vacio(),
				ENLACE);

		assertThat(mensaje.asunto()).isEqualTo("Restablece tu contrasena de AKINE");
		// Quien recibe esto puede no haberlo pedido: el texto tiene que dejarlo tranquilo sin
		// obligarlo a hacer nada.
		assertThat(mensaje.cuerpo())
				.contains(ENLACE)
				.contains("tu contrasena sigue igual");
	}

	@Test
	@DisplayName("el aviso de cuenta existente no lleva ningun enlace")
	void el_aviso_de_cuenta_existente_no_lleva_enlace() {
		// Este mail se manda ante un registro con un email ya usado, para que la API pueda
		// responder 202 uniforme sin revelar existencia. Si llevara un enlace de acceso,
		// cualquiera podria dispararle a la casilla de otro un enlace vivo.
		EmailMessage mensaje = EmailTemplates.render(
				NotificationType.CUENTA_YA_REGISTRADA,
				DESTINATARIO,
				SanitizedPayload.of(Map.of("nombre", "Ana")),
				null);

		assertThat(mensaje.asunto()).isEqualTo("Ya tenes una cuenta en AKINE");
		assertThat(mensaje.cuerpo())
				.doesNotContain("http")
				.doesNotContain("enlace")
				.contains("Inicia sesion");
	}

	@Test
	@DisplayName("el aviso de turno reservado dice fecha, hora, sede y servicio")
	void el_turno_reservado_dice_cuando_y_donde() {
		EmailMessage mensaje = EmailTemplates.render(
				NotificationType.TURNO_RESERVADO,
				DESTINATARIO,
				SanitizedPayload.of(Map.of(
						"nombre", "Ana",
						"turnoInicio", "01/03/2027 a las 09:00",
						"consultorioNombre", "Sede Centro",
						"servicioNombre", "Kinesiologia")),
				null);

		assertThat(mensaje.asunto()).isEqualTo("Tu turno en Sede Centro");
		assertThat(mensaje.cuerpo())
				.startsWith("Hola Ana,")
				.contains("turno de Kinesiologia para el 01/03/2027 a las 09:00 en Sede Centro")
				.doesNotContain("http");
	}

	@Test
	@DisplayName("con inicio y fin el aviso trae el enlace para agendarlo en Google Calendar, sin profesional")
	void el_turno_reservado_se_puede_agendar() {
		EmailMessage mensaje = EmailTemplates.render(
				NotificationType.TURNO_RESERVADO,
				DESTINATARIO,
				SanitizedPayload.of(Map.of(
						"nombre", "Ana",
						"turnoInicio", "01/03/2027 a las 09:00",
						"consultorioNombre", "Sede Centro",
						"servicioNombre", "Kinesiologia",
						"calendarioInicio", "20270301T120000Z",
						"calendarioFin", "20270301T124500Z")),
				null);

		assertThat(mensaje.cuerpo()).contains(
				"Agregalo a tu Google Calendar: https://calendar.google.com/calendar/render?action=TEMPLATE"
						+ "&text=Turno%20de%20Kinesiologia%20-%20Sede%20Centro"
						+ "&dates=20270301T120000Z/20270301T124500Z")
				.contains("&location=Sede%20Centro");
	}

	@Test
	@DisplayName("la inscripcion a una clase se avisa con el enlace para agendarla y sin el titulo")
	void la_inscripcion_a_clase_se_puede_agendar() {
		EmailMessage mensaje = EmailTemplates.render(
				NotificationType.INSCRIPCION_A_CLASE,
				DESTINATARIO,
				SanitizedPayload.of(Map.of(
						"nombre", "Ana",
						"claseInicio", "02/03/2027 a las 18:00",
						"consultorioNombre", "Sede Centro",
						"calendarioInicio", "20270302T210000Z",
						"calendarioFin", "20270302T220000Z")),
				null);

		assertThat(mensaje.asunto()).isEqualTo("Tu clase en Sede Centro");
		assertThat(mensaje.cuerpo())
				.contains("Te inscribimos en la clase del 02/03/2027 a las 18:00 en Sede Centro.")
				.contains("&text=Clase%20-%20Sede%20Centro&dates=20270302T210000Z/20270302T220000Z");
	}

	@Test
	@DisplayName("V140: con direccion publica el aviso dice la direccion, y con coordenadas el enlace para llegar")
	void el_turno_reservado_dice_como_llegar() {
		EmailMessage conCoordenadas = EmailTemplates.render(
				NotificationType.TURNO_RESERVADO,
				DESTINATARIO,
				SanitizedPayload.of(Map.of(
						"nombre", "Ana",
						"turnoInicio", "01/03/2027 a las 09:00",
						"consultorioNombre", "Sede Centro",
						"consultorioDireccion", "Av. Colon 1234, Cordoba, AR",
						"consultorioLatitud", "-31.420083",
						"consultorioLongitud", "-64.188776")),
				null);

		assertThat(conCoordenadas.cuerpo())
				.contains("en Sede Centro.\nDireccion: Av. Colon 1234, Cordoba, AR")
				.contains("Como llegar: https://www.google.com/maps/dir/?api=1&destination=-31.420083,-64.188776");

		// Direccion sin coordenadas: la linea de la direccion y ningun enlace.
		EmailMessage sinCoordenadas = EmailTemplates.render(
				NotificationType.TURNO_CANCELADO,
				DESTINATARIO,
				SanitizedPayload.of(Map.of(
						"consultorioNombre", "Sede Centro",
						"consultorioDireccion", "Av. Colon 1234, Cordoba, AR")),
				null);

		assertThat(sinCoordenadas.cuerpo())
				.contains("Direccion: Av. Colon 1234, Cordoba, AR")
				.doesNotContain("http");
	}

	@Test
	@DisplayName("el aviso de reprogramacion dice de donde a donde se movio el turno")
	void el_turno_reprogramado_dice_de_donde_a_donde() {
		EmailMessage mensaje = EmailTemplates.render(
				NotificationType.TURNO_REPROGRAMADO,
				DESTINATARIO,
				SanitizedPayload.of(Map.of(
						"turnoInicio", "08/03/2027 a las 10:30",
						"turnoInicioAnterior", "01/03/2027 a las 09:00")),
				null);

		assertThat(mensaje.cuerpo())
				.contains("del 01/03/2027 a las 09:00 paso al 08/03/2027 a las 10:30");
	}

	@Test
	@DisplayName("el cambio de sede dice en un solo aviso que cambio: sede, hora y profesional, sin nombrarlo")
	void el_turno_modificado_lista_los_cambios() {
		EmailMessage mensaje = EmailTemplates.render(
				NotificationType.TURNO_REPROGRAMADO,
				DESTINATARIO,
				SanitizedPayload.of(Map.of(
						"turnoInicio", "08/03/2027 a las 10:30",
						"turnoInicioAnterior", "01/03/2027 a las 09:00",
						"consultorioNombre", "Sede Norte",
						"consultorioNombreAnterior", "Sede Centro",
						"cambioProfesional", "si")),
				null);

		assertThat(mensaje.asunto()).isEqualTo("Cambio tu turno en Sede Norte");
		assertThat(mensaje.cuerpo())
				.contains("- Sede: antes Sede Centro, ahora Sede Norte")
				.contains("- Fecha y hora: antes 01/03/2027 a las 09:00, ahora 08/03/2027 a las 10:30")
				.contains("- Profesional: te va a atender otro profesional")
				.doesNotContain("Box")
				.doesNotContain("cancel");
	}

	@ParameterizedTest(name = "{0}")
	@EnumSource(value = NotificationType.class, names = {
			"TURNO_RESERVADO", "TURNO_CANCELADO", "TURNO_REPROGRAMADO"})
	@DisplayName("un aviso de turno sin datos usa textos neutros y no imprime null")
	void el_turno_sin_datos_no_imprime_null(NotificationType tipo) {
		EmailMessage mensaje = EmailTemplates.render(tipo, DESTINATARIO, SanitizedPayload.vacio(), null);

		assertThat(mensaje.asunto()).doesNotContain("null").endsWith("AKINE");
		assertThat(mensaje.cuerpo()).doesNotContain("null").startsWith("Hola,");
	}

	@Test
	@DisplayName("AKINE-08.08: el aviso de vencimiento dice producto, fecha y saldo, y si se renueva solo")
	void el_aviso_de_vencimiento_de_pase() {
		EmailMessage renovable = EmailTemplates.render(NotificationType.PASE_POR_VENCER, DESTINATARIO,
				SanitizedPayload.of(java.util.Map.of("nombre", "Ana", "productoNombre", "Abono Pilates",
						"paseVencimiento", "30/11/2026", "creditosDisponibles", "3",
						"renovacionAutomatica", "si")), null);
		EmailMessage sinDatos = EmailTemplates.render(NotificationType.PASE_POR_VENCER, DESTINATARIO,
				SanitizedPayload.vacio(), null);
		EmailMessage saldo = EmailTemplates.render(NotificationType.PASE_SALDO_BAJO, DESTINATARIO,
				SanitizedPayload.vacio(), null);

		assertThat(renovable.asunto()).isEqualTo("Tu Abono Pilates vence pronto");
		assertThat(renovable.cuerpo()).contains("vale hasta el 30/11/2026, con 3 clase(s)")
				.contains("Se va a renovar automaticamente");
		assertThat(sinDatos.cuerpo()).doesNotContain("null").contains("comunicate con el centro para renovarlo");
		assertThat(saldo.cuerpo()).doesNotContain("null").startsWith("Hola,");
	}

	@Test
	@DisplayName("DP-40: el aviso de renovacion apagada dice cuantos abonos, la sede y quien la habia autorizado")
	void el_aviso_de_renovacion_apagada() {
		EmailMessage completo = EmailTemplates.render(NotificationType.ABONO_RENOVACION_APAGADA, DESTINATARIO,
				SanitizedPayload.of(java.util.Map.of("nombre", "Ana", "consultorioNombre", "Sede Centro",
						"abonosAfectados", "2", "renovacionAutorizadaPor", "Juan Perez")), null);
		EmailMessage sinDatos = EmailTemplates.render(NotificationType.ABONO_RENOVACION_APAGADA, DESTINATARIO,
				SanitizedPayload.vacio(), null);

		assertThat(completo.asunto()).isEqualTo("Se apago la renovacion automatica de abonos en Sede Centro");
		assertThat(completo.cuerpo()).startsWith("Hola Ana")
				.contains("de 2 abono(s) en Sede Centro que habia autorizado Juan Perez");
		assertThat(sinDatos.asunto()).isEqualTo("Se apago la renovacion automatica de abonos");
		assertThat(sinDatos.cuerpo()).doesNotContain("null").contains("de uno o mas abono(s), porque");
	}

	@ParameterizedTest
	@EnumSource(NotificationType.class)
	@DisplayName("ningun template deja el cuerpo o el asunto vacios")
	void ningun_template_queda_vacio(NotificationType tipo) {
		EmailMessage mensaje = EmailTemplates.render(
				tipo, DESTINATARIO, SanitizedPayload.vacio(),
				tipo.requiereEnlaceSeguro() ? ENLACE : null);

		// Meta-test: un tipo nuevo sin rama en el switch no compila, pero uno con una rama que
		// arma un mensaje incompleto si pasaria inadvertido hasta el envio.
		assertThat(mensaje.asunto()).isNotBlank();
		assertThat(mensaje.cuerpo()).isNotBlank();
		assertThat(mensaje.destinatario()).isEqualTo(DESTINATARIO);
	}

	@Test
	@DisplayName("los avisos de la prueba gratis dicen el centro, el fin y que no se borra nada")
	void avisos_de_prueba_gratis() {
		SanitizedPayload datos = SanitizedPayload.of(Map.of(
				"nombre", "Ana", "organizacionNombre", "Estudio Sintetico", "pruebaVencimiento", "18/12/2026",
				"pedidoServicios", "Actividades", "pedidoSedes", "Hasta 3"));

		EmailMessage porVencer = EmailTemplates.render(NotificationType.PRUEBA_POR_VENCER, DESTINATARIO, datos, null);
		EmailMessage vencida = EmailTemplates.render(NotificationType.PRUEBA_VENCIDA, DESTINATARIO, datos, null);
		EmailMessage pedido = EmailTemplates.render(NotificationType.PEDIDO_DE_PRUEBA_RECIBIDO, DESTINATARIO, datos, null);

		assertThat(porVencer.asunto()).contains("18/12/2026");
		assertThat(porVencer.cuerpo()).contains("Hola Ana", "Estudio Sintetico", "solo lectura", "no se borra nada");
		assertThat(vencida.cuerpo()).contains("Estudio Sintetico", "solo lectura", "No se borro nada");
		assertThat(pedido.asunto()).contains("Estudio Sintetico");
		assertThat(pedido.cuerpo()).contains("Servicios: Actividades", "Sedes: Hasta 3", "Pedidos de prueba");
	}

	@Test
	@DisplayName("los templates son puros: la clase no se instancia")
	void la_clase_no_se_instancia() throws Exception {
		assertThat(Modifier.isFinal(EmailTemplates.class.getModifiers())).isTrue();

		Constructor<EmailTemplates> constructor = EmailTemplates.class.getDeclaredConstructor();
		assertThat(Modifier.isPrivate(constructor.getModifiers())).isTrue();
		constructor.setAccessible(true);
		assertThat(constructor.newInstance()).isNotNull();
	}
}
