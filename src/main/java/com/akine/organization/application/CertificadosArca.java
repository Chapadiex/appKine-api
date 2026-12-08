package com.akine.organization.application;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.X500NameBuilder;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.asn1.x509.Certificate;
import org.bouncycastle.openssl.PEMKeyPair;
import org.bouncycastle.openssl.PEMParser;
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter;
import org.bouncycastle.openssl.jcajce.JcaPEMWriter;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.pkcs.PKCS10CertificationRequest;
import org.bouncycastle.pkcs.jcajce.JcaPKCS10CertificationRequestBuilder;

/**
 * Clave, pedido de certificado (CSR) y lectura del certificado que devuelve ARCA. Sin estado: todo
 * entra y sale en PEM. Las fallas de lectura son {@link CampoInvalidoException} sobre el campo que
 * las trajo, para que el formulario las marque.
 */
public final class CertificadosArca {

	private static final String FIRMA = "SHA256withRSA";
	private static final Pattern CUIT_DEL_SUJETO = Pattern.compile("CUIT\\s*(\\d{11})");
	private static final DateTimeFormatter ASN1 = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

	private CertificadosArca() {
	}

	/** Clave RSA 2048 y CSR con el sujeto que pide ARCA. */
	public static ClaveYPedido generar(String razonSocial, String cuit, long organizationId) {
		try {
			KeyPairGenerator generador = KeyPairGenerator.getInstance("RSA");
			generador.initialize(2048, new SecureRandom());
			KeyPair par = generador.generateKeyPair();
			var sujeto = new X500NameBuilder(BCStyle.INSTANCE)
					.addRDN(BCStyle.C, "AR")
					.addRDN(BCStyle.O, razonSocial)
					.addRDN(BCStyle.CN, "akine" + organizationId)
					.addRDN(BCStyle.SERIALNUMBER, "CUIT " + cuit)
					.build();
			PKCS10CertificationRequest csr = new JcaPKCS10CertificationRequestBuilder(sujeto, par.getPublic())
					.build(new JcaContentSignerBuilder(FIRMA).build(par.getPrivate()));
			return new ClaveYPedido(pem(par.getPrivate()), pem(csr));
		}
		catch (GeneralSecurityException | OperatorCreationException | IOException e) {
			throw new IllegalStateException("No se pudo generar la clave del certificado", e);
		}
	}

	/**
	 * Lee el certificado y comprueba que este vigente, que sea de la clave dada y, si el sujeto trae
	 * un CUIT, que sea el configurado.
	 */
	public static CertificadoLeido leer(String certificadoPem, String clavePrivadaPem, String cuitEsperado,
			Instant ahora) {
		X509Certificate certificado = parsearCertificado(certificadoPem);
		Instant vence = vencimiento(certificado);
		if (!vence.isAfter(ahora)) {
			throw new CampoInvalidoException("certificadoPem", "El certificado esta vencido");
		}
		// Con el estilo de BouncyCastle: el JDK (RFC 2253) escribe SERIALNUMBER como OID en hexa.
		String sujeto = X500Name.getInstance(BCStyle.INSTANCE, certificado.getSubjectX500Principal().getEncoded()).toString();
		Matcher cuit = CUIT_DEL_SUJETO.matcher(sujeto);
		if (cuitEsperado != null && cuit.find() && !cuit.group(1).equals(cuitEsperado)) {
			throw new CampoInvalidoException("certificadoPem",
					"El certificado es del CUIT " + cuit.group(1) + " y el configurado es " + cuitEsperado);
		}
		PrivateKey clave = parsearClave(clavePrivadaPem);
		if (!mismaClave(certificado, clave)) {
			throw new CampoInvalidoException("certificadoPem",
					"El certificado no corresponde a la clave privada. Si generaste el pedido en AKINE, "
							+ "subí el certificado que ARCA emitió para ese pedido");
		}
		return new CertificadoLeido(sujeto, vence);
	}

	/** La clave en PEM (PKCS#1 o PKCS#8). */
	public static PrivateKey parsearClave(String clavePrivadaPem) {
		try (PEMParser parser = new PEMParser(new StringReader(clavePrivadaPem))) {
			Object leido = parser.readObject();
			JcaPEMKeyConverter conversor = new JcaPEMKeyConverter();
			if (leido instanceof PEMKeyPair par) {
				return conversor.getKeyPair(par).getPrivate();
			}
			if (leido instanceof PrivateKeyInfo info) {
				return conversor.getPrivateKey(info);
			}
		}
		catch (IOException | RuntimeException e) {
			// cae abajo
		}
		throw new CampoInvalidoException("clavePrivadaPem",
				"La clave privada no es un PEM valido (BEGIN PRIVATE KEY o BEGIN RSA PRIVATE KEY) sin contraseña");
	}

	public static X509Certificate parsearCertificado(String certificadoPem) {
		try {
			return (X509Certificate) CertificateFactory.getInstance("X.509")
					.generateCertificate(new ByteArrayInputStream(certificadoPem.trim().getBytes(StandardCharsets.US_ASCII)));
		}
		catch (GeneralSecurityException | RuntimeException e) {
			throw new CampoInvalidoException("certificadoPem",
					"El certificado no es un PEM valido (BEGIN CERTIFICATE)");
		}
	}

	/**
	 * notAfter leido del ASN.1: X.509 lo guarda en UTC como {@code yyMMddHHmmssZ} o
	 * {@code yyyyMMddHHmmssZ}, y {@code Time.getTime()} lo normaliza a cuatro digitos de año. Asi no
	 * se pasa por {@code java.util.Date}.
	 */
	static Instant vencimiento(X509Certificate certificado) {
		try {
			String texto = Certificate.getInstance(certificado.getEncoded()).getEndDate().getTime();
			return LocalDateTime.parse(texto.substring(0, 14), ASN1).toInstant(ZoneOffset.UTC);
		}
		catch (GeneralSecurityException | RuntimeException e) {
			throw new CampoInvalidoException("certificadoPem", "El certificado no tiene un vencimiento legible");
		}
	}

	private static boolean mismaClave(X509Certificate certificado, PrivateKey clave) {
		try {
			byte[] muestra = new byte[32];
			new SecureRandom().nextBytes(muestra);
			Signature firma = Signature.getInstance(FIRMA);
			firma.initSign(clave);
			firma.update(muestra);
			byte[] firmado = firma.sign();
			Signature verificacion = Signature.getInstance(FIRMA);
			verificacion.initVerify(certificado.getPublicKey());
			verificacion.update(muestra);
			return verificacion.verify(firmado);
		}
		catch (GeneralSecurityException e) {
			return false;
		}
	}

	private static String pem(Object objeto) throws IOException {
		StringWriter salida = new StringWriter();
		try (JcaPEMWriter escritor = new JcaPEMWriter(salida)) {
			escritor.writeObject(objeto);
		}
		return salida.toString();
	}

	public record ClaveYPedido(String clavePrivadaPem, String csrPem) {
	}

	public record CertificadoLeido(String sujeto, Instant vence) {
	}
}
