package com.akine.organization.infrastructure.arca;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;

import com.akine.organization.application.ArcaServiceTestSoporte;
import com.akine.organization.application.CertificadosArca;
import com.akine.organization.application.ServicioArca;

import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.SignerInformation;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Lo que se puede probar de WSAA/WSFEv1 sin ARCA: la firma del pedido y la lectura segura del XML. */
@DisplayName("ARCA por SOAP")
class ArcaSoapTest {

	@Test
	@DisplayName("el pedido de acceso va firmado con el certificado, con el TRA adentro y para wsfe")
	void firma_cms_verificable() throws Exception {
		CertificadosArca.ClaveYPedido generado = CertificadosArca.generar("Centro", "20123456786", 1L);
		String certificado = ArcaServiceTestSoporte.emitir(generado.csrPem(), Instant.now().plus(30, ChronoUnit.DAYS));
		String pedido = ArcaSoap.pedidoDeAcceso();

		String cms = ArcaSoap.firmar(pedido, new ServicioArca.Credencial(certificado, generado.clavePrivadaPem()));

		CMSSignedData firmado = new CMSSignedData(Base64.getDecoder().decode(cms));
		assertThat(new String((byte[]) firmado.getSignedContent().getContent(), StandardCharsets.UTF_8))
				.isEqualTo(pedido).contains("<service>wsfe</service>");
		SignerInformation firmante = firmado.getSignerInfos().getSigners().iterator().next();
		X509CertificateHolder emisor = (X509CertificateHolder) firmado.getCertificates()
				.getMatches(firmante.getSID()).iterator().next();
		assertThat(firmante.verify(new JcaSimpleSignerInfoVerifierBuilder().build(emisor))).isTrue();
	}

	@Test
	@DisplayName("una respuesta con DTD se rechaza (XXE) y un ticket se lee por nombre local")
	void xml_seguro() {
		assertThatThrownBy(() -> ArcaSoap.parsear("ACCESO",
				"<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]><x>&e;</x>"))
				.isInstanceOf(ServicioArca.FallaDeArca.class);

		var ticket = ArcaSoap.parsear("ACCESO", """
				<loginTicketResponse><header><expirationTime>2026-12-08T03:00:00.000-03:00</expirationTime></header>
				<credentials><token>T</token><sign>S</sign></credentials></loginTicketResponse>""");
		assertThat(ArcaSoap.texto(ticket, "token")).isEqualTo("T");
		assertThat(ArcaSoap.texto(ticket, "Msg")).isNull();
	}
}
