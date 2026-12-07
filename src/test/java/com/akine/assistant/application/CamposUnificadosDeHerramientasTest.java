package com.akine.assistant.application;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Los nombres de campo del catalogo (causa C6 de los rechazos): el modelo arma marcadores como
 * {@code r1.f1.persona} y cada herramienta los llamaba distinto.
 *
 * <p>Lee el fuente de las herramientas y no las ejecuta: ejecutarlas exige los servicios de todos los
 * modulos. Por eso mira claves literales y por archivo, no fila por fila.
 */
class CamposUnificadosDeHerramientasTest {

	/** Las que nombran a la persona de la fila como "nombre". En ofertas o financiadores "nombre" esta bien. */
	private static final Set<String> NOMBRE_ES_PERSONA = Set.of("PersonasParaElAgente.java",
			"DatosDePersonaParaElAgente.java", "DeudasEnElAsistente.java");
	/** La fecha del hecho de una fila: obliga a traer "dia". No son vigencias, rangos ni nacimiento. */
	private static final List<String> FECHAS_DE_HECHO = List.of("fecha", "fecha_registro", "devengada_el", "dia_devengada");
	private static final List<String> IMPORTES = List.of("monto", "importe", "precio", "precio_particular",
			"total_adeudado", "deuda_abierta", "ingresos", "presentado", "saldo_inicial", "coseguro");
	/** La pantalla donde ver el detalle de las que hoy no mandan enlace. */
	private static final Map<String, String> ENLACES = Map.of(
			"PersonasParaElAgente.java", "/pacientes",
			"DatosDePersonaParaElAgente.java", "/pacientes/",
			"AutorizacionesParaElAgente.java", "/autorizaciones",
			"CasosEnElAsistente.java", "/historia-clinica/personas/",
			"DisponibilidadParaElAgente.java", "/agenda/disponibilidad",
			"EspaciosParaElAgente.java", "/espacios",
			"HorariosParaElAgente.java", "/horarios",
			"OfertasEnElAsistente.java", "/servicios/ofertas",
			"CatalogoParaElAgente.java", "/contratacion/financiadores",
			"PortalParaElAgente.java", "/organizacion/portal");

	private static final Pattern CLAVE = Pattern.compile("(?:\\.put\\(|Map(?:\\.<String, Object>)?\\.of\\()\\s*\"([a-z_]+)\"");

	@Test
	@Disabled("Lo habilita la tanda de herramientas de la etapa 1, cuando unifique los nombres de campo (C6)")
	void las_herramientas_nombran_igual_persona_dia_moneda_y_enlace() throws IOException {
		List<String> faltas = new ArrayList<>();
		List<Path> fuentes;
		try (var arbol = Files.walk(Path.of("src/main/java/com/akine"))) {
			fuentes = arbol.filter(p -> p.getFileName().toString()
					.matches(".*(ParaElAgente|EnElAsistente|ParaAsistenteAdapter)\\.java")).toList();
		}
		assertThat(fuentes).isNotEmpty();
		for (Path fuente : fuentes) {
			String archivo = fuente.getFileName().toString();
			String texto = Files.readString(fuente);
			List<String> claves = new ArrayList<>();
			Matcher m = CLAVE.matcher(texto);
			while (m.find()) claves.add(m.group(1));
			for (String alias : List.of("paciente", "participante")) {
				if (claves.contains(alias)) faltas.add(archivo + ": '" + alias + "' debe ser 'persona'");
			}
			if (NOMBRE_ES_PERSONA.contains(archivo) && claves.contains("nombre") && !claves.contains("persona"))
				faltas.add(archivo + ": 'nombre' de una persona debe ser 'persona'");
			if (FECHAS_DE_HECHO.stream().anyMatch(claves::contains) && !claves.contains("dia"))
				faltas.add(archivo + ": filas con fecha sin 'dia'");
			if (IMPORTES.stream().anyMatch(claves::contains) && !claves.contains("moneda"))
				faltas.add(archivo + ": importes sin 'moneda'");
			String ruta = ENLACES.get(archivo);
			if (ruta != null && !texto.contains("\"" + ruta) && !texto.contains(ruta + "\""))
				faltas.add(archivo + ": falta el enlace a " + ruta);
		}
		assertThat(faltas).isEmpty();
	}
}
