package com.akine.organization.infrastructure.arca;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import com.akine.organization.application.ArcaServiceTestSoporte;
import com.akine.organization.application.CertificadosArca;
import com.akine.organization.application.ServicioArca;
import com.akine.organization.spi.AmbienteArca;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link ArcaSoap} contra un servidor HTTP local que contesta como WSAA y WSFEv1: lo que se manda y
 * cómo se lee cada respuesta, incluidos los rechazos. No prueba que ARCA acepte el sobre (eso sólo
 * lo dice homologación, que el usuario no usa).
 */
@DisplayName("ARCA por SOAP contra un servidor local")
class ArcaSoapContraServidorTest {

	private static final ServicioArca.Ticket TICKET =
			new ServicioArca.Ticket("tok<en", "si&gn", Instant.now().plus(1, ChronoUnit.HOURS));

	private HttpServer servidor;
	private volatile int estado = 200;
	private volatile String respuesta = "";
	private volatile String ultimoPedido;
	private volatile String ultimaAccion;
	private ArcaSoap arca;

	@BeforeEach
	void levantar() throws IOException {
		servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		servidor.createContext("/", intercambio -> {
			ultimoPedido = new String(intercambio.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			ultimaAccion = intercambio.getRequestHeaders().getFirst("SOAPAction");
			byte[] cuerpo = respuesta.getBytes(StandardCharsets.UTF_8);
			intercambio.sendResponseHeaders(estado, cuerpo.length);
			try (OutputStream salida = intercambio.getResponseBody()) {
				salida.write(cuerpo);
			}
		});
		servidor.start();
		String base = "http://127.0.0.1:" + servidor.getAddress().getPort();
		arca = new ArcaSoap(RestClient.create(), new ArcaProperties("", base + "/wsaa-homo", base + "/wsaa",
				base + "/wsfe-homo", base + "/wsfe", Duration.ofSeconds(5)));
	}

	@AfterEach
	void bajar() {
		servidor.stop(0);
	}

	@Test
	@DisplayName("acceder firma el pedido y lee token, sign y vencimiento del ticket")
	void acceder() throws Exception {
		CertificadosArca.ClaveYPedido generado = CertificadosArca.generar("Centro", "20123456786", 1L);
		String certificado = ArcaServiceTestSoporte.emitir(generado.csrPem(), Instant.now().plus(30, ChronoUnit.DAYS));
		contestar(sobre("<loginCmsResponse><loginCmsReturn>"
				+ escapar("<loginTicketResponse><header><expirationTime>2026-12-08T15:00:00.000-03:00</expirationTime>"
						+ "</header><credentials><token>T1</token><sign>S1</sign></credentials></loginTicketResponse>")
				+ "</loginCmsReturn></loginCmsResponse>"));

		ServicioArca.Ticket ticket = arca.acceder(AmbienteArca.HOMOLOGACION,
				new ServicioArca.Credencial(certificado, generado.clavePrivadaPem()));

		assertThat(ticket.token()).isEqualTo("T1");
		assertThat(ticket.sign()).isEqualTo("S1");
		assertThat(ticket.vence()).isEqualTo(Instant.parse("2026-12-08T18:00:00Z"));
		assertThat(ultimoPedido).contains("<wsaa:loginCms>");
	}

	@Test
	@DisplayName("un WSAA sin ticket, o con un SOAP Fault, es una falla de acceso")
	void acceder_sin_ticket() throws Exception {
		CertificadosArca.ClaveYPedido generado = CertificadosArca.generar("Centro", "20123456786", 1L);
		ServicioArca.Credencial credencial = new ServicioArca.Credencial(
				ArcaServiceTestSoporte.emitir(generado.csrPem(), Instant.now().plus(30, ChronoUnit.DAYS)),
				generado.clavePrivadaPem());

		contestar(sobre("<loginCmsResponse/>"));
		assertThatThrownBy(() -> arca.acceder(AmbienteArca.PRODUCCION, credencial))
				.isInstanceOf(ServicioArca.FallaDeArca.class).hasMessageContaining("sin ticket");

		estado = 500;
		contestar(sobre("<soapenv:Fault><faultstring>cms.cert.untrusted</faultstring></soapenv:Fault>"));
		assertThatThrownBy(() -> arca.acceder(AmbienteArca.PRODUCCION, credencial))
				.isInstanceOf(ServicioArca.FallaDeArca.class).hasMessageContaining("cms.cert.untrusted");
	}

	@Test
	@DisplayName("FEDummy: todo OK pasa; un servidor caido es falla del servicio")
	void verificar_servicio() {
		contestar(sobre("<FEDummyResult><AppServer>OK</AppServer><DbServer>OK</DbServer>"
				+ "<AuthServer>OK</AuthServer></FEDummyResult>"));
		arca.verificarServicio(AmbienteArca.HOMOLOGACION);
		assertThat(ultimaAccion).isEqualTo("http://ar.gov.afip.dif.FEV1/FEDummy");

		contestar(sobre("<FEDummyResult><AppServer>OK</AppServer><DbServer>ERROR</DbServer>"
				+ "<AuthServer>OK</AuthServer></FEDummyResult>"));
		assertThatThrownBy(() -> arca.verificarServicio(AmbienteArca.HOMOLOGACION))
				.isInstanceOf(ServicioArca.FallaDeArca.class).hasMessageContaining("DbServer = ERROR");
	}

	@Test
	@DisplayName("ultimo autorizado: lee el numero, escapa el ticket y traduce los errores de ARCA")
	void ultimo_autorizado() {
		contestar(sobre("<FECompUltimoAutorizadoResult><PtoVta>2</PtoVta><CbteTipo>11</CbteTipo>"
				+ "<CbteNro>41</CbteNro></FECompUltimoAutorizadoResult>"));
		assertThat(arca.ultimoAutorizado(AmbienteArca.HOMOLOGACION, TICKET, "20123456786", 2, 11)).isEqualTo(41);
		assertThat(ultimoPedido).contains("<ar:Token>tok&lt;en</ar:Token>", "<ar:Sign>si&amp;gn</ar:Sign>");

		contestar(sobre("<FECompUltimoAutorizadoResult><Errors><Err><Code>10015</Code><Msg>Punto de venta"
				+ " inexistente</Msg></Err></Errors></FECompUltimoAutorizadoResult>"));
		assertThatThrownBy(() -> arca.ultimoAutorizado(AmbienteArca.HOMOLOGACION, TICKET, "20123456786", 2, 11))
				.isInstanceOf(ServicioArca.FallaDeArca.class).hasMessageContaining("10015");

		contestar(sobre("<FECompUltimoAutorizadoResult/>"));
		assertThatThrownBy(() -> arca.ultimoAutorizado(AmbienteArca.HOMOLOGACION, TICKET, "20123456786", 2, 11))
				.isInstanceOf(ServicioArca.FallaDeArca.class).hasMessageContaining("sin numero");
	}

	@Test
	@DisplayName("ARCA que no responde, o que responde algo que no es XML, es una falla de la etapa")
	void sin_respuesta() {
		contestar("<html>caido");
		assertThatThrownBy(() -> arca.verificarServicio(AmbienteArca.HOMOLOGACION))
				.isInstanceOf(ServicioArca.FallaDeArca.class).hasMessageContaining("no es XML");

		servidor.stop(0);
		assertThatThrownBy(() -> arca.verificarServicio(AmbienteArca.HOMOLOGACION))
				.isInstanceOf(ServicioArca.FallaDeArca.class).hasMessageContaining("no respondio");
	}

	private void contestar(String xml) {
		respuesta = xml;
	}

	private static String sobre(String cuerpo) {
		return "<soapenv:Envelope xmlns:soapenv=\"http://schemas.xmlsoap.org/soap/envelope/\"><soapenv:Body>"
				+ cuerpo + "</soapenv:Body></soapenv:Envelope>";
	}

	private static String escapar(String xml) {
		return xml.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}
}
