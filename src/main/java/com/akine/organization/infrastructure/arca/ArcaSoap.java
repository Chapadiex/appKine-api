package com.akine.organization.infrastructure.arca;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.cert.CertificateEncodingException;
import java.security.cert.X509Certificate;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import com.akine.organization.application.CertificadosArca;
import com.akine.organization.application.ServicioArca;
import com.akine.organization.spi.AmbienteArca;

import org.bouncycastle.cert.jcajce.JcaCertStore;
import org.bouncycastle.cms.CMSException;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedDataGenerator;
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * WSAA y WSFEv1 por SOAP a mano: plantillas XML y {@link RestClient}, sin clases generadas de un WSDL
 * (docs/diseno/AKINE-arca.md §3). Escrita y sin probar contra ARCA: el usuario usa el simulado.
 */
public class ArcaSoap implements ServicioArca {

	private static final Logger log = LoggerFactory.getLogger(ArcaSoap.class);
	private static final String WSFE_NS = "http://ar.gov.afip.dif.FEV1/";
	private static final ZoneOffset ARGENTINA = ZoneOffset.ofHours(-3);
	private static final MediaType SOAP = MediaType.parseMediaType("text/xml; charset=utf-8");

	private final RestClient restClient;
	private final ArcaProperties properties;

	ArcaSoap(RestClient restClient, ArcaProperties properties) {
		this.restClient = restClient;
		this.properties = properties;
	}

	@Override
	public boolean atiende(AmbienteArca ambiente) {
		return ambiente.real();
	}

	@Override
	public Ticket acceder(AmbienteArca ambiente, Credencial credencial) {
		String cms = firmar(pedidoDeAcceso(), credencial);
		String sobre = """
				<soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/" \
				xmlns:wsaa="http://wsaa.view.sua.dvadac.desein.afip.gov">\
				<soapenv:Header/><soapenv:Body><wsaa:loginCms><wsaa:in0>%s</wsaa:in0></wsaa:loginCms>\
				</soapenv:Body></soapenv:Envelope>""".formatted(cms);
		Document respuesta = llamar("ACCESO", wsaa(ambiente), "", sobre);
		String ticketXml = texto(respuesta, "loginCmsReturn");
		if (ticketXml == null) {
			throw new FallaDeArca("ACCESO", "WSAA respondio sin ticket");
		}
		Document ticket = parsear("ACCESO", ticketXml);
		String token = texto(ticket, "token");
		String sign = texto(ticket, "sign");
		String vence = texto(ticket, "expirationTime");
		if (token == null || sign == null || vence == null) {
			throw new FallaDeArca("ACCESO", "WSAA respondio un ticket incompleto");
		}
		return new Ticket(token, sign, OffsetDateTime.parse(vence).toInstant());
	}

	@Override
	public void verificarServicio(AmbienteArca ambiente) {
		Document respuesta = llamar("SERVICIO", wsfe(ambiente), WSFE_NS + "FEDummy", sobreWsfe("<ar:FEDummy/>"));
		for (String servidor : List.of("AppServer", "DbServer", "AuthServer")) {
			String estado = texto(respuesta, servidor);
			if (!"OK".equalsIgnoreCase(estado)) {
				throw new FallaDeArca("SERVICIO", "ARCA informa " + servidor + " = " + estado);
			}
		}
	}

	@Override
	public long ultimoAutorizado(AmbienteArca ambiente, Ticket ticket, String cuit, int puntoVenta,
			int tipoComprobante) {
		String cuerpo = """
				<ar:FECompUltimoAutorizado><ar:Auth><ar:Token>%s</ar:Token><ar:Sign>%s</ar:Sign>\
				<ar:Cuit>%s</ar:Cuit></ar:Auth><ar:PtoVta>%d</ar:PtoVta><ar:CbteTipo>%d</ar:CbteTipo>\
				</ar:FECompUltimoAutorizado>""".formatted(
				xml(ticket.token()), xml(ticket.sign()), cuit, puntoVenta, tipoComprobante);
		Document respuesta = llamar("CONSULTA", wsfe(ambiente), WSFE_NS + "FECompUltimoAutorizado", sobreWsfe(cuerpo));
		String error = texto(respuesta, "Msg");
		if (error != null) {
			throw new FallaDeArca("CONSULTA", "ARCA: " + texto(respuesta, "Code") + " " + error);
		}
		String numero = texto(respuesta, "CbteNro");
		if (numero == null) {
			throw new FallaDeArca("CONSULTA", "ARCA respondio sin numero de comprobante");
		}
		return Long.parseLong(numero.trim());
	}

	@Override
	public Cae solicitarCae(AmbienteArca ambiente, Ticket ticket, String cuit, Comprobante c) {
		DateTimeFormatter dia = DateTimeFormatter.BASIC_ISO_DATE;
		String total = c.importe().setScale(2).toPlainString();
		String asociado = c.asociado() == null ? "" : """
				<ar:CbtesAsoc><ar:CbteAsoc><ar:Tipo>%d</ar:Tipo><ar:PtoVta>%d</ar:PtoVta><ar:Nro>%d</ar:Nro><ar:Cuit>%s</ar:Cuit><ar:CbteFch>%s</ar:CbteFch></ar:CbteAsoc></ar:CbtesAsoc>""".formatted(
				c.asociado().tipoComprobante(), c.asociado().puntoVenta(), c.asociado().numero(),
				c.asociado().cuit(), dia.format(c.asociado().fecha()));
		String cuerpo = """
				<ar:FECAESolicitar><ar:Auth><ar:Token>%s</ar:Token><ar:Sign>%s</ar:Sign><ar:Cuit>%s</ar:Cuit></ar:Auth><ar:FeCAEReq><ar:FeCabReq><ar:CantReg>1</ar:CantReg><ar:PtoVta>%d</ar:PtoVta><ar:CbteTipo>%d</ar:CbteTipo></ar:FeCabReq><ar:FeDetReq><ar:FECAEDetRequest><ar:Concepto>2</ar:Concepto><ar:DocTipo>%d</ar:DocTipo><ar:DocNro>%d</ar:DocNro><ar:CbteDesde>%d</ar:CbteDesde><ar:CbteHasta>%d</ar:CbteHasta><ar:CbteFch>%s</ar:CbteFch><ar:ImpTotal>%s</ar:ImpTotal><ar:ImpTotConc>0</ar:ImpTotConc><ar:ImpNeto>%s</ar:ImpNeto><ar:ImpOpEx>%s</ar:ImpOpEx><ar:ImpTrib>0</ar:ImpTrib><ar:ImpIVA>0</ar:ImpIVA><ar:FchServDesde>%s</ar:FchServDesde><ar:FchServHasta>%s</ar:FchServHasta><ar:FchVtoPago>%s</ar:FchVtoPago><ar:MonId>PES</ar:MonId><ar:MonCotiz>1</ar:MonCotiz><ar:CondicionIVAReceptorId>5</ar:CondicionIVAReceptorId>%s</ar:FECAEDetRequest></ar:FeDetReq></ar:FeCAEReq></ar:FECAESolicitar>""".formatted(
				xml(ticket.token()), xml(ticket.sign()), cuit, c.puntoVenta(), c.tipoComprobante(), c.docTipo(),
				c.docNro(), c.numero(), c.numero(), dia.format(c.fecha()), total, c.exento() ? "0" : total,
				c.exento() ? total : "0", dia.format(c.servicioDesde()), dia.format(c.fecha()), dia.format(c.fecha()),
				asociado);
		Document respuesta = llamar("AUTORIZACION", wsfe(ambiente), WSFE_NS + "FECAESolicitar", sobreWsfe(cuerpo));
		String cae = texto(respuesta, "CAE");
		if (!"A".equals(texto(respuesta, "Resultado")) || cae == null || cae.isBlank()) {
			String codigo = texto(respuesta, "Code");
			String mensaje = texto(respuesta, "Msg");
			throw new FallaDeArca("AUTORIZACION", "ARCA rechazo el comprobante"
					+ (mensaje == null ? "" : ": " + (codigo == null ? "" : codigo + " ") + mensaje.trim()));
		}
		return new Cae(cae.trim(), LocalDate.parse(texto(respuesta, "CAEFchVto").trim(), dia));
	}

	/** TRA de WSAA para {@code wsfe}, valido diez minutos alrededor de ahora. */
	static String pedidoDeAcceso() {
		OffsetDateTime ahora = OffsetDateTime.now(ARGENTINA).truncatedTo(ChronoUnit.SECONDS);
		DateTimeFormatter iso = DateTimeFormatter.ISO_OFFSET_DATE_TIME;
		return """
				<?xml version="1.0" encoding="UTF-8"?><loginTicketRequest version="1.0"><header>\
				<uniqueId>%d</uniqueId><generationTime>%s</generationTime><expirationTime>%s</expirationTime>\
				</header><service>wsfe</service></loginTicketRequest>""".formatted(
				ahora.toEpochSecond(), iso.format(ahora.minusMinutes(10)), iso.format(ahora.plusMinutes(10)));
	}

	/** CMS firmado (SHA256withRSA) con el TRA adentro y el certificado, en base64. */
	static String firmar(String pedido, Credencial credencial) {
		try {
			X509Certificate certificado = CertificadosArca.parsearCertificado(credencial.certificadoPem());
			PrivateKey clave = CertificadosArca.parsearClave(credencial.clavePrivadaPem());
			CMSSignedDataGenerator generador = new CMSSignedDataGenerator();
			generador.addSignerInfoGenerator(new JcaSignerInfoGeneratorBuilder(
					new JcaDigestCalculatorProviderBuilder().build())
					.build(new JcaContentSignerBuilder("SHA256withRSA").build(clave), certificado));
			generador.addCertificates(new JcaCertStore(List.of(certificado)));
			byte[] firmado = generador.generate(
					new CMSProcessableByteArray(pedido.getBytes(StandardCharsets.UTF_8)), true).getEncoded();
			return Base64.getEncoder().encodeToString(firmado);
		}
		catch (OperatorCreationException | CMSException | IOException
				| CertificateEncodingException e) {
			throw new FallaDeArca("ACCESO", "No se pudo firmar el pedido de acceso con el certificado", e);
		}
	}

	private Document llamar(String etapa, String url, String accion, String sobre) {
		String cuerpo;
		try {
			cuerpo = restClient.post().uri(url).contentType(SOAP).header("SOAPAction", accion).body(sobre)
					// Un SOAP Fault viene con HTTP 500: el cuerpo se lee igual.
					.exchange((pedido, respuesta) -> new String(respuesta.getBody().readAllBytes(), StandardCharsets.UTF_8));
		}
		catch (RestClientException e) {
			log.warn("ARCA no respondio en {}: {}", url, e.getMessage());
			throw new FallaDeArca(etapa, "ARCA no respondio: " + e.getMessage(), e);
		}
		Document documento = parsear(etapa, cuerpo);
		String falla = texto(documento, "faultstring");
		if (falla != null) {
			throw new FallaDeArca(etapa, "ARCA: " + falla.trim());
		}
		return documento;
	}

	/** XML sin DTD ni entidades externas (XXE). */
	static Document parsear(String etapa, String xml) {
		try {
			DocumentBuilderFactory fabrica = DocumentBuilderFactory.newInstance();
			fabrica.setNamespaceAware(true);
			fabrica.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
			fabrica.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
			fabrica.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
			fabrica.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
			fabrica.setXIncludeAware(false);
			fabrica.setExpandEntityReferences(false);
			return fabrica.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
		}
		catch (ParserConfigurationException | SAXException | IOException e) {
			throw new FallaDeArca(etapa, "ARCA respondio algo que no es XML", e);
		}
	}

	/** El texto del primer elemento con ese nombre local, en cualquier namespace. */
	static String texto(Document documento, String nombreLocal) {
		NodeList nodos = documento.getElementsByTagNameNS("*", nombreLocal);
		return nodos.getLength() == 0 ? null : nodos.item(0).getTextContent();
	}

	private static String sobreWsfe(String cuerpo) {
		return """
				<soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/" xmlns:ar="%s">\
				<soapenv:Header/><soapenv:Body>%s</soapenv:Body></soapenv:Envelope>""".formatted(WSFE_NS, cuerpo);
	}

	private static String xml(String valor) {
		return valor.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	private String wsaa(AmbienteArca ambiente) {
		return ambiente == AmbienteArca.PRODUCCION ? properties.wsaaProduccion() : properties.wsaaHomologacion();
	}

	private String wsfe(AmbienteArca ambiente) {
		return ambiente == AmbienteArca.PRODUCCION ? properties.wsfeProduccion() : properties.wsfeHomologacion();
	}

}
