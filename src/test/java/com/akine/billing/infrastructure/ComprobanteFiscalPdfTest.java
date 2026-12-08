package com.akine.billing.infrastructure;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.akine.billing.application.ImpresorDeComprobanteFiscal.Impresion;
import com.akine.billing.application.ImpresorDeComprobanteFiscal.Linea;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ComprobanteFiscalPdfTest {

	private final ComprobanteFiscalPdf pdf = new ComprobanteFiscalPdf();

	private static Impresion impresion(String sede, boolean simulado, List<Linea> detalle) {
		return new Impresion("Nota de crédito", "C", 13, "00012-00000001", 12, 1, LocalDate.of(2026, 12, 8),
				"Centro Demo Kinesio", "20310070557", "Responsable Monotributo", "Av. Colón 100", sede,
				"Aguirre, Pablo", 96, 43343820, detalle, new BigDecimal("6600.00"), "ARS", "71825931013830",
				LocalDate.of(2026, 12, 18), "Factura C 00012-00000002", simulado);
	}

	private String texto(Impresion impresion) throws IOException {
		try (PDDocument documento = Loader.loadPDF(pdf.imprimir(impresion))) {
			return new PDFTextStripper().getText(documento);
		}
	}

	@Test
	@DisplayName("el simulado no dice que lo autorizo ARCA, conserva las tildes y lista cada prestacion")
	void simulado_con_tildes_y_detalle() throws IOException {
		String texto = texto(impresion("Centro Demo Kinesio", true, List.of(
				new Linea("Anulación: Kinesiología (coseguro) del 08/12/2026", new BigDecimal("6600.00")))));

		assertThat(texto).contains("NOTA DE CRÉDITO", "Fecha de emisión", "Kinesiología (coseguro) del 08/12/2026",
				"SIN VALIDEZ FISCAL").doesNotContain("autorizado por ARCA").doesNotContain("Sede ");
	}

	@Test
	@DisplayName("la sede aparece si no repite el nombre del emisor, y el real dice que lo autorizo ARCA")
	void real_con_sede_distinta() throws IOException {
		String texto = texto(impresion("Sede Norte", false, List.of(new Linea("Kinesiología", BigDecimal.TEN))));

		assertThat(texto).contains("Sede Norte", "autorizado por ARCA").doesNotContain("SIMULADO");
	}

	@Test
	@DisplayName("mas de dieciseis renglones se juntan en el ultimo con la suma del resto")
	void renglones_de_mas() {
		List<Linea> veinte = java.util.stream.IntStream.range(0, 20)
				.mapToObj(n -> new Linea("Sesión " + n, BigDecimal.ONE)).toList();

		List<Linea> impresos = ComprobanteFiscalPdf.renglones(veinte);

		assertThat(impresos).hasSize(16);
		assertThat(impresos.getLast()).isEqualTo(new Linea("Otras 5 prestaciones", new BigDecimal("5")));
	}
}
