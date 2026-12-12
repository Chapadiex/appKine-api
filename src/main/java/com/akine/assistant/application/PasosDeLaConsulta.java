package com.akine.assistant.application;

import java.util.Map;
import java.util.regex.Pattern;

/**
 * Lo que el asistente está haciendo mientras responde, dicho para quien espera: "Buscando a Juan Pérez entre los
 * pacientes", "Revisando la agenda". Cada paso se avisa cuando de verdad ocurre; no hay frases de relleno acá (las
 * que acompañan una espera larga las pone el cliente y no afirman nada concreto).
 *
 * <p>Los textos no llevan datos que el usuario no haya escrito: a lo sumo el nombre que buscó.
 */
@FunctionalInterface
public interface PasosDeLaConsulta {

	/** Para quien no muestra el progreso (Telegram, tests). */
	PasosDeLaConsulta NINGUNO = paso -> {
	};

	String LEYENDO = "Leyendo tu consulta";
	String ORDENANDO = "Ordenando lo que encontré";
	String VERIFICANDO = "Controlando que cada dato coincida con lo registrado";
	String CORRIGIENDO = "Encontré algo que no cerraba: lo reviso de nuevo";
	String ACLARANDO = "Viendo a qué persona te referís";
	String PROPONIENDO = "Preparando la propuesta para que la revises";
	String MANUAL = "Buscando en el manual cómo se hace";

	void paso(String texto);

	/** El paso de una herramienta de datos; una que no figura se dice en general. */
	static String deHerramienta(String nombre, Map<String, Object> entrada) {
		if ("buscar_persona".equals(nombre)) {
			Object texto = entrada == null ? null : entrada.get("texto");
			// Un documento no se repite en pantalla; un nombre sí, porque es lo que el usuario escribió.
			if (texto instanceof String s && !s.isBlank() && s.strip().length() <= 40 && !DIGITOS.matcher(s).find()) {
				return "Buscando a " + s.strip() + " entre las personas de la sede";
			}
			return "Buscando a la persona";
		}
		return HERRAMIENTAS.getOrDefault(nombre == null ? "" : nombre, "Consultando los datos de la sede");
	}

	Pattern DIGITOS = Pattern.compile("\\d");

	Map<String, String> HERRAMIENTAS = Map.ofEntries(
			Map.entry("datos_persona", "Abriendo los datos de la persona"),
			Map.entry("ficha_paciente", "Abriendo la ficha del paciente"),
			Map.entry("casos_persona", "Revisando sus casos clínicos"),
			Map.entry("estado_del_paciente", "Revisando cómo viene en sus casos"),
			Map.entry("seguimiento_de_mis_pacientes", "Revisando el seguimiento de tus pacientes"),
			Map.entry("turnos", "Revisando la agenda"),
			Map.entry("ausentes", "Revisando quién faltó"),
			Map.entry("agenda_del_dia", "Revisando la agenda del día"),
			Map.entry("agenda_espera_y_series", "Revisando la lista de espera y las series"),
			Map.entry("disponibilidad", "Buscando horarios libres"),
			Map.entry("horarios", "Revisando los horarios de atención"),
			Map.entry("atenciones", "Revisando las atenciones registradas"),
			Map.entry("practicas_aplicadas", "Revisando las prácticas aplicadas"),
			Map.entry("clases", "Revisando las clases"),
			Map.entry("pases", "Revisando los pases y abonos"),
			Map.entry("deudas_persona", "Mirando la cuenta corriente"),
			Map.entry("caja", "Revisando la caja"),
			Map.entry("egresos", "Revisando los egresos"),
			Map.entry("arancel_vigente", "Buscando el arancel vigente"),
			Map.entry("buscar_oferta", "Buscando la prestación"),
			Map.entry("ficha_practica", "Abriendo la ficha de la práctica"),
			Map.entry("catalogo", "Revisando el catálogo de prácticas"),
			Map.entry("autorizaciones", "Revisando las autorizaciones"),
			Map.entry("presentaciones", "Revisando las presentaciones a obras sociales"),
			Map.entry("espacios", "Revisando los espacios de la sede"),
			Map.entry("notificaciones", "Revisando las notificaciones"),
			Map.entry("portal", "Revisando el portal del paciente"),
			Map.entry("reporte", "Armando el reporte"),
			Map.entry("como_se_hace", MANUAL),
			Map.entry("buscar_en_bibliografia", "Buscar en la bibliografía"),
			Map.entry("consulta_sql", "Consultando los datos de la sede"),
			Map.entry("consulta_sql_clinica", "Consultando los datos clínicos"));
}
