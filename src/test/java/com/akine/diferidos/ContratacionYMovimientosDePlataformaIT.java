package com.akine.diferidos;

import com.akine.organization.application.AjustesDeContratacionService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

import java.net.http.HttpRequest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consola de plataforma del 01/12/2026 por HTTP, contra la base real: cambio de contratacion
 * programado y cancelado, cargo de ajuste resuelto, aplicacion de los cambios vencidos, el registro
 * de pagos (cobros y cargos) y el reporte con sus filtros. La base la comparten otras clases, asi que
 * cada escenario mira los datos de sus propios centros.
 */
class ContratacionYMovimientosDePlataformaIT extends BaseEscenarioDiferido {

	@Autowired private AjustesDeContratacionService ajustes;

	@Test
	@DisplayName("Programar, cancelar y aplicar un cambio de contratacion, y resolver su cargo")
	void cambio_programado_y_cargo() {
		String etiqueta = "consola" + UUID.randomUUID().toString().substring(0, 8);
		Sesion centro = altaCompleta(etiqueta);
		Sesion plataforma = altaCompleta(etiqueta + "-plataforma");
		sembrarRolDePlataforma(plataforma.cuentaId());
		String base = "/api/v1/platform/organizations/" + centro.organizationId();

		JsonNode contratacion = leerContratacion(base, plataforma.token());
		String plan = contratacion.get("planCode").asString();

		Respuesta programado = put(base + "/contratacion", plataforma.token(), cuerpo(plan,
				contratacion.get("version").asLong(), Instant.now().plus(30, ChronoUnit.DAYS), "10"));
		assertThat(programado.status()).as(programado.body()).isEqualTo(200);

		Respuesta conProgramado = get(base + "/contratacion/ajustes", plataforma.token());
		assertThat(conProgramado.status()).as(conProgramado.body()).isEqualTo(200);
		assertThat(conProgramado.body()).contains(plan);

		assertThat(delete(base + "/contratacion/cambio-programado", plataforma.token()).status()).isEqualTo(204);
		Respuesta otraVez = delete(base + "/contratacion/cambio-programado", plataforma.token());
		assertThat(otraVez.status()).as("sin cambio pendiente: %s", otraVez.body()).isEqualTo(404);

		// En el acto y con costo: queda un cargo pendiente.
		contratacion = leerContratacion(base, plataforma.token());
		Respuesta enElActo = put(base + "/contratacion", plataforma.token(),
				cuerpo(plan, contratacion.get("version").asLong(), null, "12.50"));
		assertThat(enElActo.status()).as(enElActo.body()).isEqualTo(200);

		JsonNode cargos = get(base + "/contratacion/ajustes", plataforma.token()).json().get("cargos");
		assertThat(cargos.size()).isEqualTo(1);
		long cargoId = cargos.get(0).get("id").asLong();
		String resolucion = base + "/cargos/" + cargoId + "/resolucion";

		Respuesta notaLarga = post(resolucion, plataforma.token(),
				"{\"pagado\":true,\"nota\":\"" + "x".repeat(201) + "\"}");
		assertThat(notaLarga.status()).as(notaLarga.body()).isEqualTo(400);
		assertThat(post(resolucion, plataforma.token(), "{\"pagado\":true,\"nota\":\"Transferencia\"}").status())
				.isEqualTo(204);
		Respuesta yaResuelto = post(resolucion, plataforma.token(), "{\"pagado\":false}");
		assertThat(yaResuelto.status()).as(yaResuelto.body()).isEqualTo(404);

		// Programado y vencido: el proceso lo aplica y deja su cargo.
		contratacion = leerContratacion(base, plataforma.token());
		assertThat(put(base + "/contratacion", plataforma.token(), cuerpo(plan,
				contratacion.get("version").asLong(), Instant.now().plus(1, ChronoUnit.DAYS), "5")).status())
				.isEqualTo(200);
		jdbc.update("UPDATE contratacion_programada SET rige_desde = now() - interval '1 minute' "
				+ "WHERE organization_id = ? AND estado = 'PENDIENTE'", centro.organizationId());
		assertThat(ajustes.aplicarVencidos(Instant.now())).isGreaterThanOrEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT estado FROM contratacion_programada WHERE organization_id = ? "
				+ "ORDER BY id DESC LIMIT 1", String.class, centro.organizationId())).isEqualTo("APLICADO");
		assertThat(get(base + "/contratacion/ajustes", plataforma.token()).json().get("cargos").size())
				.isEqualTo(2);

		Respuesta delCentro = get(base + "/contratacion/ajustes", centro.token());
		assertThat(delCentro.status()).as("la ruta es de la plataforma: %s", delCentro.body()).isEqualTo(403);
	}

	@Test
	@DisplayName("El registro de pagos lista cobros y cargos con sus filtros, y el reporte responde con cada filtro")
	void movimientos_y_reporte() {
		String etiqueta = "movs" + UUID.randomUUID().toString().substring(0, 8);
		Sesion centro = altaCompleta(etiqueta);
		Sesion plataforma = altaCompleta(etiqueta + "-plataforma");
		sembrarRolDePlataforma(plataforma.cuentaId());
		String base = "/api/v1/platform/organizations/" + centro.organizationId();

		Respuesta cobro = post(base + "/cobros", plataforma.token(),
				"{\"meses\":2,\"nota\":\"Transferencia\",\"totalUsd\":40.00,\"descuentoPorcentaje\":10}");
		assertThat(cobro.status()).as(cobro.body()).isIn(200, 201);
		JsonNode contratacion = leerContratacion(base, plataforma.token());
		assertThat(put(base + "/contratacion", plataforma.token(), cuerpo(
				contratacion.get("planCode").asString(), contratacion.get("version").asLong(), null, "7")).status())
				.isEqualTo(200);

		String movimientos = "/api/v1/platform/movimientos?size=50&q=" + etiqueta;
		Respuesta todos = get(movimientos, plataforma.token());
		assertThat(todos.status()).as(todos.body()).isEqualTo(200);
		assertThat(todos.json().get("content").size()).as(todos.body()).isEqualTo(2);

		String hoy = LocalDate.now().toString();
		for (String filtro : new String[] {"&tipo=COBRO", "&tipo=CARGO", "&origen=MANUAL", "&estado=VIGENTE",
				"&estado=PENDIENTE", "&desde=" + LocalDate.now().minusDays(1) + "&hasta=" + hoy}) {
			Respuesta filtrada = get(movimientos + filtro, plataforma.token());
			assertThat(filtrada.status()).as(filtro + ": " + filtrada.body()).isEqualTo(200);
		}
		assertThat(get(movimientos + "&tipo=CARGO", plataforma.token()).json().get("content").size()).isEqualTo(1);
		assertThat(get(movimientos + "&tipo=OTRO", plataforma.token()).status()).as("filtro fuera del vocabulario")
				.isEqualTo(400);
		assertThat(get("/api/v1/platform/reporte?desde=enero", plataforma.token()).status()).isEqualTo(400);

		String mes = YearMonth.now().toString();
		for (String filtro : new String[] {"", "?desde=" + YearMonth.now().minusMonths(11) + "&hasta=" + mes,
				"?plan=" + contratacion.get("planCode").asString(), "?servicio=KINESIOLOGIA", "?ia=true",
				"?ia=false"}) {
			Respuesta reporte = get("/api/v1/platform/reporte" + filtro, plataforma.token());
			assertThat(reporte.status()).as(filtro + ": " + reporte.body()).isEqualTo(200);
		}

		assertThat(get("/api/v1/platform/movimientos", centro.token()).status()).isEqualTo(403);
		assertThat(get("/api/v1/platform/reporte", centro.token()).status()).isEqualTo(403);
	}

	private JsonNode leerContratacion(String base, String token) {
		Respuesta respuesta = get(base + "/contratacion", token);
		assertThat(respuesta.status()).as(respuesta.body()).isEqualTo(200);
		return respuesta.json();
	}

	private static String cuerpo(String plan, long version, Instant rigeDesde, String costo) {
		return "{\"planCode\":\"" + plan + "\",\"servicios\":[\"KINESIOLOGIA\",\"ACTIVIDADES\"],"
				+ "\"adicionales\":[],\"contratar\":false,\"version\":" + version
				+ (rigeDesde == null ? "" : ",\"rigeDesde\":\"" + rigeDesde + "\"")
				+ ",\"costo\":" + costo + "}";
	}

	private Respuesta put(String ruta, String token, String cuerpo) {
		return ejecutar(HttpRequest.newBuilder(uri(ruta))
				.header("Content-Type", "application/json")
				.header("Authorization", "Bearer " + token)
				.PUT(HttpRequest.BodyPublishers.ofString(cuerpo)).build());
	}

	private Respuesta delete(String ruta, String token) {
		return ejecutar(HttpRequest.newBuilder(uri(ruta))
				.header("Authorization", "Bearer " + token)
				.DELETE().build());
	}
}
