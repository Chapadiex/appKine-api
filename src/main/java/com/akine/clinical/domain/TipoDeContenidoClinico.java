package com.akine.clinical.domain;

/**
 * Qué tipo de archivo es, decidido por los BYTES, y qué archivos la Historia Clínica rechaza.
 *
 * <h2>Por qué no se reusa {@code person.domain.TipoDeArchivo}</h2>
 *
 * <p>Porque es de otro módulo y ArchUnit rechaza importarlo
 * ({@code modulos_solo_se_alcanzan_por_su_spi}). Es la misma duplicación deliberada que el
 * adaptador de storage, con la misma condición de salida: al tercer consumidor se extrae a
 * {@code platform}. Las dos clases tienen que decir lo mismo.
 *
 * <h2>Se acepta cualquier documento o foto (decisión del usuario, 08/12/2026)</h2>
 *
 * <p>Se rechazan sólo los programas ejecutables. El XSS almacenado (un HTML o SVG con script) lo
 * cierra la descarga, que sale siempre con {@code attachment} y {@code nosniff}; además lo que no
 * tiene firma conocida se guarda como {@code application/octet-stream} y nunca se muestra en línea.
 * El tipo declarado por el cliente se sigue descartando. Ver {@code person.domain.TipoDeArchivo}.
 */
public final class TipoDeContenidoClinico {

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

	private TipoDeContenidoClinico() {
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
