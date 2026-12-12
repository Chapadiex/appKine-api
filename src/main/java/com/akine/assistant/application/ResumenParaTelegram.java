package com.akine.assistant.application;

import com.akine.assistant.application.RespuestaDelAsistente.AccionParaConfirmar;
import com.akine.assistant.spi.DatosDePersona;
import com.akine.assistant.spi.Periodo;
import com.akine.assistant.spi.Tarjeta;
import com.akine.assistant.spi.Tarjeta.ClaseEnTarjeta;
import com.akine.assistant.spi.Tarjeta.ImputacionEnTarjeta;
import com.akine.assistant.spi.Tarjeta.ItemDeAsistencia;
import com.akine.assistant.spi.Tarjeta.OpcionDeTarjeta;
import com.akine.assistant.spi.Tarjeta.TarjetaDeAsistencia;
import com.akine.assistant.spi.Tarjeta.TarjetaDeAtencion;
import com.akine.assistant.spi.Tarjeta.TarjetaDeLlegada;
import com.akine.assistant.spi.Tarjeta.TarjetaDePaciente;
import com.akine.assistant.spi.Tarjeta.TarjetaDePago;
import com.akine.assistant.spi.Tarjeta.TarjetaDeTurno;
import com.akine.assistant.spi.Tarjeta.TratamientoEnTarjeta;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Lo que el bot muestra antes de grabar (docs/diseno/AKINE-telegram.md §4): la misma tarjeta que la
 * pantalla, en texto plano, para que la persona lea lo que entendio el asistente y lo confirme o lo
 * descarte con un boton. En Telegram no se edita: lo que esta mal se corrige mandando el mensaje de
 * nuevo, asi que el resumen nombra todo lo que se va a grabar, sin ids.
 */
final class ResumenParaTelegram {

	private static final Locale ES_AR = Locale.forLanguageTag("es-AR");
	private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm", ES_AR);
	private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy", ES_AR);
	private static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("dd/MM", ES_AR);
	private static final DateTimeFormatter DIA_DEL_TURNO_CON_ANIO = DateTimeFormatter.ofPattern("EEEE dd/MM/yyyy", ES_AR);
	/** Cuantos horarios libres se nombran en un mensaje: los demas, en AKINE. */
	private static final int HORARIOS_NOMBRADOS = 8;
	private static final Map<String, String> MEDIOS = Map.of(
			"EFECTIVO", "Efectivo",
			"TRANSFERENCIA", "Transferencia",
			"TARJETA_DEBITO", "Tarjeta de débito",
			"TARJETA_CREDITO", "Tarjeta de crédito");

	private ResumenParaTelegram() {
	}

	/** El titulo, lo que se graba linea por linea y los avisos. La pregunta la agrega el bot. */
	static String de(AccionParaConfirmar accion, Tarjeta tarjeta, List<String> sinReconocer, ZoneId zona) {
		StringBuilder texto = new StringBuilder("Entendí esto: ")
				.append(accion.titulo() == null || accion.titulo().isBlank() ? "una carga" : accion.titulo())
				.append(".\n");
		lineas(tarjeta, zona).forEach(l -> texto.append("\n• ").append(l));
		if (!sinReconocer.isEmpty()) {
			texto.append("\n• No reconocí como práctica: ").append(String.join(", ", sinReconocer))
					.append(" (queda en la nota)");
		}
		accion.avisos().forEach(a -> texto.append("\n⚠️ ").append(a));
		return texto.toString();
	}

	static List<String> lineas(Tarjeta tarjeta, ZoneId zona) {
		return switch (tarjeta) {
			case TarjetaDePago p -> pago(p);
			case TarjetaDeAtencion a -> atencion(a);
			case TarjetaDeLlegada l -> List.of("Paciente: " + l.nombre(),
					"Turno de las " + HORA.format(l.hora().atZone(zona)));
			case TarjetaDeAsistencia a -> asistencia(a, zona);
			case TarjetaDePaciente p -> paciente(p);
			case TarjetaDeTurno t -> turno(t, zona);
		};
	}

	private static List<String> pago(TarjetaDePago p) {
		List<String> lineas = new ArrayList<>();
		lineas.add("Paciente: " + p.nombre());
		lineas.add("Monto: " + dinero(p.total()));
		lineas.add("Medio: " + (p.medio() == null ? "sin decir" : MEDIOS.getOrDefault(p.medio(), p.medio())));
		for (ImputacionEnTarjeta i : p.imputaciones()) {
			if (i.importe() != null && i.importe().signum() > 0) {
				lineas.add("Se aplica a " + i.concepto() + (i.fecha() == null ? "" : " del " + DIA.format(i.fecha()))
						+ ": " + dinero(i.importe()));
			}
		}
		if (p.anticipo() != null && p.anticipo().signum() > 0) {
			lineas.add("Queda a favor: " + dinero(p.anticipo()));
		}
		return lineas;
	}

	private static List<String> atencion(TarjetaDeAtencion a) {
		List<String> lineas = new ArrayList<>();
		lineas.add("Paciente: " + a.nombre());
		String turno = etiqueta(a.turnos(), a.turnoId());
		if (turno != null) {
			lineas.add("Turno: " + turno);
		}
		else if (a.turnoId() == null) {
			String oferta = etiqueta(a.ofertas(), a.ofertaId());
			lineas.add("Sin turno" + (oferta == null ? "" : " · " + oferta));
		}
		String caso = etiqueta(a.casos(), a.casoId());
		if (caso != null) {
			lineas.add("Caso: " + caso);
		}
		List<String> practicas = a.tratamientos().stream().filter(t -> t.practicaId() != null)
				.map(t -> t.nombre() == null ? t.texto() : t.nombre()).toList();
		if (!practicas.isEmpty()) {
			lineas.add("Tratamientos: " + String.join(", ", practicas));
		}
		if (a.nota() != null && !a.nota().isBlank()) {
			lineas.add("Nota: " + a.nota().strip());
		}
		lineas.add(a.cerrar() ? "Cierra la sesión" : "La sesión queda abierta");
		return lineas;
	}

	private static List<String> turno(TarjetaDeTurno t, ZoneId zona) {
		List<String> lineas = new ArrayList<>();
		agregar(lineas, "Servicio", etiqueta(t.ofertas(), t.ofertaId()));
		agregar(lineas, "Profesional", etiqueta(t.profesionales(), t.profesionalId()));
		if (t.inicio() != null) {
			lineas.add("Día: " + DIA_DEL_TURNO_CON_ANIO.format(t.fecha()) + " a las " + HORA.format(t.inicio().atZone(zona)));
		}
		agregar(lineas, "Observaciones", t.observaciones());
		lineas.add(t.avisoPorMail() ? t.nombre() + " recibe el aviso por mail"
				: t.nombre() + " no tiene mail cargado: no le llega el aviso");
		return lineas;
	}

	/**
	 * Lo que falta elegir de un turno, con lo que hay que hacer (textos de la maqueta del 10/12/2026), o
	 * {@code null} si se puede confirmar. En Telegram no se elige: se manda el mensaje de nuevo.
	 */
	static String eleccionDeTurno(TarjetaDeTurno t) {
		if (t.ofertaId() == null) {
			return "No sé qué servicio es el turno de " + t.nombre() + ": puede ser "
					+ enumerar(t.ofertas().stream().map(o -> servicio(o.etiqueta())).toList())
					+ ". Mandá el mensaje de nuevo diciendo cuál, o reservalo desde AKINE.";
		}
		String servicio = servicio(etiqueta(t.ofertas(), t.ofertaId()));
		String dia = Periodo.dia(t.fecha());
		String profesional = etiqueta(t.profesionales(), t.profesionalId());
		if (t.inicio() == null) {
			if (t.horarios().isEmpty()) {
				return "El " + dia + " no hay horarios libres para " + servicio
						+ (profesional == null ? "" : " con " + profesional)
						+ ". Mandá el mensaje de nuevo con otro día, o reservalo desde AKINE.";
			}
			List<String> libres = t.horarios().stream().limit(HORARIOS_NOMBRADOS).map(OpcionDeTarjeta::etiqueta).toList();
			String hora = t.horaPedida() == null ? "esa hora" : "las " + t.horaPedida();
			return (profesional == null
					? "A " + hora + " no hay ningún profesional libre para " + servicio + ". Ese día hay libre: "
					: "A " + hora + " " + profesional + " ya tiene un turno. Ese día tiene libre: ")
					+ enumerar(libres) + (t.horarios().size() > libres.size() ? " (y más)" : "")
					+ ". Mandá el mensaje de nuevo con el horario, o reservalo desde AKINE.";
		}
		if (t.profesionalId() == null && !t.profesionales().isEmpty()) {
			return servicio + " el " + dia + " a las " + t.horaPedida() + " lo pueden atender "
					+ enumerar(t.profesionales().stream().map(OpcionDeTarjeta::etiqueta).toList())
					+ ". Mandá el mensaje de nuevo diciendo con quién.";
		}
		return null;
	}

	/** La hora del horario elegido, por su opcion (ya en la zona de la sede) o la pedida. */
	/** "Kinesiología · 45 min" → "Kinesiología". */
	private static String servicio(String etiqueta) {
		if (etiqueta == null) {
			return "el servicio";
		}
		int corte = etiqueta.lastIndexOf(" · ");
		return corte < 0 ? etiqueta : etiqueta.substring(0, corte);
	}

	/** "a", "a y b", "a, b y c". */
	static String enumerar(List<String> items) {
		if (items.size() <= 1) {
			return String.join("", items);
		}
		return String.join(", ", items.subList(0, items.size() - 1)) + " y " + items.getLast();
	}

	private static List<String> asistencia(TarjetaDeAsistencia a, ZoneId zona) {
		ClaseEnTarjeta clase = a.clases().stream().filter(c -> Objects.equals(c.claseId(), a.claseId())).findFirst()
				.orElse(null);
		if (clase == null) {
			return List.of();
		}
		List<String> lineas = new ArrayList<>();
		lineas.add("Clase: " + clase.titulo() + (clase.inicio() == null ? "" : " de las "
				+ HORA.format(clase.inicio().atZone(zona))));
		List<String> presentes = nombres(clase.items(), "PRESENTE");
		List<String> ausentes = nombres(clase.items(), "AUSENTE");
		if (!presentes.isEmpty()) {
			lineas.add("Presentes: " + String.join(", ", presentes));
		}
		if (!ausentes.isEmpty()) {
			lineas.add("Ausentes: " + String.join(", ", ausentes));
		}
		return lineas;
	}

	private static List<String> nombres(List<ItemDeAsistencia> items, String resultado) {
		return items.stream().filter(i -> resultado.equals(i.resultado())).map(ItemDeAsistencia::nombre).toList();
	}

	private static List<String> paciente(TarjetaDePaciente p) {
		DatosDePersona d = p.datos();
		List<String> lineas = new ArrayList<>();
		if (p.personaId() == null) {
			lineas.add("Nombre: " + texto(d.nombre()) + " " + texto(d.apellido()));
			agregar(lineas, "Documento", d.documento() == null ? null
					: (p.tipoDocumento() == null ? "" : p.tipoDocumento() + " ") + d.documento());
			agregar(lineas, "Teléfono", d.telefono());
			agregar(lineas, "Email", d.email());
			agregar(lineas, "Nacimiento", d.fechaNacimiento() == null ? null : FECHA.format(d.fechaNacimiento()));
			return lineas;
		}
		DatosDePersona antes = p.anterior() == null ? DatosDePersona.VACIO : p.anterior();
		cambio(lineas, "Documento", antes, d, DatosDePersona::documento);
		cambio(lineas, "Teléfono", antes, d, DatosDePersona::telefono);
		cambio(lineas, "Email", antes, d, DatosDePersona::email);
		cambio(lineas, "Nacimiento", antes, d,
				x -> x.fechaNacimiento() == null ? null : FECHA.format(x.fechaNacimiento()));
		return lineas;
	}

	private static void cambio(List<String> lineas, String campo, DatosDePersona antes, DatosDePersona despues,
			Function<DatosDePersona, String> dato) {
		String nuevo = dato.apply(despues);
		if (nuevo != null) {
			String viejo = dato.apply(antes);
			lineas.add(campo + ": " + (viejo == null ? "(vacío)" : viejo) + " → " + nuevo);
		}
	}

	private static void agregar(List<String> lineas, String campo, String valor) {
		if (valor != null && !valor.isBlank()) {
			lineas.add(campo + ": " + valor);
		}
	}

	/** Los tratamientos que se sacan de la tarjeta por no tener practica: lo dicho, tal cual. */
	static List<String> sinReconocer(Tarjeta tarjeta) {
		if (!(tarjeta instanceof TarjetaDeAtencion a)) {
			return List.of();
		}
		return a.tratamientos().stream().filter(t -> t.practicaId() == null).map(TratamientoEnTarjeta::texto)
				.toList();
	}

	private static String etiqueta(List<OpcionDeTarjeta> opciones, Long id) {
		if (id == null) {
			return null;
		}
		return opciones.stream().filter(o -> o.id() == id).map(OpcionDeTarjeta::etiqueta).findFirst().orElse(null);
	}

	private static String texto(String valor) {
		return valor == null ? "" : valor.strip();
	}

	static String dinero(BigDecimal importe) {
		if (importe == null) {
			return "sin decir";
		}
		DecimalFormat formato = new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(ES_AR));
		return "$ " + formato.format(importe);
	}
}
