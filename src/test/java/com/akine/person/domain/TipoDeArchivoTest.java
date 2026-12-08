package com.akine.person.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * El detector de tipo real. Lo que estos casos fijan es que la decisión <b>no dependa de nada que
 * el cliente elija</b>: ni la extensión ni el {@code Content-Type} declarado.
 */
@DisplayName("TipoDeArchivo")
class TipoDeArchivoTest {

	@Test
	@DisplayName("reconoce PDF e imágenes por su firma binaria, también las del iPhone")
	void reconoce_por_firma() {
		assertThat(TipoDeArchivo.detectar("%PDF-1.7\nalgo".getBytes(StandardCharsets.US_ASCII)))
				.isEqualTo("application/pdf");
		assertThat(TipoDeArchivo.detectar(new byte[] {
				(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00}))
				.isEqualTo("image/png");
		assertThat(TipoDeArchivo.detectar(new byte[] {
				(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00}))
				.isEqualTo("image/jpeg");
		assertThat(TipoDeArchivo.detectar(ascii("GIF89a....")))
				.isEqualTo("image/gif");
		assertThat(TipoDeArchivo.detectar(ascii("RIFF\0\0\0\0WEBPVP8 ")))
				.isEqualTo("image/webp");
		assertThat(TipoDeArchivo.detectar(ascii("\0\0\0\u0018ftypheic\0\0\0\0mif1")))
				.isEqualTo("image/heic");
	}

	@Test
	@DisplayName("Word, Excel, texto o un HTML se aceptan, pero como binario genérico")
	void lo_desconocido_entra_como_generico() {
		assertThat(TipoDeArchivo.detectar(ascii("PK\u0003\u0004word/document.xml")))
				.isEqualTo(TipoDeArchivo.GENERICO);
		assertThat(TipoDeArchivo.detectar(ascii("una nota en texto")))
				.isEqualTo(TipoDeArchivo.GENERICO);
		// Un HTML con script nunca queda etiquetado como algo que el navegador muestre en línea.
		assertThat(TipoDeArchivo.detectar(ascii("<html><script>alert(1)</script></html>")))
				.isEqualTo(TipoDeArchivo.GENERICO);
		// Un video también es ftyp, pero no es una imagen.
		assertThat(TipoDeArchivo.detectar(ascii("\0\0\0\u0018ftypisom\0\0\0\0")))
				.isEqualTo(TipoDeArchivo.GENERICO);
	}

	@Test
	@DisplayName("un programa ejecutable o un archivo vacío se rechazan")
	void ejecutables_y_vacios_no_entran() {
		assertThat(TipoDeArchivo.detectar(ascii("MZ\u0090\0programa"))).isNull();
		assertThat(TipoDeArchivo.detectar(ascii("\u007fELF\u0002\u0001"))).isNull();
		assertThat(TipoDeArchivo.detectar(new byte[] {
				(byte) 0xCF, (byte) 0xFA, (byte) 0xED, (byte) 0xFE, 0x07})).isNull();
		assertThat(TipoDeArchivo.detectar(null)).isNull();
		assertThat(TipoDeArchivo.detectar(new byte[0])).isNull();
	}

	private static byte[] ascii(String texto) {
		return texto.getBytes(StandardCharsets.ISO_8859_1);
	}
}
