package com.akine.notification.domain;

import com.akine.notification.domain.exception.SensitiveContentException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Datos de render del outbox (RN-M26-002, T-11).
 *
 * <p>Lo que estos tests sostienen: que el outbox NO pueda contener un token ni un enlace,
 * aunque el modulo productor se equivoque. La tabla se consulta para diagnosticar, se reintenta
 * desde una pantalla administrativa y termina en los backups; un token guardado ahi es una
 * credencial persistida, que es exactamente lo que RN-M02-003 prohibe.
 */
class SanitizedPayloadTest {

	@Test
	@DisplayName("La lista blanca de claves es exactamente la del diseno")
	void la_lista_blanca_es_la_del_diseno() {
		// Escrita a mano: agregar una clave tiene que ser una decision visible en el diff de
		// este test, no un descuido que pase inadvertido.
		assertThat(SanitizedPayload.CLAVES_PERMITIDAS)
				.containsExactlyInAnyOrder("nombre", "organizacionNombre", "invitadoPor", "altaDeCentro",
						// Portal del paciente: la invitacion de un paciente lleva otro texto.
						"paraPaciente",
						// AKINE-08.02: lo minimo para que un aviso de clase diga de que clase
						// habla. Que agregarlas obligue a tocar este test es exactamente lo que el
						// test existe para conseguir.
						// U-46 (d): sin "claseTitulo"; el aviso dice fecha, hora y sede.
						"claseInicio", "consultorioNombre",
						// AKINE E-5: los avisos de turno. Fecha, hora y servicio; nada clinico.
						"turnoInicio", "turnoInicioAnterior", "servicioNombre",
						// V140: direccion y coordenadas de la sede, solo si la sede las publica. Dato
						// del centro, no de la persona; el enlace lo arma el template.
						"consultorioDireccion", "consultorioLatitud", "consultorioLongitud",
						// Google Calendar (26/11/2026): inicio y fin del turno o la clase en UTC. Dos
						// instantes y nada mas; el enlace lo arma el template, como el de "como llegar".
						"calendarioInicio", "calendarioFin",
						// "Tu turno cambio": sede de antes y marcas sin nombre de profesional o box.
						"consultorioNombreAnterior", "cambioProfesional", "cambioEspacio",
						// AKINE-08.08: los avisos de pases (RF-M26-008). Producto, vencimiento y saldo.
						"productoNombre", "paseVencimiento", "creditosDisponibles", "renovacionAutomatica",
						// DP-40 (U-43): al administrador, cuantos abonos y quien los habia autorizado.
						"abonosAfectados", "renovacionAutorizadaPor",
						// 08/12/2026: el comprobante fiscal que viaja adjunto.
						"comprobanteDescripcion", "comprobanteImporte", "comprobanteFecha",
						// Prueba gratis (18/11/2026).
						"pruebaVencimiento", "pedidoServicios", "pedidoSedes",
						// Pago con Mercado Pago a revisar (27/11/2026): motivo y estado.
						"pagoMotivo", "pagoEstado",
						"diasRestantes", "suscripcionVencimiento", "suscripcionSoloLectura", "suscripcionCierre");
	}

	@ParameterizedTest(name = "clave fuera de la lista blanca: {0}")
	@ValueSource(strings = {"enlace", "url", "token", "link", "activationLink", "Nombre", "NOMBRE"})
	@DisplayName("Una clave fuera de la lista blanca hace fallar el encolado")
	void una_clave_fuera_de_la_lista_blanca_falla(String clave) {
		// No existe ninguna clave "enlace" ni "token" que alguien pueda completar por error, y
		// las variantes de mayusculas tampoco cuelan: la comparacion es exacta.
		assertThatThrownBy(() -> SanitizedPayload.of(Map.of(clave, "algo")))
				.isInstanceOf(SensitiveContentException.class)
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining(clave);
	}

	@Test
	@DisplayName("El error de contenido sensible nunca incluye el valor ofensivo")
	void el_error_no_incluye_el_valor_ofensivo() {
		String secreto = "https://app.akine.com/activar?token=SUPERSECRETO";

		Throwable error = org.assertj.core.api.Assertions.catchThrowable(
				() -> SanitizedPayload.of(Map.of("nombre", secreto)));

		// Si el mensaje llevara el valor, el token terminaria en el log de errores: justo el
		// lugar del que lo estamos sacando.
		assertThat(error).isInstanceOf(SensitiveContentException.class);
		assertThat(error.getMessage())
				.doesNotContain("SUPERSECRETO")
				.doesNotContain("app.akine.com")
				.contains("nombre");
	}

	@ParameterizedTest(name = "valor con pinta de enlace o secreto: {0}")
	@ValueSource(strings = {
			"https://app.akine.com/activar?token=abc",
			"http://localhost:4200/reset",
			"mailto://algo",
			"activar?token=abc",
			"algo&token=abc",
			"Bearer eyJhbGciOi",
			"un JWT cualquiera",
			"mi password es 1234",
			"el secret del relay",
			"apikey del proveedor",
			"api-key del proveedor"})
	@DisplayName("Un valor con pinta de enlace o secreto se rechaza aunque la clave sea valida")
	void un_valor_sospechoso_se_rechaza(String valor) {
		// Segunda barrera: la lista blanca de claves no alcanza, porque
		// nombre="https://.../activar?token=..." entra por una clave perfectamente legitima.
		assertThatThrownBy(() -> SanitizedPayload.of(Map.of("nombre", valor)))
				.isInstanceOf(SensitiveContentException.class);
	}

	@Test
	@DisplayName("Una cadena opaca de alta entropia se rechaza aunque no diga token")
	void una_cadena_opaca_se_rechaza() {
		// Tercera barrera, la del ultimo recurso: un token pegado sin ninguna etiqueta que lo
		// delate. Un nombre propio nunca es una cadena de 24+ caracteres sin espacios que
		// mezcla mayusculas, minusculas y digitos.
		assertThatThrownBy(() -> SanitizedPayload.of(
				Map.of("nombre", "aB3xY7zQ9wE1rT5yU8iO2pA6s")))
				.isInstanceOf(SensitiveContentException.class)
				.hasMessageContaining("alta entropia");
	}

	@Test
	@DisplayName("Un valor demasiado largo se rechaza: no es un dato de render")
	void un_valor_demasiado_largo_se_rechaza() {
		assertThatThrownBy(() -> SanitizedPayload.of(Map.of("nombre", "a".repeat(201))))
				.isInstanceOf(SensitiveContentException.class)
				.hasMessageContaining("200");

		assertThatCode(() -> SanitizedPayload.of(Map.of("nombre", "a".repeat(200))))
				.doesNotThrowAnyException();
	}

	@Test
	@DisplayName("V140: la direccion formateada de la sede puede pasar de 200 sin perderse")
	void la_direccion_de_la_sede_tiene_tope_propio() {
		String direccion = ("Avenida Presidente Doctor Raul Ricardo Alfonsin 12345, "
				+ "Torre 2 piso 14 oficina 1401, Ciudad Autonoma de Buenos Aires, "
				+ "Provincia de Buenos Aires, C1426AAN ").repeat(3).trim();
		assertThat(direccion.length()).isBetween(201, 500);

		assertThatCode(() -> SanitizedPayload.of(Map.of("consultorioDireccion", direccion)))
				.doesNotThrowAnyException();
		assertThatThrownBy(() -> SanitizedPayload.of(Map.of("consultorioDireccion", "a".repeat(501))))
				.isInstanceOf(SensitiveContentException.class)
				.hasMessageContaining("500");
	}

	@Test
	@DisplayName("Los nombres propios normales pasan sin problema")
	void los_nombres_normales_pasan() {
		// Si la heuristica fuera demasiado agresiva, encolar una invitacion legitima fallaria
		// y la persona nunca la recibiria: el falso positivo tambien tiene costo.
		SanitizedPayload payload = SanitizedPayload.of(new LinkedHashMap<>(Map.of(
				"nombre", "Maria Jose Perez-Gutierrez")));

		assertThat(payload.get("nombre")).isEqualTo("Maria Jose Perez-Gutierrez");
	}

	@Test
	@DisplayName("Un payload nulo o vacio equivale al payload vacio")
	void un_payload_nulo_es_vacio() {
		assertThat(SanitizedPayload.of(null).asMap()).isEmpty();
		assertThat(SanitizedPayload.of(Map.of()).asMap()).isEmpty();
		assertThat(SanitizedPayload.vacio().toJson()).isEqualTo("{}");
	}

	@Test
	@DisplayName("Un valor nulo se guarda como cadena vacia y no como la palabra null")
	void un_valor_nulo_se_guarda_vacio() {
		Map<String, String> datos = new LinkedHashMap<>();
		datos.put("nombre", null);

		SanitizedPayload payload = SanitizedPayload.of(datos);

		// "Hola null," en el asunto de un mail a una persona real es el bug clasico de esto.
		assertThat(payload.get("nombre")).isEmpty();
		assertThat(payload.getOrDefault("nombre", "Hola")).isEqualTo("Hola");
	}

	@Test
	@DisplayName("getOrDefault cubre la clave ausente y la vacia por igual")
	void get_or_default_cubre_ausente_y_vacia() {
		SanitizedPayload payload = SanitizedPayload.of(Map.of("nombre", "Ana"));

		assertThat(payload.getOrDefault("nombre", "X")).isEqualTo("Ana");
		assertThat(payload.getOrDefault("organizacionNombre", "AKINE")).isEqualTo("AKINE");
		assertThat(payload.get("organizacionNombre")).isNull();
	}

	@Test
	@DisplayName("El JSON conserva el orden de declaracion de las claves")
	void el_json_conserva_el_orden() {
		Map<String, String> datos = new LinkedHashMap<>();
		datos.put("nombre", "Ana");
		datos.put("organizacionNombre", "Kine Sur");

		assertThat(SanitizedPayload.of(datos).toJson())
				.isEqualTo("{\"nombre\":\"Ana\",\"organizacionNombre\":\"Kine Sur\"}");
	}

	@Test
	@DisplayName("Ida y vuelta a JSON con comillas, comas y saltos de linea")
	void ida_y_vuelta_con_caracteres_dificiles() {
		// La serializacion es a mano: si el escapado se rompiera, un apostrofo en un apellido
		// dejaria la fila con un JSON invalido que nadie puede releer, y la notificacion no
		// saldria nunca.
		Map<String, String> datos = new LinkedHashMap<>();
		datos.put("nombre", "Ana \"la jefa\", O'Connor\\Smith");
		datos.put("invitadoPor", "linea1\nlinea2\ttab");

		SanitizedPayload original = SanitizedPayload.of(datos);
		SanitizedPayload releido = SanitizedPayload.fromJson(original.toJson());

		assertThat(releido.asMap()).isEqualTo(original.asMap());
	}

	@Test
	@DisplayName("Una coma dentro de un valor no parte el JSON en dos claves")
	void una_coma_dentro_del_valor_no_parte_el_json() {
		SanitizedPayload releido = SanitizedPayload.fromJson(
				"{\"nombre\":\"Perez, Ana\",\"invitadoPor\":\"Dr. Ruiz\"}");

		assertThat(releido.get("nombre")).isEqualTo("Perez, Ana");
		assertThat(releido.get("invitadoPor")).isEqualTo("Dr. Ruiz");
	}

	/**
	 * U-46 (d). Un aviso de clase encolado antes del cambio trae {@code claseTitulo}: tiene que
	 * salir igual, sin el titulo. Encolar uno nuevo con esa clave, en cambio, falla.
	 */
	@Test
	@DisplayName("Una clave retirada se descarta al releer y se rechaza al encolar")
	void clave_retirada() {
		SanitizedPayload releido = SanitizedPayload.fromJson(
				"{\"nombre\":\"Ana\",\"claseTitulo\":\"Rehabilitacion post-ACV\","
						+ "\"claseInicio\":\"20/10/2026 a las 18:00\"}");

		assertThat(releido.asMap())
				.doesNotContainKey("claseTitulo")
				.containsEntry("nombre", "Ana")
				.containsEntry("claseInicio", "20/10/2026 a las 18:00");
		assertThatThrownBy(() -> SanitizedPayload.of(Map.of("claseTitulo", "Pilates")))
				.isInstanceOf(SensitiveContentException.class);
	}

	@Test
	@DisplayName("Releer un payload vacio o nulo devuelve el payload vacio")
	void releer_vacio() {
		assertThat(SanitizedPayload.fromJson(null).asMap()).isEmpty();
		assertThat(SanitizedPayload.fromJson("   ").asMap()).isEmpty();
		assertThat(SanitizedPayload.fromJson("{}").asMap()).isEmpty();
		assertThat(SanitizedPayload.fromJson("{ }").asMap()).isEmpty();
	}

	@ParameterizedTest(name = "json invalido: {0}")
	@ValueSource(strings = {
			"no soy json",
			"[\"nombre\"]",
			"{\"nombre\":123}",
			"{nombre:\"Ana\"}",
			"{\"nombre\"}"})
	@DisplayName("Un JSON que no es un objeto plano de textos se rechaza al releerlo")
	void un_json_invalido_se_rechaza(String json) {
		assertThatThrownBy(() -> SanitizedPayload.fromJson(json))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("Una fila vieja con contenido hoy prohibido se rechaza al leerla, no se envia")
	void una_fila_vieja_con_contenido_prohibido_se_rechaza() {
		// La validacion en la lectura es lo que hace que endurecer las reglas alcance tambien
		// a lo que ya estaba guardado: si solo se validara al escribir, una fila encolada
		// antes del cambio seguiria saliendo con el enlace adentro.
		assertThatThrownBy(() -> SanitizedPayload.fromJson(
				"{\"nombre\":\"https://app.akine.com/activar\"}"))
				.isInstanceOf(SensitiveContentException.class);

		assertThatThrownBy(() -> SanitizedPayload.fromJson("{\"enlace\":\"algo\"}"))
				.isInstanceOf(SensitiveContentException.class);
	}

	@Test
	@DisplayName("El mapa expuesto es de solo lectura")
	void el_mapa_es_de_solo_lectura() {
		SanitizedPayload payload = SanitizedPayload.of(Map.of("nombre", "Ana"));

		// Si fuera mutable, alguien podria agregarle una clave con el enlace despues de que
		// las tres barreras ya corrieron.
		assertThatThrownBy(() -> payload.asMap().put("nombre", "otro"))
				.isInstanceOf(UnsupportedOperationException.class);
	}

	/**
	 * El defecto que dejo el outbox entero clavado, y por que ningun test lo veia.
	 *
	 * <p>La columna {@code payload_sanitizado} es de tipo {@code json} en MySQL, y MySQL
	 * <b>normaliza</b> lo que guarda: lo que entra como {@code {"a":"b","c":"d"}} vuelve como
	 * {@code {"a": "b", "c": "d"}}, con un espacio despues de cada dos puntos y de cada coma.
	 *
	 * <p>El parser calculaba la posicion del separador sobre el par sin recortar y la aplicaba
	 * sobre el par recortado, asi que el espacio de adelante corria la ventana un caracter y la
	 * clave se llevaba puesta su comilla de cierre. El primer par no tiene espacio adelante —la
	 * llave abierta ya se saco— y por eso <b>un payload de una sola clave se leia bien</b>: los
	 * correos de activacion salian y los de invitacion, que llevan dos, no.
	 *
	 * <p>Los tests que habia releian {@code toJson()}, que escribe sin espacios. Nunca vieron el
	 * formato que devuelve la base, que es el unico que el worker lee de verdad.
	 */
	@Test
	@DisplayName("Relee el JSON tal como lo devuelve MySQL, con espacios entre los pares")
	void relee_el_formato_normalizado_por_mysql() {
		SanitizedPayload releido = SanitizedPayload.fromJson(
				"{\"invitadoPor\": \"Ana\", \"organizacionNombre\": \"Centro Kinesico\"}");

		assertThat(releido.asMap())
				.containsEntry("invitadoPor", "Ana")
				.containsEntry("organizacionNombre", "Centro Kinesico");
	}

	@Test
	@DisplayName("toString muestra las claves y jamas los valores")
	void to_string_no_muestra_valores() {
		// Un payload logueado entero devolveria al log lo que la clase existe para mantener
		// acotado; con las claves alcanza para diagnosticar.
		SanitizedPayload payload = SanitizedPayload.of(Map.of("nombre", "Ana Perez"));

		assertThat(payload.toString()).contains("nombre").doesNotContain("Ana Perez");
	}
}
