package com.akine.assistant.application;

import com.akine.assistant.spi.ResultadoDeHerramienta;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * La bandera {@code akine.asistente.resultado.filas-al-modelo} y la condicion para apagarla: que
 * {@code referencias} traiga todo lo que traen las {@code filas}. <b>No lo trae</b> para los campos que
 * no son un valor suelto; estos tests fijan exactamente que se pierde.
 */
class FilasAlModeloTest {

	/** Las herramientas con campos de fila que son listas o filas anidadas, y el fuente que las arma. */
	private static final Map<String, List<String>> CAMPOS_SIN_REFERENCIA_PROPIA = Map.of(
			"assistant/application/fichas/FichaCompuesta.java", List.of("filas", "advertencias"),
			"person/infrastructure/DatosDePersonaParaElAgente.java", List.of("coberturas_vigentes"),
			"billing/infrastructure/ArancelEnElAsistente.java", List.of("pasos", "donde_se_carga"),
			"scheduling/infrastructure/EsperaYSeriesParaElAgente.java", List.of("dias_semana", "proximas_fechas", "dias"));

	private AgenteDelAsistente agente() {
		return new AgenteDelAsistente(new ProveedoresDelAgente(null, null), new CatalogoDeHerramientas(List.of()),
				mock(AuditoriaDelAsistente.class), "s", 1, Duration.ofSeconds(1), Clock.systemUTC());
	}

	@Test
	void porDefectoElResultadoViajaComoSiempre() {
		var resultado = new ResultadoDeHerramienta(List.of(Map.of("persona", "Ficticia, Ana")), List.of("aviso"),
				"/pacientes", false);

		assertThat(agente().serializarConReferencias(resultado, Map.of("r1.total", "1"))).isEqualTo(
				"{\"filas\":[{\"persona\":\"Ficticia, Ana\"}],\"advertencias\":[\"aviso\"],"
						+ "\"enlace\":\"/pacientes\",\"sin_permiso\":false,\"referencias\":{\"r1.total\":\"1\"}}");
	}

	@Test
	void apagadaSoloFaltanLasFilas() {
		var resultado = new ResultadoDeHerramienta(List.of(Map.of("persona", "Ficticia, Ana")), List.of("aviso"),
				"/pacientes", false);
		AgenteDelAsistente agente = agente();
		agente.filasAlModelo(false);

		assertThat(agente.serializarConReferencias(resultado, Map.of("r1.total", "1"))).isEqualTo(
				"{\"advertencias\":[\"aviso\"],\"enlace\":\"/pacientes\",\"sin_permiso\":false,"
						+ "\"referencias\":{\"r1.total\":\"1\"}}");
	}

	@Test
	void cadaValorSueltoTieneSuReferencia() {
		Map<String, Object> fila = new LinkedHashMap<>();
		fila.put("turno_id", 5L);
		fila.put("persona", "Ficticia, Ana");
		fila.put("dia", "lunes 23/11");
		fila.put("activo", true);
		fila.put("importe", 100);

		assertThat(new VerificadorDeRespuesta().registrar(List.of(fila), 1).keySet())
				.contains("r1.f1.turno_id", "r1.f1.persona", "r1.f1.dia", "r1.f1.activo", "r1.f1.importe");
	}

	@Test
	void loQueNoEsUnValorSueltoNoTieneReferenciaPropia() {
		Map<String, Object> anidada = new LinkedHashMap<>();
		anidada.put("cobertura_id", 987654L);
		anidada.put("plan", "Plan Ficticio");
		Map<String, Object> fila = new LinkedHashMap<>();
		fila.put("coberturas_vigentes", List.of(anidada));
		fila.put("proximas_fechas", List.of("2031-03-04T10:00"));
		fila.put("estado", null);
		fila.put("año", 2031);

		Map<String, String> referencias = new VerificadorDeRespuesta().registrar(List.of(fila), 1);

		assertThat(referencias.keySet()).noneMatch(k -> k.startsWith("r1.f1."));
		// La fila entera salva el texto de las filas anidadas, no sus ids ni las listas de valores.
		assertThat(referencias.get("r1.f1")).contains("Plan Ficticio", "año: 2031")
				.doesNotContain("987654", "03/2031", "10:00", "estado");
	}

	@Test
	void lasHerramientasConHuecosSiguenSiendoEsas() throws IOException {
		for (var herramienta : CAMPOS_SIN_REFERENCIA_PROPIA.entrySet()) {
			String fuente = Files.readString(Path.of("src/main/java/com/akine", herramienta.getKey()));
			for (String campo : herramienta.getValue()) {
				assertThat(fuente).as(herramienta.getKey()).contains("put(\"" + campo + "\"");
			}
		}
	}
}
