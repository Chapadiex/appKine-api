package com.akine.billing.infrastructure;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.akine.billing.application.ImpresorDeComprobanteFiscal;
import com.akine.billing.application.ImpresorDeComprobanteFiscal.Linea;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Component;

/**
 * PDF de un comprobante autorizado: una pagina A4 con emisor, letra y codigo, receptor, importe, CAE
 * y el QR de la RG 4892 de ARCA, dibujado con rectangulos (sin AWT).
 */
@Component
class ComprobanteFiscalPdf implements ImpresorDeComprobanteFiscal {

	static final String URL_QR = "https://www.afip.gob.ar/fe/qr/?p=";
	private static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
	private static final float MARGEN = 40f;
	private static final int MAXIMO_RENGLONES = 16;

	private final PDType1Font normal = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
	private final PDType1Font negrita = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);

	@Override
	public byte[] imprimir(Impresion i) {
		try (PDDocument documento = new PDDocument(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
			PDPage pagina = new PDPage(PDRectangle.A4);
			documento.addPage(pagina);
			float ancho = pagina.getMediaBox().getWidth();
			float alto = pagina.getMediaBox().getHeight();
			try (PDPageContentStream c = new PDPageContentStream(documento, pagina)) {
				float arriba = alto - MARGEN;
				float derecha = ancho - MARGEN;
				float medio = ancho / 2;

				// Cabecera: dos mitades y la letra en el medio.
				c.setLineWidth(0.8f);
				c.addRect(MARGEN, arriba - 120, derecha - MARGEN, 120);
				c.moveTo(medio, arriba - 120);
				c.lineTo(medio, arriba - 50);
				c.stroke();
				c.addRect(medio - 25, arriba - 50, 50, 50);
				c.stroke();
				texto(c, negrita, 28, medio - 9, arriba - 32, i.letra());
				texto(c, normal, 7, medio - 16, arriba - 45, "CÓD. " + String.format("%03d", i.tipoComprobante()));

				texto(c, negrita, 13, MARGEN + 10, arriba - 22, recortar(i.razonSocial(), 38));
				texto(c, normal, 9, MARGEN + 10, arriba - 40, recortar(nulo(i.domicilio()), 50));
				texto(c, normal, 9, MARGEN + 10, arriba - 54, i.condicionIva());
				if (sedeAparte(i)) {
					texto(c, normal, 9, MARGEN + 10, arriba - 68, "Sede " + recortar(i.sede(), 44));
				}

				texto(c, negrita, 15, medio + 35, arriba - 22, i.titulo().toUpperCase(Locale.ROOT));
				texto(c, normal, 10, medio + 35, arriba - 62, "Punto de venta y número: " + i.numero());
				texto(c, normal, 10, medio + 35, arriba - 78, "Fecha de emisión: " + i.fecha().format(DIA));
				texto(c, normal, 10, medio + 35, arriba - 94, "CUIT: " + cuit(i.cuitEmisor()));

				// Receptor.
				float y = arriba - 150;
				c.addRect(MARGEN, y - 30, derecha - MARGEN, 50);
				c.stroke();
				texto(c, negrita, 10, MARGEN + 10, y + 4, "Receptor: ");
				texto(c, normal, 10, MARGEN + 62, y + 4, recortar(nulo(i.receptorNombre()), 60));
				texto(c, normal, 10, MARGEN + 10, y - 14, documento(i.receptorDocTipo(), i.receptorDocNro())
						+ "     Condición frente al IVA: Consumidor final");

				// Detalle.
				y -= 70;
				c.addRect(MARGEN, y - 4, derecha - MARGEN, 20);
				c.stroke();
				texto(c, negrita, 10, MARGEN + 10, y + 2, "Detalle");
				texto(c, negrita, 10, derecha - 110, y + 2, "Importe");
				for (Linea linea : renglones(i.detalle())) {
					y -= 18;
					texto(c, normal, 10, MARGEN + 10, y, recortar(linea.descripcion(), 72));
					texto(c, normal, 10, derecha - 110, y, importe(linea.importe(), i.moneda()));
				}
				if (i.asociado() != null) {
					y -= 18;
					texto(c, normal, 9, MARGEN + 10, y, "Comprobante asociado: " + i.asociado());
				}

				y -= 22;
				c.moveTo(MARGEN, y);
				c.lineTo(derecha, y);
				c.stroke();
				texto(c, negrita, 12, derecha - 210, y - 20, "Total: " + importe(i.importe(), i.moneda()));

				// Pie: QR, CAE y leyendas.
				float base = MARGEN + 20;
				qr(c, contenidoQr(i), MARGEN, base, 110);
				texto(c, negrita, 10, MARGEN + 125, base + 80, "CAE: " + i.cae());
				texto(c, normal, 10, MARGEN + 125, base + 64, "Vencimiento del CAE: " + i.caeVence().format(DIA));
				if (i.simulado()) {
					texto(c, negrita, 11, MARGEN + 125, base + 40, "COMPROBANTE SIMULADO - SIN VALIDEZ FISCAL");
					texto(c, normal, 9, MARGEN + 125, base + 24, "El CAE y el QR son de prueba: no se pidieron a ARCA.");
				}
				else {
					texto(c, normal, 9, MARGEN + 125, base + 40, "Comprobante autorizado por ARCA");
				}
			}
			documento.save(salida);
			return salida.toByteArray();
		}
		catch (IOException e) {
			throw new UncheckedIOException("No se pudo armar el PDF del comprobante", e);
		}
	}

	/** URL del QR de la RG 4892: los datos del comprobante en JSON, en base64. */
	static String contenidoQr(Impresion i) {
		String json = """
				{"ver":1,"fecha":"%s","cuit":%s,"ptoVta":%d,"tipoCmp":%d,"nroCmp":%d,"importe":%s,"moneda":"PES",\
				"ctz":1,"tipoDocRec":%d,"nroDocRec":%d,"tipoCodAut":"E","codAut":%s}""".formatted(
				i.fecha(), i.cuitEmisor(), i.puntoVenta(), i.tipoComprobante(), i.numeroSinFormato(),
				i.importe().setScale(2).toPlainString(), i.receptorDocTipo(), i.receptorDocNro(), i.cae());
		return URL_QR + Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
	}

	private static void qr(PDPageContentStream c, String contenido, float x, float y, float lado) throws IOException {
		BitMatrix matriz;
		try {
			matriz = new QRCodeWriter().encode(contenido, com.google.zxing.BarcodeFormat.QR_CODE, 0, 0,
					Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M, EncodeHintType.MARGIN, 0));
		}
		catch (WriterException e) {
			throw new IllegalStateException("No se pudo armar el QR del comprobante", e);
		}
		float modulo = lado / matriz.getWidth();
		for (int fila = 0; fila < matriz.getHeight(); fila++) {
			for (int columna = 0; columna < matriz.getWidth(); columna++) {
				if (matriz.get(columna, fila)) {
					c.addRect(x + columna * modulo, y + lado - (fila + 1) * modulo, modulo, modulo);
				}
			}
		}
		c.fill();
	}

	private static void texto(PDPageContentStream c, PDType1Font fuente, float tamano, float x, float y, String texto)
			throws IOException {
		c.beginText();
		c.setFont(fuente, tamano);
		c.newLineAtOffset(x, y);
		c.showText(imprimible(texto));
		c.endText();
	}

	/** Helvetica estandar es WinAnsi: lo que no entra se reemplaza para que el PDF no falle. */
	static String imprimible(String texto) {
		if (texto == null) {
			return "";
		}
		StringBuilder limpio = new StringBuilder(texto.length());
		for (char caracter : texto.toCharArray()) {
			limpio.append(caracter < 256 && caracter >= 32 ? caracter : '?');
		}
		return limpio.toString();
	}

	/** La sede se imprime sola si no repite el nombre del emisor. */
	static boolean sedeAparte(Impresion i) {
		String sede = nulo(i.sede()).strip();
		return !sede.isEmpty() && !sede.equalsIgnoreCase(nulo(i.razonSocial()).strip());
	}

	/** Hasta {@value #MAXIMO_RENGLONES} renglones; lo que sobra se junta en el ultimo. */
	static List<Linea> renglones(List<Linea> detalle) {
		if (detalle.size() <= MAXIMO_RENGLONES) {
			return detalle;
		}
		List<Linea> resto = detalle.subList(MAXIMO_RENGLONES - 1, detalle.size());
		BigDecimal suma = resto.stream().map(Linea::importe).reduce(BigDecimal.ZERO, BigDecimal::add);
		List<Linea> lineas = new ArrayList<>(detalle.subList(0, MAXIMO_RENGLONES - 1));
		lineas.add(new Linea("Otras " + resto.size() + " prestaciones", suma));
		return lineas;
	}

	private static String documento(int tipo, long numero) {
		return tipo == 96 ? "DNI: " + numero : "Sin identificar";
	}

	private static String cuit(String cuit) {
		return cuit == null || cuit.length() != 11 ? nulo(cuit)
				: cuit.substring(0, 2) + "-" + cuit.substring(2, 10) + "-" + cuit.substring(10);
	}

	private static String importe(BigDecimal importe, String moneda) {
		DecimalFormat formato = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.forLanguageTag("es-AR")));
		return ("ARS".equals(moneda) ? "$ " : moneda + " ") + formato.format(importe);
	}

	private static String recortar(String texto, int maximo) {
		String valor = nulo(texto);
		return valor.length() <= maximo ? valor : valor.substring(0, maximo - 1) + ".";
	}

	private static String nulo(String texto) {
		return texto == null ? "" : texto;
	}
}
