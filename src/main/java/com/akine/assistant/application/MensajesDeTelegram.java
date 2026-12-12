package com.akine.assistant.application;

import com.akine.assistant.application.RespuestaDelAsistente.AccionParaConfirmar;
import com.akine.assistant.application.RespuestaDelAsistente.OpcionDePersona;
import com.akine.assistant.application.RespuestaDelAsistente.Resultado;
import com.akine.assistant.domain.BotDeTelegram;
import com.akine.assistant.domain.TelegramAjustes;
import com.akine.assistant.domain.VinculoDeTelegram;
import com.akine.assistant.domain.exception.AsistenteCupoAgotadoException;
import com.akine.assistant.domain.exception.AccionNoVigenteException;
import com.akine.assistant.domain.exception.AccionesDeshabilitadasException;
import com.akine.assistant.domain.exception.AsistenteDeshabilitadoException;
import com.akine.assistant.domain.exception.AsistenteSinServicioException;
import com.akine.assistant.domain.exception.DictadoDeshabilitadoException;
import com.akine.assistant.domain.exception.DictadoInvalidoException;
import com.akine.assistant.domain.exception.DictadoNoDisponibleException;
import com.akine.assistant.domain.exception.ModeloNoDisponibleException;
import com.akine.assistant.domain.port.ClienteDeTelegram;
import com.akine.assistant.domain.port.ClienteDeTelegram.Boton;
import com.akine.assistant.domain.port.ClienteDeTelegram.Novedad;
import com.akine.assistant.domain.port.VinculosDeTelegram;
import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.assistant.spi.ResultadoDeAccion;
import com.akine.assistant.spi.Tarjeta;
import com.akine.assistant.spi.Tarjeta.TarjetaDeAsistencia;
import com.akine.assistant.spi.Tarjeta.TarjetaDeAtencion;
import com.akine.assistant.spi.Tarjeta.TarjetaDePaciente;
import com.akine.assistant.spi.Tarjeta.TarjetaDePago;
import com.akine.assistant.spi.Tarjeta.TarjetaDeTurno;
import com.akine.assistant.spi.TipoDeAccion;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ConsultorioSnapshot;
import com.akine.organization.spi.ZonaDeSede;
import com.akine.platform.spi.identity.AccountIdentity;
import com.akine.platform.spi.identity.AccountIdentityDirectory;
import com.akine.platform.spi.tenant.MembershipDirectory;
import com.akine.platform.spi.tenant.RequestTenantContext;
import com.akine.platform.spi.tenant.TenantContextHolder;
import com.akine.platform.spi.tenant.TenantMembership;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Lo que llega al bot de un centro (docs/diseno/AKINE-telegram.md §4).
 *
 * <p>Un mensaje de un profesional vinculado entra al asistente <b>igual que desde la pantalla</b>:
 * con su cuenta, en su sede, con sus permisos y con el interruptor de IA del centro. La nota de voz
 * pasa antes por el dictado (Whisper local). <b>Nada se graba sin confirmar</b>, igual que en la
 * pantalla: el bot contesta con lo que entendio, en texto ({@link ResumenParaTelegram}), y los botones
 * "Confirmar" y "Descartar". Solo quien mando el mensaje puede tocarlos; la confirmacion revalida
 * todo por el camino normal de cada modulo y queda auditada. Lo que la tarjeta deja para elegir
 * (varios turnos, varios casos, falta el medio de pago) no se ofrece para confirmar: en Telegram no
 * se edita, se manda el mensaje de nuevo con el dato.
 *
 * <p>Si el asistente no sabe de que paciente se habla, el bot pregunta con botones; el texto se
 * recuerda en memoria unos minutos para reenviarlo con la persona elegida. La propuesta tambien se
 * recuerda en memoria hasta que vence (la tabla guarda solo ids, y confirmar pide la tarjeta). Nada
 * del mensaje se guarda en la base ni va al log.
 *
 * <p><b>Señal de vida.</b> Apenas llega un mensaje el bot contesta «Leyendo tu mensaje…» (o «Escuchando el
 * audio…») y muestra «escribiendo…»; ese mismo mensaje se edita con cada paso real del asistente
 * ({@link PasosDeLaConsulta}) y termina convertido en la respuesta. En el chat queda una pregunta y una
 * respuesta.
 *
 * <p><b>Memoria.</b> Como la pantalla, el asistente recibe las ultimas preguntas de la charla con lo que
 * se respondio ({@link MemoriaDeTelegram}): en memoria, por cuenta y chat, 30 minutos, {@code /nueva}
 * la borra. Los mensajes de progreso no entran.
 *
 * <p>Sin transaccion: las acciones del asistente exigen no tener una activa.
 */
@Service
public class MensajesDeTelegram {

	private static final Logger log = LoggerFactory.getLogger(MensajesDeTelegram.class);

	static final Duration VIDA_DE_LA_ACLARACION = Duration.ofMinutes(15);
	private static final String PREFIJO_PERSONA = "p:";
	private static final String PREFIJO_ACCION = "a:";
	private static final String CONFIRMAR = "c";
	private static final String DESCARTAR = "d";
	/** Cuanto se recuerda una propuesta despues de vencida, para decir que vencio si la tocan. */
	static final Duration RECUERDO_DE_LO_VENCIDO = Duration.ofHours(1);
	static final String PREGUNTA = "\n\n¿Lo cargo? Si algo está mal, descartalo y mandá el mensaje corregido.";
	static final String PREGUNTA_TURNO = "\n\n¿Lo reservo? Si algo está mal, descartalo y mandá el mensaje corregido.";
	private static final String VOLVER_A_MANDAR = " Mandá el mensaje de nuevo con ese dato, o cargalo desde AKINE.";
	static final String SOLO_QUIEN_LO_MANDO = "Solo quien mandó el mensaje puede confirmarlo.";
	static final String NO_VIGENTE = "Esta propuesta ya no está vigente: mandá el mensaje de nuevo.";
	static final String REINTENTAR = "No lo pude procesar ahora. Probá de nuevo en un rato.";

	static final String AYUDA = """
			Mandame un audio o un mensaje contando lo que hiciste, por ejemplo:
			«Juan Strudel: movilidad de hombro y electro, dolor 4 de 10, mejoró el rango».
			Te muestro lo que entendí y, cuando lo confirmás, lo cargo en AKINE con tu cuenta.
			Si hay dudas sobre el paciente, te pregunto.
			Recuerdo tus últimos 5 mensajes durante 30 minutos: podés seguir con «¿y cuánto debe?».
			Para empezar de cero, mandá /nueva.""";
	static final String DE_CERO = "Listo, empezamos de cero: no recuerdo nada de lo anterior.";
	static final String LEYENDO = "⏳ Leyendo tu mensaje…";
	static final String ESCUCHANDO = "🎙️ Escuchando el audio…";
	/** Telegram limita las ediciones por chat: menos de una por segundo y medio no se nota y no se pierde. */
	static final Duration ENTRE_EDICIONES = Duration.ofMillis(1500);
	/** Un acuse que nadie uso (el proceso cayo) se olvida a los 10 minutos. */
	static final Duration VIDA_DEL_ACUSE = Duration.ofMinutes(10);
	static final String SIN_VINCULO = """
			No conozco tu cuenta. En AKINE entrá a «Asistente de datos» → «Telegram», generá un código \
			y mandámelo así: /vincular 123456""";

	private final TelegramAjustes ajustes;
	private final ClienteDeTelegram telegram;
	private final VinculosDeTelegram vinculos;
	private final MembershipDirectory memberships;
	private final TenantContextHolder tenantContext;
	private final AsistenteService asistente;
	private final AccionesDelAsistente acciones;
	private final DictadoService dictado;
	private final AccountIdentityDirectory identidades;
	private final ConsultorioDirectory sedes;
	private final AuditoriaDelAsistente auditoria;
	private final Clock clock = Clock.systemUTC();
	private final SecureRandom azar = new SecureRandom();
	private final Map<String, Aclaracion> aclaraciones = new ConcurrentHashMap<>();
	private final Map<String, Pendiente> pendientes = new ConcurrentHashMap<>();
	private final Map<String, Acuse> acuses = new ConcurrentHashMap<>();
	private final MemoriaDeTelegram memoria = new MemoriaDeTelegram();
	/** El mensaje «Leyendo…» del mensaje que se esta atendiendo en este hilo, o ninguno. */
	private final ThreadLocal<Provisorio> provisorio = new ThreadLocal<>();

	@SuppressWarnings("java:S107")
	public MensajesDeTelegram(TelegramAjustes ajustes, ClienteDeTelegram telegram, VinculosDeTelegram vinculos,
			MembershipDirectory memberships, TenantContextHolder tenantContext, AsistenteService asistente,
			AccionesDelAsistente acciones, DictadoService dictado, AccountIdentityDirectory identidades,
			ConsultorioDirectory sedes, AuditoriaDelAsistente auditoria) {
		this.ajustes = ajustes;
		this.telegram = telegram;
		this.vinculos = vinculos;
		this.memberships = memberships;
		this.tenantContext = tenantContext;
		this.asistente = asistente;
		this.acciones = acciones;
		this.dictado = dictado;
		this.identidades = identidades;
		this.sedes = sedes;
		this.auditoria = auditoria;
	}

	/**
	 * Contesta «Leyendo tu mensaje…» a un mensaje que el asistente va a atender, antes de atender a
	 * ninguno: el sondeo lo llama para toda la tanda, asi el segundo mensaje no espera callado a que
	 * termine el primero. {@link #procesar} edita ese mismo mensaje con el progreso y la respuesta.
	 * Un fallo aca no impide procesar el mensaje: solo se pierde la senal.
	 */
	public void acusar(BotDeTelegram bot, Novedad novedad) {
		if (novedad.esBoton() || novedad.mensajeId() == null) {
			return;
		}
		String texto = novedad.texto() == null ? "" : novedad.texto().strip();
		if (comando(texto, bot.usuario()) != null || (texto.isEmpty() && novedad.vozFileId() == null)
				|| vinculos.delUsuario(bot.organizationId(), novedad.usuarioId()).isEmpty()) {
			return;
		}
		try {
			Long id = telegram.enviar(bot.token(), novedad.chatId(), novedad.mensajeId(),
					novedad.vozFileId() != null ? ESCUCHANDO : LEYENDO, List.of());
			telegram.escribiendo(bot.token(), novedad.chatId());
			if (id != null) {
				acuses.put(claveDeAcuse(bot, novedad), new Acuse(id, Instant.now(clock)));
			}
		}
		catch (ClienteDeTelegram.FalloDeTelegram e) {
			// Sin acuse, la respuesta llega igual como mensaje nuevo.
		}
	}

	/**
	 * Procesa un update y contesta en el mismo chat. <b>Nunca propaga</b> un rechazo de negocio: lo
	 * contesta. Solo propaga un fallo al hablar con Telegram, para que el sondeo no avance el offset
	 * de un mensaje que no pudo contestar.
	 */
	public void procesar(BotDeTelegram bot, Novedad novedad) {
		purgarAclaraciones();
		if (novedad.esBoton()) {
			procesarBoton(bot, novedad);
			return;
		}
		String texto = novedad.texto() == null ? "" : novedad.texto().strip();
		String comando = comando(texto, bot.usuario());
		if (comando != null) {
			procesarComando(bot, novedad, comando, argumento(texto));
			return;
		}
		if (texto.isEmpty() && novedad.vozFileId() == null) {
			return;
		}
		Optional<VinculoDeTelegram> vinculo = vinculos.delUsuario(bot.organizationId(), novedad.usuarioId());
		if (vinculo.isEmpty()) {
			// En un grupo no se contesta a quien no esta vinculado: el bot no tiene que hablar en cada
			// mensaje del grupo. En privado, si: es la unica forma de que la persona sepa que hacer.
			if (esPrivado(novedad)) {
				responder(bot, novedad, SIN_VINCULO, List.of());
			}
			return;
		}
		atender(bot, novedad, vinculo.get(), texto, null);
	}

	// =================================================================================
	// Comandos
	// =================================================================================

	private void procesarComando(BotDeTelegram bot, Novedad novedad, String comando, String argumento) {
		switch (comando) {
			case "start", "vincular" -> {
				if (argumento.isEmpty()) {
					responder(bot, novedad, "start".equals(comando) ? AYUDA + "\n\n" + SIN_VINCULO : SIN_VINCULO,
							List.of());
					return;
				}
				vincular(bot, novedad, argumento);
			}
			case "ayuda", "help" -> responder(bot, novedad, AYUDA, List.of());
			case "nueva" -> {
				vinculos.delUsuario(bot.organizationId(), novedad.usuarioId())
						.ifPresent(v -> memoria.olvidar(v.organizationId(), v.cuentaId(), novedad.chatId()));
				responder(bot, novedad, DE_CERO, List.of());
			}
			default -> { /* Comandos de otros bots del grupo: no son para este. */ }
		}
	}

	private void vincular(BotDeTelegram bot, Novedad novedad, String codigo) {
		String limpio = codigo.replaceAll("\\s", "");
		Instant ahora = Instant.now(clock);
		Optional<VinculoDeTelegram> vinculado = limpio.matches("\\d{6}")
				? vinculos.usarCodigo(bot.organizationId(), limpio, novedad.usuarioId(),
						recortar(novedad.nombreUsuario(), 120), ahora)
				: Optional.empty();
		if (vinculado.isEmpty()) {
			responder(bot, novedad, "Ese código no existe o venció (dura 15 minutos). Generá otro en AKINE.",
					List.of());
			return;
		}
		VinculoDeTelegram v = vinculado.get();
		auditoria.registrarAccion("TELEGRAM_VINCULADO", v.organizationId(), v.consultorioId(), v.cuentaId(),
				Map.of("telegramUsuarioId", String.valueOf(novedad.usuarioId())));
		String nombre = Optional.ofNullable(identidades.identidadesDe(List.of(v.cuentaId())).get(v.cuentaId()))
				.map(AccountIdentity::nombreCompleto).filter(n -> !n.isBlank()).orElse("tu cuenta");
		String sede = sedes.find(v.organizationId(), v.consultorioId()).map(ConsultorioSnapshot::name).orElse("tu sede");
		responder(bot, novedad, "Listo, " + nombre + ". Lo que me mandes se carga con tu cuenta en " + sede
				+ ".\n\n" + AYUDA, List.of());
	}

	// =================================================================================
	// Mensajes y botones
	// =================================================================================

	private void procesarBoton(BotDeTelegram bot, Novedad novedad) {
		String datos = novedad.callbackDatos() == null ? "" : novedad.callbackDatos();
		if (datos.startsWith(PREFIJO_ACCION)) {
			procesarBotonDeAccion(bot, novedad, datos.substring(PREFIJO_ACCION.length()));
			return;
		}
		telegram.contestarBoton(bot.token(), novedad.callbackId());
		if (!datos.startsWith(PREFIJO_PERSONA)) {
			return;
		}
		String[] partes = datos.substring(PREFIJO_PERSONA.length()).split(":");
		Aclaracion aclaracion = partes.length == 2 ? aclaraciones.get(partes[0]) : null;
		Optional<VinculoDeTelegram> vinculo = vinculos.delUsuario(bot.organizationId(), novedad.usuarioId());
		// Solo quien mando el mensaje elige: otro del grupo no puede cargar a nombre de el.
		if (aclaracion == null || vinculo.isEmpty() || aclaracion.cuentaId() != vinculo.get().cuentaId()
				|| aclaracion.organizationId() != bot.organizationId()) {
			responder(bot, novedad, "Esa pregunta ya no está vigente: mandá el mensaje de nuevo.", List.of());
			return;
		}
		long personaId;
		try {
			personaId = Long.parseLong(partes[1]);
		}
		catch (NumberFormatException e) {
			return;
		}
		aclaraciones.remove(partes[0]);
		atender(bot, novedad, vinculo.get(), aclaracion.texto(), personaId);
	}

	private void atender(BotDeTelegram bot, Novedad novedad, VinculoDeTelegram vinculo, String texto, Long personaId) {
		Provisorio progreso = provisorioPara(bot, novedad);
		provisorio.set(progreso);
		try {
			enContexto(bot, novedad, vinculo, actor -> {
				String pregunta = novedad.vozFileId() != null && personaId == null
						? transcribir(bot, novedad, actor)
						: texto;
				if (pregunta == null || pregunta.isBlank()) {
					responder(bot, novedad, "No entendí el audio. Probá de nuevo o escribilo.", List.of());
					return;
				}
				List<TurnoPrevio> historial = memoria.de(vinculo.organizationId(), vinculo.cuentaId(), novedad.chatId(),
						Instant.now(clock));
				RespuestaDelAsistente respuesta = asistente.consultar(actor, vinculo.consultorioId(),
						recortar(pregunta, 600), historial, personaId, AgenteDelAsistente.RUTA_TELEGRAM,
						paso -> avanzar(bot, progreso, paso));
				memoria.recordar(vinculo.organizationId(), vinculo.cuentaId(), novedad.chatId(), pregunta, respuesta,
						Instant.now(clock));
				contestar(bot, novedad, actor, pregunta, respuesta);
			});
		}
		finally {
			provisorio.remove();
		}
	}

	/**
	 * El mensaje de progreso de este mensaje: el acuse que dejo el sondeo o, si no hay (un boton de
	 * aclaracion, un acuse que fallo), uno nuevo ahora.
	 */
	private Provisorio provisorioPara(BotDeTelegram bot, Novedad novedad) {
		Acuse acuse = novedad.esBoton() ? null : acuses.remove(claveDeAcuse(bot, novedad));
		if (acuse != null) {
			return new Provisorio(novedad.chatId(), acuse.mensajeId(), novedad.vozFileId() != null ? ESCUCHANDO : LEYENDO);
		}
		try {
			String texto = novedad.vozFileId() != null && !novedad.esBoton() ? ESCUCHANDO : LEYENDO;
			Long id = telegram.enviar(bot.token(), novedad.chatId(), novedad.esBoton() ? null : novedad.mensajeId(),
					texto, List.of());
			telegram.escribiendo(bot.token(), novedad.chatId());
			return id == null ? null : new Provisorio(novedad.chatId(), id, texto);
		}
		catch (ClienteDeTelegram.FalloDeTelegram e) {
			if (e.tokenRechazado()) {
				throw e;
			}
			return null;
		}
	}

	/**
	 * Un paso real del asistente ("Buscando a Juan Strudel entre las personas de la sede") en el mensaje
	 * de progreso. Se saltean los que llegan antes de {@link #ENTRE_EDICIONES}: el que importa es el
	 * siguiente, y la respuesta final siempre llega.
	 */
	private void avanzar(BotDeTelegram bot, Provisorio p, String paso) {
		if (p == null || paso == null || paso.isBlank()) {
			return;
		}
		String texto = "⏳ " + paso.strip() + "…";
		Instant ahora = Instant.now(clock);
		if (texto.equals(p.texto) || (p.editado != null && ahora.isBefore(p.editado.plus(ENTRE_EDICIONES)))) {
			return;
		}
		try {
			telegram.editar(bot.token(), p.chatId, p.mensajeId, texto, List.of());
			telegram.escribiendo(bot.token(), p.chatId);
			p.texto = texto;
			p.editado = ahora;
		}
		catch (ClienteDeTelegram.FalloDeTelegram e) {
			// Solo progreso: la respuesta final se manda igual.
		}
	}

	/**
	 * Corre {@code trabajo} con la cuenta vinculada en su sede, como un request: resuelve la membership,
	 * publica el contexto de tenant en el hilo y contesta cada rechazo de negocio en el chat.
	 */
	private void enContexto(BotDeTelegram bot, Novedad novedad, VinculoDeTelegram vinculo,
			Consumer<ActorDelAsistente> trabajo) {
		Instant ahora = Instant.now(clock);
		Optional<TenantMembership> membership = memberships.resolveMembership(
				vinculo.cuentaId(), vinculo.organizationId(), vinculo.consultorioId(), ahora);
		if (membership.isEmpty() || !membership.get().operationalStatus().allowsContextUsage()) {
			responder(bot, novedad, "Tu cuenta ya no tiene acceso a la sede vinculada. Volvé a vincularte desde AKINE.",
					List.of());
			return;
		}
		if (!membership.get().operationalStatus().allowsBusinessMutations()) {
			responder(bot, novedad, "La suscripción del centro está suspendida: no puedo cargar nada.", List.of());
			return;
		}
		ActorDelAsistente actor = new ActorDelAsistente(vinculo.cuentaId(), false, vinculo.organizationId(),
				vinculo.consultorioId(), membership.get().roleCode());
		// Los servicios de los modulos leen el contexto de tenant del hilo, como en un request.
		tenantContext.set(new RequestTenantContext(vinculo.cuentaId(), vinculo.organizationId(),
				vinculo.consultorioId(), membership.get().roleCode(), membership.get().operationalStatus()));
		try {
			trabajo.accept(actor);
		}
		catch (AsistenteDeshabilitadoException e) {
			responder(bot, novedad, "El asistente está apagado en este centro.", List.of());
		}
		catch (AsistenteCupoAgotadoException | AsistenteSinServicioException e) {
			// Cupo agotado o sin servicio: el mismo mensaje que el asistente en pantalla; reintentar no sirve.
			responder(bot, novedad, e.getMessage(), List.of());
		}
		catch (DictadoNoDisponibleException e) {
			responder(bot, novedad, e.sinServicio() != null ? e.getMessage() : REINTENTAR, List.of());
		}
		catch (ModeloNoDisponibleException e) {
			responder(bot, novedad, REINTENTAR, List.of());
		}
		catch (DictadoDeshabilitadoException e) {
			responder(bot, novedad, "El dictado por voz está apagado en este centro: mandalo escrito.", List.of());
		}
		catch (DictadoInvalidoException e) {
			responder(bot, novedad, e.getMessage(), List.of());
		}
		catch (AccessDeniedException e) {
			responder(bot, novedad, AccionesDelAsistente.SIN_PERMISO, List.of());
		}
		catch (ClienteDeTelegram.FalloDeTelegram e) {
			throw e;
		}
		catch (RuntimeException e) {
			log.warn("Telegram: el mensaje no se pudo procesar: org={} causa={}", vinculo.organizationId(),
					e.getClass().getSimpleName(), e);
			responder(bot, novedad, "Algo falló y no cargué nada. Probá de nuevo o cargalo desde AKINE.", List.of());
		}
		finally {
			tenantContext.clear();
		}
	}

	private String transcribir(BotDeTelegram bot, Novedad novedad, ActorDelAsistente actor) {
		if (novedad.vozBytes() != null && novedad.vozBytes() > ajustes.maxBytesAudio()) {
			throw new DictadoInvalidoException("El audio es muy largo: mandalo en partes.");
		}
		byte[] audio = telegram.descargar(bot.token(), novedad.vozFileId(), ajustes.maxBytesAudio());
		String mime = novedad.vozMime() == null ? "audio/ogg" : novedad.vozMime();
		return dictado.transcribir(actor, actor.consultorioId(), audio, mime);
	}

	private void contestar(BotDeTelegram bot, Novedad novedad, ActorDelAsistente actor, String pregunta,
			RespuestaDelAsistente respuesta) {
		if (respuesta.resultado() == Resultado.PROPUESTA && respuesta.accion() != null) {
			proponer(bot, novedad, actor, respuesta.accion());
			return;
		}
		if (respuesta.resultado() == Resultado.ACLARACION && !respuesta.opciones().isEmpty()) {
			String clave = claveNueva();
			aclaraciones.put(clave, new Aclaracion(actor.organizationId(), actor.accountId(), pregunta,
					Instant.now(clock)));
			List<Boton> botones = new ArrayList<>();
			for (OpcionDePersona opcion : respuesta.opciones()) {
				botones.add(new Boton(recortar(opcion.etiqueta(), 60),
						PREFIJO_PERSONA + clave + ":" + opcion.personaId()));
			}
			responder(bot, novedad, respuesta.texto(), botones);
			return;
		}
		StringBuilder texto = new StringBuilder(respuesta.texto() == null ? "" : respuesta.texto());
		respuesta.advertencias().forEach(a -> texto.append("\n⚠️ ").append(a));
		responder(bot, novedad, texto.toString(), List.of());
	}

	/**
	 * Muestra lo propuesto con "Confirmar" y "Descartar", si no hay nada que decidir. Los tratamientos
	 * sin practica reconocida se sacan de la tarjeta: lo dicho no se pierde, esta en la nota, que es la
	 * frase entera, y el resumen los nombra.
	 */
	private void proponer(BotDeTelegram bot, Novedad novedad, ActorDelAsistente actor, AccionParaConfirmar accion) {
		if (!accion.bloqueos().isEmpty()) {
			responder(bot, novedad, "No lo puedo cargar: " + String.join(" ", accion.bloqueos()), List.of());
			return;
		}
		String pendiente = eleccionPendiente(accion.tarjeta());
		if (pendiente != null) {
			responder(bot, novedad, pendiente, List.of());
			return;
		}
		Tarjeta tarjeta = sinTratamientosSueltos(accion.tarjeta());
		ZoneId zona = ZonaDeSede.de(sedes, actor.organizationId(), actor.consultorioId());
		String cuerpo = ResumenParaTelegram.de(accion, tarjeta, ResumenParaTelegram.sinReconocer(accion.tarjeta()),
				zona);
		String clave = claveNueva();
		Instant venceEn = accion.venceEn() == null ? Instant.now(clock).plus(VIDA_DE_LA_ACLARACION) : accion.venceEn();
		pendientes.put(clave, new Pendiente(actor.organizationId(), actor.accountId(), actor.consultorioId(),
				accion.id(), tarjeta, cuerpo, venceEn));
		responder(bot, novedad, cuerpo + (tarjeta.esDe(TipoDeAccion.TURNO) ? PREGUNTA_TURNO : PREGUNTA),
				botonesDeAccion(clave));
	}

	static List<Boton> botonesDeAccion(String clave) {
		return List.of(new Boton("✅ Confirmar", PREFIJO_ACCION + clave + ":" + CONFIRMAR, 0),
				new Boton("✖️ Descartar", PREFIJO_ACCION + clave + ":" + DESCARTAR, 0));
	}

	/**
	 * "Confirmar" o "Descartar" debajo de una propuesta. Solo quien mando el mensaje, con la misma
	 * cuenta en la misma sede. La propuesta se saca de la memoria antes de confirmar: dos toques
	 * seguidos no confirman dos veces (y la tabla, ademas, toma la propuesta una sola vez).
	 */
	private void procesarBotonDeAccion(BotDeTelegram bot, Novedad novedad, String datos) {
		String[] partes = datos.split(":");
		Pendiente pendiente = partes.length == 2 ? pendientes.get(partes[0]) : null;
		if (pendiente == null || pendiente.organizationId() != bot.organizationId()) {
			telegram.contestarBoton(bot.token(), novedad.callbackId(), NO_VIGENTE);
			return;
		}
		Optional<VinculoDeTelegram> vinculo = vinculos.delUsuario(bot.organizationId(), novedad.usuarioId());
		if (vinculo.isEmpty() || vinculo.get().cuentaId() != pendiente.cuentaId()) {
			// Otro del grupo: se le avisa solo a el, y la propuesta sigue esperando a quien la mando.
			telegram.contestarBoton(bot.token(), novedad.callbackId(), SOLO_QUIEN_LO_MANDO);
			return;
		}
		if (vinculo.get().consultorioId() != pendiente.consultorioId()) {
			pendientes.remove(partes[0], pendiente);
			telegram.contestarBoton(bot.token(), novedad.callbackId(), NO_VIGENTE);
			editar(bot, novedad, pendiente.cuerpo() + "\n\nTe vinculaste a otra sede: no cargué nada.", List.of());
			return;
		}
		if (!pendientes.remove(partes[0], pendiente)) {
			// Otro toque ya la esta procesando.
			telegram.contestarBoton(bot.token(), novedad.callbackId());
			return;
		}
		telegram.contestarBoton(bot.token(), novedad.callbackId());
		if (!pendiente.venceEn().isAfter(Instant.now(clock))) {
			editar(bot, novedad, pendiente.cuerpo() + "\n\n⌛ Venció sin confirmar: no cargué nada. Mandalo de nuevo.",
					List.of());
			return;
		}
		String clave = partes[0];
		enContexto(bot, novedad, vinculo.get(), actor -> {
			if (DESCARTAR.equals(partes[1])) {
				acciones.descartar(actor, pendiente.consultorioId(), pendiente.accionId());
				editar(bot, novedad, pendiente.cuerpo() + "\n\n✖️ Descartado: no cargué nada.", List.of());
			}
			else if (CONFIRMAR.equals(partes[1])) {
				confirmar(bot, novedad, actor, clave, pendiente);
			}
		});
	}

	private void confirmar(BotDeTelegram bot, Novedad novedad, ActorDelAsistente actor, String clave,
			Pendiente pendiente) {
		ResultadoDeAccion resultado;
		try {
			resultado = acciones.confirmar(actor, pendiente.consultorioId(), pendiente.accionId(), pendiente.tarjeta());
		}
		catch (AccionesDeshabilitadasException e) {
			editar(bot, novedad, pendiente.cuerpo()
					+ "\n\nLas acciones del asistente están apagadas en este centro: no cargué nada.", List.of());
			return;
		}
		catch (AccionNoVigenteException e) {
			editar(bot, novedad, pendiente.cuerpo() + "\n\n⌛ Ya no estaba vigente: no cargué nada. Mandalo de nuevo.",
					List.of());
			return;
		}
		catch (AccessDeniedException e) {
			editar(bot, novedad, pendiente.cuerpo() + "\n\n" + AccionesDelAsistente.SIN_PERMISO, List.of());
			return;
		}
		catch (ClienteDeTelegram.FalloDeTelegram e) {
			throw e;
		}
		catch (RuntimeException e) {
			// La propuesta se solto (AccionesDelAsistente.confirmar) y cada accion es idempotente por su
			// cuenta: se puede volver a tocar "Confirmar".
			log.warn("Telegram: la confirmacion fallo: org={} causa={}", actor.organizationId(),
					e.getClass().getSimpleName(), e);
			pendientes.put(clave, pendiente);
			editar(bot, novedad, pendiente.cuerpo()
					+ "\n\n❌ Algo falló al cargarlo. Tocá Confirmar de nuevo o cargalo desde AKINE.",
					botonesDeAccion(clave));
			return;
		}
		if (!resultado.fueConfirmada()) {
			// El modulo la rechazo (la caja cerrada, una deuda que ya se pago): la propuesta vuelve a estar
			// propuesta, y si la persona lo resuelve puede volver a confirmar.
			pendientes.put(clave, pendiente);
			editar(bot, novedad, pendiente.cuerpo() + "\n\n❌ No lo cargué: " + resultado.texto()
					+ "\nSi lo resolviste, tocá Confirmar de nuevo; si no, descartalo.", botonesDeAccion(clave));
			return;
		}
		StringBuilder texto = new StringBuilder(pendiente.cuerpo()).append("\n\n✅ ").append(resultado.texto());
		resultado.detalles().forEach(d -> texto.append("\n• ").append(d));
		if (resultado.enlace() != null && !ajustes.urlApp().isEmpty()) {
			texto.append("\n").append(ajustes.urlApp()).append(resultado.enlace());
		}
		editar(bot, novedad, texto.toString(), List.of());
	}

	/**
	 * Cambia el mensaje de la propuesta. Si Telegram no deja editarlo (se borro), lo dice en uno nuevo:
	 * la persona tiene que saber si se cargo.
	 */
	private void editar(BotDeTelegram bot, Novedad novedad, String texto, List<Boton> botones) {
		String cuerpo = recortar(texto, 4000);
		if (novedad.mensajeId() != null) {
			try {
				telegram.editar(bot.token(), novedad.chatId(), novedad.mensajeId(), cuerpo, botones);
				return;
			}
			catch (ClienteDeTelegram.FalloDeTelegram e) {
				if (e.tokenRechazado()) {
					throw e;
				}
			}
		}
		telegram.enviar(bot.token(), novedad.chatId(), null, cuerpo, botones);
	}

	/**
	 * Lo que la tarjeta deja para elegir a mano, con lo que hay que hacer, o {@code null} si se puede
	 * confirmar como esta. El del turno trae su propia instruccion (maqueta del 10/12/2026).
	 */
	static String eleccionPendiente(Tarjeta tarjeta) {
		if (tarjeta instanceof TarjetaDeTurno turno) {
			return ResumenParaTelegram.eleccionDeTurno(turno);
		}
		String falta = faltaElegir(tarjeta);
		return falta == null ? null : falta + VOLVER_A_MANDAR;
	}

	private static String faltaElegir(Tarjeta tarjeta) {
		if (tarjeta instanceof TarjetaDeAtencion atencion) {
			if (atencion.turnoId() == null && atencion.ofertaId() == null) {
				return atencion.turnos().isEmpty()
						? "No sé qué servicio le diste a " + atencion.nombre() + ": tenés varios habilitados."
						: atencion.nombre() + " tiene más de un turno hoy con vos: decime la hora.";
			}
			if (atencion.casoId() == null && !atencion.casos().isEmpty()) {
				return atencion.nombre() + " tiene más de un caso clínico abierto: decime cuál.";
			}
		}
		if (tarjeta instanceof TarjetaDeAsistencia asistencia) {
			if (asistencia.claseId() == null) {
				return "Hay más de una clase hoy: decime cuál.";
			}
			boolean algunaMarcada = asistencia.clases().stream()
					.filter(c -> c.claseId() == asistencia.claseId())
					.flatMap(c -> c.items().stream())
					.anyMatch(i -> i.resultado() != null);
			if (!algunaMarcada) {
				return "No entendí quién vino y quién faltó.";
			}
		}
		if (tarjeta instanceof TarjetaDePago pago) {
			if (pago.total() == null || pago.total().signum() <= 0) {
				return "No entendí el monto del pago a " + pago.nombre() + ".";
			}
			if (pago.medio() == null) {
				return "No me dijiste el medio de pago (efectivo, transferencia, débito o crédito).";
			}
			if ("EFECTIVO".equals(pago.medio()) && !pago.cajaAbierta()) {
				return "La caja de la sede está cerrada: abrila en AKINE para cobrar en efectivo.";
			}
		}
		if (tarjeta instanceof TarjetaDePaciente paciente) {
			if (paciente.personaId() == null && (vacio(paciente.datos().nombre()) || vacio(paciente.datos().apellido()))) {
				return "Para el alta necesito el nombre y el apellido.";
			}
			if (paciente.personaId() != null && vacio(paciente.datos().telefono()) && vacio(paciente.datos().email())
					&& vacio(paciente.datos().documento()) && paciente.datos().fechaNacimiento() == null) {
				return "No entendí qué dato cambiar.";
			}
			if (!paciente.posiblesDuplicados().isEmpty() && !paciente.confirmaPosibleDuplicado()) {
				return "Puede que esa persona ya exista en el padrón: revisalo en AKINE.";
			}
		}
		return null;
	}

	/** Saca los tratamientos sin practica reconocida: con ellos la atencion no se puede cerrar. */
	static Tarjeta sinTratamientosSueltos(Tarjeta tarjeta) {
		if (!(tarjeta instanceof TarjetaDeAtencion a)
				|| a.tratamientos().stream().allMatch(t -> t.practicaId() != null)) {
			return tarjeta;
		}
		return new TarjetaDeAtencion(a.personaId(), a.nombre(), a.turnoId(), a.turnos(), a.ofertaId(), a.ofertas(),
				a.casoId(), a.casos(), a.tratamientos().stream().filter(t -> t.practicaId() != null).toList(),
				a.nota(), a.cerrar(), a.tratamientosPrevios());
	}

	// =================================================================================
	// Apoyo
	// =================================================================================

	/**
	 * La respuesta. Si hay un mensaje de progreso, se convierte en ella (una sola vez); si no, o si
	 * Telegram no deja editarlo, va como mensaje nuevo.
	 */
	private void responder(BotDeTelegram bot, Novedad novedad, String texto, List<Boton> botones) {
		String cuerpo = texto == null || texto.isBlank() ? "…" : recortar(texto, 4000);
		Provisorio p = provisorio.get();
		if (p != null && p.chatId == novedad.chatId()) {
			provisorio.remove();
			try {
				telegram.editar(bot.token(), p.chatId, p.mensajeId, cuerpo, botones);
				return;
			}
			catch (ClienteDeTelegram.FalloDeTelegram e) {
				if (e.tokenRechazado()) {
					throw e;
				}
			}
		}
		telegram.enviar(bot.token(), novedad.chatId(), novedad.esBoton() ? null : novedad.mensajeId(), cuerpo, botones);
	}

	private static String claveDeAcuse(BotDeTelegram bot, Novedad novedad) {
		return bot.organizationId() + ":" + novedad.chatId() + ":" + novedad.mensajeId();
	}

	/** {@code /comando} o {@code /comando@bot}; {@code null} si no es un comando para este bot. */
	static String comando(String texto, String botUsuario) {
		if (!texto.startsWith("/")) {
			return null;
		}
		String primera = texto.split("\\s+", 2)[0].substring(1);
		int arroba = primera.indexOf('@');
		if (arroba >= 0) {
			if (botUsuario == null || !primera.substring(arroba + 1).equalsIgnoreCase(botUsuario)) {
				return "";
			}
			primera = primera.substring(0, arroba);
		}
		return primera.toLowerCase(Locale.ROOT);
	}

	private static String argumento(String texto) {
		String[] partes = texto.split("\\s+", 2);
		return partes.length < 2 ? "" : partes[1].strip();
	}

	private static boolean esPrivado(Novedad novedad) {
		return novedad.chatId() == novedad.usuarioId();
	}

	private static String recortar(String texto, int maximo) {
		if (texto == null) {
			return null;
		}
		return texto.length() <= maximo ? texto : texto.substring(0, maximo);
	}

	private void purgarAclaraciones() {
		Instant ahora = Instant.now(clock);
		Instant limite = ahora.minus(VIDA_DE_LA_ACLARACION);
		aclaraciones.values().removeIf(a -> a.creada().isBefore(limite));
		Instant olvido = ahora.minus(RECUERDO_DE_LO_VENCIDO);
		pendientes.values().removeIf(p -> p.venceEn().isBefore(olvido));
		Instant acuseViejo = ahora.minus(VIDA_DEL_ACUSE);
		acuses.values().removeIf(a -> a.creado().isBefore(acuseViejo));
		memoria.purgar(ahora);
	}

	private String claveNueva() {
		byte[] bytes = new byte[4];
		azar.nextBytes(bytes);
		return HexFormat.of().formatHex(bytes);
	}

	private static boolean vacio(String valor) {
		return valor == null || valor.isBlank();
	}

	private record Aclaracion(long organizationId, long cuentaId, String texto, Instant creada) {
	}

	/** El «Leyendo tu mensaje…» que el sondeo mando antes de atender. */
	private record Acuse(long mensajeId, Instant creado) {
	}

	/** El mensaje de progreso del mensaje que se esta atendiendo. */
	private static final class Provisorio {
		private final long chatId;
		private final long mensajeId;
		private String texto;
		private Instant editado;

		Provisorio(long chatId, long mensajeId, String texto) {
			this.chatId = chatId;
			this.mensajeId = mensajeId;
			this.texto = texto;
		}
	}

	/** Una propuesta mostrada con sus botones: lo que hace falta para confirmarla sin volver a la base. */
	private record Pendiente(long organizationId, long cuentaId, long consultorioId, long accionId, Tarjeta tarjeta,
			String cuerpo, Instant venceEn) {
	}
}
