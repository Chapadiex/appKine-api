package com.akine.organization.application;

import java.io.StringReader;
import java.io.StringWriter;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import com.akine.organization.domain.Organization;
import com.akine.organization.domain.OrganizationArca;
import com.akine.organization.domain.port.OrganizationArcaRepositoryPort;
import com.akine.organization.domain.port.OrganizationRepositoryPort;
import com.akine.organization.spi.AmbienteArca;
import com.akine.organization.spi.CondicionIva;
import com.akine.platform.spi.audit.AuditTrail;

import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.openssl.PEMParser;
import org.bouncycastle.openssl.jcajce.JcaPEMWriter;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.pkcs.PKCS10CertificationRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeanUtils;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Configuracion de ARCA: el circuito del certificado (CSR de AKINE firmado por una AC de prueba),
 * el modo simulado, y que el ticket de WSAA se guarde y se reuse.
 */
@DisplayName("ARCA del centro")
class ArcaServiceTest {

	private static final long ORG = 7L;
	private static final String CUIT = "20123456786";
	private static final Instant AHORA = Instant.parse("2026-12-07T15:00:00Z");

	private final OrganizationRepositoryPort organizaciones = mock(OrganizationRepositoryPort.class);
	private final OrganizationArcaRepositoryPort filas = mock(OrganizationArcaRepositoryPort.class);
	private final ServicioArca real = mock(ServicioArca.class);
	private final CifradorDeArca cifrador = new CifradorDeArca("clave de prueba");
	private final ArcaService servicio = new ArcaService(organizaciones, filas,
			List.of(new FakeSimulada(), real), cifrador, mock(AuditTrail.class), Clock.fixed(AHORA, ZoneOffset.UTC));

	@Test
	@DisplayName("un CUIT con digito verificador invalido es 400 sobre cuit")
	void cuit_invalido() {
		vigente();
		assertThatThrownBy(() -> servicio.actualizar(ORG, "20123456789", CondicionIva.MONOTRIBUTO, 1,
				AmbienteArca.SIMULADO, null, 0L, 42L))
				.isInstanceOf(CampoInvalidoException.class)
				.extracting("campo").isEqualTo("cuit");
	}

	@Test
	@DisplayName("una version vieja es 409 y no se guarda")
	void version_vieja() {
		vigente();
		given(filas.findByOrganizationId(ORG)).willReturn(Optional.of(fila(3L)));

		assertThatThrownBy(() -> servicio.actualizar(ORG, CUIT, CondicionIva.MONOTRIBUTO, 1,
				AmbienteArca.SIMULADO, null, 2L, 42L)).isInstanceOf(OptimisticLockingFailureException.class);
		verify(filas, never()).saveAndFlush(any());
	}

	@Test
	@DisplayName("en simulado alcanza con los datos: queda LISTA y la prueba sale bien sin certificado")
	void simulado_sin_certificado() {
		vigente();
		OrganizationArca arca = fila(0L);
		arca.cambiarDatos(CUIT, CondicionIva.MONOTRIBUTO, 3, AmbienteArca.SIMULADO);
		guardable(arca);

		assertThat(ArcaService.estado(arca, AHORA)).isEqualTo(EstadoArca.LISTA);
		ArcaPruebaView prueba = servicio.probar(ORG, 42L);

		assertThat(prueba.ok()).isTrue();
		assertThat(prueba.ultimoComprobante()).isZero();
		assertThat(prueba.detalle()).contains("simulada").contains("00003-00000000").contains("Factura C");
		assertThat(arca.getUltimaPruebaOk()).isTrue();
	}

	@Test
	@DisplayName("en real sin certificado la prueba falla en CERTIFICADO sin llamar a ARCA")
	void real_sin_certificado() {
		vigente();
		OrganizationArca arca = fila(0L);
		arca.cambiarDatos(CUIT, CondicionIva.RESPONSABLE_INSCRIPTO, 1, AmbienteArca.HOMOLOGACION);
		guardable(arca);

		assertThat(ArcaService.estado(arca, AHORA)).isEqualTo(EstadoArca.ESPERANDO_CERTIFICADO);
		ArcaPruebaView prueba = servicio.probar(ORG, 42L);

		assertThat(prueba.ok()).isFalse();
		assertThat(prueba.etapa()).isEqualTo("CERTIFICADO");
		verify(real, never()).acceder(any(), any());
	}

	@Test
	@DisplayName("CSR de AKINE + certificado de la AC: se carga, la prueba pide el ticket una vez y despues lo reusa")
	void circuito_del_certificado_y_ticket() throws Exception {
		vigente();
		OrganizationArca arca = fila(0L);
		arca.cambiarDatos(CUIT, CondicionIva.MONOTRIBUTO, 1, AmbienteArca.HOMOLOGACION);
		guardable(arca);

		ArcaService.SolicitudDeCertificadoArca pedido = servicio.solicitarCertificado(ORG, 0L, 42L);
		assertThat(pedido.csrPem()).startsWith("-----BEGIN CERTIFICATE REQUEST-----");
		assertThat(pedido.arca().pedidoPendiente()).isTrue();
		assertThat(arca.getClavePrivadaCifrada()).doesNotContain("PRIVATE KEY");

		servicio.cargarCertificado(ORG, emitir(pedido.csrPem(), AHORA.plus(365, ChronoUnit.DAYS)), null, 0L, 42L);
		assertThat(ArcaService.estado(arca, AHORA)).isEqualTo(EstadoArca.LISTA);
		assertThat(arca.getCertificadoSujeto()).contains("CUIT " + CUIT);

		given(real.atiende(AmbienteArca.HOMOLOGACION)).willReturn(true);
		given(real.acceder(any(), any())).willReturn(
				new ServicioArca.Ticket("tok", "sig", AHORA.plus(12, ChronoUnit.HOURS)));
		given(real.ultimoAutorizado(any(), any(), any(), any(Integer.class), any(Integer.class))).willReturn(41L);

		assertThat(servicio.probar(ORG, 42L).ultimoComprobante()).isEqualTo(41L);
		assertThat(servicio.probar(ORG, 42L).ok()).isTrue();
		verify(real, times(1)).acceder(any(), any());
		assertThat(arca.getTicketCifrado()).doesNotContain("tok");
	}

	@Test
	@DisplayName("un certificado de otra clave, vencido o de otro CUIT es 400 sobre el certificado")
	void certificados_que_no_sirven() throws Exception {
		CertificadosArca.ClaveYPedido mio = CertificadosArca.generar("Centro", CUIT, ORG);
		CertificadosArca.ClaveYPedido otro = CertificadosArca.generar("Centro", CUIT, ORG);
		String deOtraClave = emitir(otro.csrPem(), AHORA.plus(30, ChronoUnit.DAYS));
		String vencido = emitir(mio.csrPem(), AHORA.minus(1, ChronoUnit.DAYS));
		String vigente = emitir(mio.csrPem(), AHORA.plus(30, ChronoUnit.DAYS));

		assertThatThrownBy(() -> CertificadosArca.leer(deOtraClave, mio.clavePrivadaPem(), CUIT, AHORA))
				.hasMessageContaining("no corresponde a la clave");
		assertThatThrownBy(() -> CertificadosArca.leer(vencido, mio.clavePrivadaPem(), CUIT, AHORA))
				.hasMessageContaining("vencido");
		assertThatThrownBy(() -> CertificadosArca.leer(vigente, mio.clavePrivadaPem(), "20111111112", AHORA))
				.hasMessageContaining("CUIT " + CUIT);
		assertThat(CertificadosArca.leer(vigente, mio.clavePrivadaPem(), CUIT, AHORA).vence())
				.isEqualTo(AHORA.plus(30, ChronoUnit.DAYS));
	}

	/** Lo que haria ARCA con el CSR: una AC de prueba lo firma. */
	static String emitir(String csrPem, Instant vence) throws Exception {
		PKCS10CertificationRequest csr;
		try (PEMParser parser = new PEMParser(new StringReader(csrPem))) {
			csr = (PKCS10CertificationRequest) parser.readObject();
		}
		KeyPairGenerator generador = KeyPairGenerator.getInstance("RSA");
		generador.initialize(2048);
		KeyPair ac = generador.generateKeyPair();
		var certificado = new X509v3CertificateBuilder(new X500Name("CN=AC de prueba"), BigInteger.ONE,
				Date.from(vence.minus(400, ChronoUnit.DAYS)), Date.from(vence), csr.getSubject(),
				csr.getSubjectPublicKeyInfo())
				.build(new JcaContentSignerBuilder("SHA256withRSA").build(ac.getPrivate()));
		StringWriter salida = new StringWriter();
		try (JcaPEMWriter escritor = new JcaPEMWriter(salida)) {
			escritor.writeObject(certificado);
		}
		return salida.toString();
	}

	private void vigente() {
		Organization organizacion = mock(Organization.class);
		given(organizacion.getName()).willReturn("Centro de prueba");
		given(organizaciones.findByIdAndActiveTrue(ORG)).willReturn(Optional.of(organizacion));
	}

	private void guardable(OrganizationArca arca) {
		given(filas.findByOrganizationId(ORG)).willReturn(Optional.of(arca));
		given(filas.findForUpdateByOrganizationId(ORG)).willReturn(Optional.of(arca));
		given(filas.saveAndFlush(arca)).willReturn(arca);
	}

	private static OrganizationArca fila(long version) {
		OrganizationArca fila = BeanUtils.instantiateClass(OrganizationArca.class);
		ReflectionTestUtils.setField(fila, "organizationId", ORG);
		ReflectionTestUtils.setField(fila, "version", version);
		return fila;
	}

	/** La simulada de verdad vive en infrastructure; esta hace lo mismo sin cruzar capas. */
	private static final class FakeSimulada implements ServicioArca {
		@Override
		public boolean atiende(AmbienteArca ambiente) {
			return ambiente == AmbienteArca.SIMULADO;
		}

		@Override
		public Ticket acceder(AmbienteArca ambiente, Credencial credencial) {
			return new Ticket("simulado", "simulado", AHORA.plus(12, ChronoUnit.HOURS));
		}

		@Override
		public void verificarServicio(AmbienteArca ambiente) {
		}

		@Override
		public long ultimoAutorizado(AmbienteArca ambiente, Ticket ticket, String cuit, int puntoVenta, int tipo) {
			return 0L;
		}

		@Override
		public Cae solicitarCae(AmbienteArca ambiente, Ticket ticket, String cuit, Comprobante comprobante) {
			return new Cae("70000000000001", comprobante.fecha().plusDays(10));
		}
	}
	@Test
	@DisplayName("una clave o un certificado que no son PEM es 400 sobre su campo")
	void pem_ilegible() {
		assertThatThrownBy(() -> CertificadosArca.parsearClave("no es una clave"))
				.isInstanceOf(CampoInvalidoException.class)
				.hasMessageContaining("clave privada");
		assertThatThrownBy(() -> CertificadosArca.parsearCertificado("no es un certificado"))
				.isInstanceOf(CampoInvalidoException.class)
				.hasMessageContaining("BEGIN CERTIFICATE");
	}
}
