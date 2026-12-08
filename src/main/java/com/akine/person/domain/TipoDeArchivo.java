package com.akine.person.domain;

/**
 * Qué tipo de archivo es, decidido por los BYTES, y qué archivos el padrón rechaza.
 *
 * <h2>Se acepta cualquier documento o foto (decisión del usuario, 08/12/2026)</h2>
 *
 * <p>La lista blanca original era PDF, PNG y JPEG. En la práctica dejaba afuera lo que un
 * mostrador realmente recibe: la foto de un iPhone (HEIC), una imagen WebP de WhatsApp, un Word o
 * un Excel con una orden, un texto. Ahora se acepta todo menos los <b>programas ejecutables</b>
 * (Windows, Linux y macOS), que no tienen ningún caso de uso administrativo.
 *
 * <h2>Por qué abrir la lista no reabre el caso "archivo malicioso"</h2>
 *
 * <p>RN-M25-001 lista "archivo malicioso" como caso borde, y el riesgo concreto es un XSS
 * almacenado: un HTML o un SVG con {@code <script>} servido después desde el mismo origen. Eso lo
 * cierra la DESCARGA, no esta lista: siempre sale con {@code Content-Disposition: attachment} y
 * {@code X-Content-Type-Options: nosniff}, así que el navegador lo guarda y nunca lo ejecuta.
 *
 * <p>Además el tipo declarado por el cliente se sigue descartando. Lo que se guarda en
 * {@code content_type} es el tipo DETECTADO por la firma binaria; un archivo cuya firma no se
 * reconoce se guarda como {@code application/octet-stream}. Así un HTML o un SVG nunca queda
 * etiquetado como imagen y la pantalla nunca lo muestra en línea: sólo se descarga, y el sistema
 * operativo lo abre por la extensión del nombre original.
 *
 * <p>No se usa {@code Files.probeContentType} ni {@code URLConnection.guessContentTypeFromStream}:
 * el primero mira la extensión en varias plataformas, que elige quien sube.
 */
public final class TipoDeArchivo {

	/** El tipo de todo archivo cuya firma no se reconoce: sólo se descarga. */
	public static final String GENERICO = "application/octet-stream";

	private static final byte[] FIRMA_PDF = {0x25, 0x50, 0x44, 0x46, 0x2D};
	private static final byte[] FIRMA_PNG = {
			(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
	private static final byte[] FIRMA_JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
	private static final byte[] FIRMA_GIF87 = {0x47, 0x49, 0x46, 0x38, 0x37, 0x61};
	private static final byte[] FIRMA_GIF89 = {0x47, 0x49, 0x46, 0x38, 0x39, 0x61};
	private static final byte[] FIRMA_RIFF = {0x52, 0x49, 0x46, 0x46};
	private static final byte[] FIRMA_WEBP = {0x57, 0x45, 0x42, 0x50};
	private static final byte[] FIRMA_FTYP = {0x66, 0x74, 0x79, 0x70};
	private static final byte[] FIRMA_TIFF_LE = {0x49, 0x49, 0x2A, 0x00};
	private static final byte[] FIRMA_TIFF_BE = {0x4D, 0x4D, 0x00, 0x2A};

	/** Ejecutable de Windows (EXE, DLL, SCR): {@code MZ}. */
	private static final byte[] FIRMA_MZ = {0x4D, 0x5A};
	/** Ejecutable de Linux: {@code \x7fELF}. */
	private static final byte[] FIRMA_ELF = {0x7F, 0x45, 0x4C, 0x46};
	/** Ejecutables de macOS (Mach-O de 32 y 64 bits, en los dos órdenes, y universal). */
	private static final byte[][] FIRMAS_MACHO = {
			{(byte) 0xFE, (byte) 0xED, (byte) 0xFA, (byte) 0xCE},
			{(byte) 0xFE, (byte) 0xED, (byte) 0xFA, (byte) 0xCF},
			{(byte) 0xCE, (byte) 0xFA, (byte) 0xED, (byte) 0xFE},
			{(byte) 0xCF, (byte) 0xFA, (byte) 0xED, (byte) 0xFE},
			{(byte) 0xCA, (byte) 0xFE, (byte) 0xBA, (byte) 0xBE}};

	private TipoDeArchivo() {
		// Detector sin estado.
	}

	/**
	 * El tipo MIME de estos bytes: el de la firma si se reconoce, {@link #GENERICO} si no.
	 *
	 * <p>Devuelve {@code null} si el contenido está vacío o es un programa ejecutable: el llamador
	 * lo rechaza con {@code TIPO_NO_PERMITIDO}.
	 */
	public static String detectar(byte[] contenido) {
		if (contenido == null || contenido.length == 0 || esEjecutable(contenido)) {
			return null;
		}
		if (empiezaCon(contenido, 0, FIRMA_PDF)) {
			return "application/pdf";
		}
		if (empiezaCon(contenido, 0, FIRMA_PNG)) {
			return "image/png";
		}
		if (empiezaCon(contenido, 0, FIRMA_JPEG)) {
			return "image/jpeg";
		}
		if (empiezaCon(contenido, 0, FIRMA_GIF87) || empiezaCon(contenido, 0, FIRMA_GIF89)) {
			return "image/gif";
		}
		if (empiezaCon(contenido, 0, FIRMA_RIFF) && empiezaCon(contenido, 8, FIRMA_WEBP)) {
			return "image/webp";
		}
		if (empiezaCon(contenido, 0, FIRMA_TIFF_LE) || empiezaCon(contenido, 0, FIRMA_TIFF_BE)) {
			return "image/tiff";
		}
		if (empiezaCon(contenido, 4, FIRMA_FTYP) && contenido.length >= 12) {
			String marca = new String(contenido, 8, 4, java.nio.charset.StandardCharsets.US_ASCII);
			switch (marca) {
				case "heic", "heix", "heim", "heis", "hevc", "hevx" -> {
					return "image/heic";
				}
				case "mif1", "msf1" -> {
					return "image/heif";
				}
				case "avif", "avis" -> {
					return "image/avif";
				}
				default -> {
					// Un video MP4/MOV también es ftyp: no es una imagen, se descarga.
				}
			}
		}
		return GENERICO;
	}

	/** Lo que se acepta, para decirlo en el mensaje de error y en el contrato. */
	public static String permitidos() {
		return "cualquier documento o foto, salvo programas ejecutables";
	}

	private static boolean esEjecutable(byte[] contenido) {
		if (empiezaCon(contenido, 0, FIRMA_MZ) || empiezaCon(contenido, 0, FIRMA_ELF)) {
			return true;
		}
		for (byte[] firma : FIRMAS_MACHO) {
			if (empiezaCon(contenido, 0, firma)) {
				return true;
			}
		}
		return false;
	}

	private static boolean empiezaCon(byte[] contenido, int desde, byte[] firma) {
		if (contenido.length < desde + firma.length) {
			return false;
		}
		for (int i = 0; i < firma.length; i++) {
			if (contenido[desde + i] != firma[i]) {
				return false;
			}
		}
		return true;
	}
}
