package com.akine.scheduling.domain.port;

import com.akine.platform.spi.listado.OrdenDeListado;
import com.akine.scheduling.domain.AgendaSede;
import com.akine.scheduling.domain.PoliticaDeAgenda;
import com.akine.scheduling.domain.EntradaDeListaDeEspera;
import com.akine.scheduling.domain.EstadoListaDeEspera;
import com.akine.scheduling.domain.EstadoDeSerie;
import com.akine.scheduling.domain.OcupacionDeTurno;
import com.akine.scheduling.domain.OcurrenciaOmitida;
import com.akine.scheduling.domain.Recepcion;
import com.akine.scheduling.domain.RecepcionEvento;
import com.akine.scheduling.domain.Turno;
import com.akine.scheduling.domain.TurnoEvento;
import com.akine.scheduling.domain.TurnoSerie;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Puertos de persistencia de {@code scheduling}.
 *
 * <p>Viven en {@code domain} y no en {@code infrastructure} porque {@code application} consume
 * puertos, nunca repositorios: es la regla que 01.01 dejo fijada y que ArchUnit verifica.
 *
 * <p><b>Ninguna firma resuelve por id pelado.</b> Todas llevan {@code organizationId} —y la sede
 * donde corresponde— en el {@code WHERE}. Es la leccion que M05 aprendio con las memberships de
 * alcance organizacion: sin el predicado, datos de dos ambitos se mezclan bajo un mismo id y el
 * resultado no falla, inventa.
 */
public final class SchedulingRepositoryPorts {

	private SchedulingRepositoryPorts() {
	}

	public interface AgendaSedeRepositoryPort {

		/**
		 * Lock exclusivo sobre la fila de agenda de la sede.
		 *
		 * <p><b>Se toma ANTES de leer un solo turno.</b> Leer primero y bloquear despues es una
		 * escalada S -&gt; X sobre las mismas filas y produce un deadlock entre dos reservas
		 * concurrentes. Esta escrito en el diseno de 02.04 y vale aca sin cambios.
		 */
		Optional<AgendaSede> lockByScope(long organizationId, long consultorioId);

		/**
		 * Crea la fila si no existe. <b>Sin lanzar nunca.</b>
		 *
		 * <p>Leer y despues insertar tiene dos defectos que solo aparecen con concurrencia real:
		 * las N primeras reservas de una sede leen "no existe" y las N intentan el mismo INSERT
		 * —lo que InnoDB resuelve con un DEADLOCK y no con una violacion limpia—, y envolverlo en
		 * un try/catch no alcanza porque atrapar una excepcion de persistencia no des-marca la
		 * transaccion. Ver la implementacion.
		 */
		void crearSiFalta(long organizationId, long consultorioId);

		/** Lectura SIN lock: si la fila ya existe, el iniciador no la toca. Ver FilaLockPrevia. */
		boolean existeFila(long organizationId, long consultorioId);
	}

	public interface TurnoRepositoryPort {

		Turno save(Turno turno);

		/**
		 * Guarda y <b>vacia la sesion en el acto</b>, para que la respuesta lleve la version nueva.
		 *
		 * <p>Con {@code save} a secas, el {@code @Version} lo incrementa Hibernate al vaciar la
		 * sesion, que ocurre al commitear la transaccion: la vista se arma <b>antes</b> y sale con
		 * la version vieja. La base queda en 1 y el cliente se lleva un 0.
		 *
		 * <p>Se comprobo contra MySQL real y no es cosmetico. Reprogramar un turno devolvia 200 con
		 * la version vieja; reprogramar de nuevo usando <b>la version que la propia API acababa de
		 * devolver</b> daba 409 "el recurso fue modificado por otra operacion" sin que nadie lo
		 * hubiera tocado. En los hechos, un turno se podia mover una sola vez sin recargar, y el
		 * mensaje culpaba a un operador inexistente.
		 */
		Turno saveAndFlush(Turno turno);

		Optional<Turno> findByIdInScope(long organizationId, long consultorioId, long turnoId);

		/**
		 * Turnos por id en cualquier sede de la organizacion, cancelados incluidos. Para seguir la
		 * cadena de traslados ({@code turno_origen_id}) y resolver el turno nuevo de un traslado.
		 */
		List<Turno> findTodosPorId(long organizationId, Collection<Long> turnoIds);

		/**
		 * Los turnos de una sede que empiezan dentro de {@code [desde, hasta)}, del mas temprano
		 * al mas tarde. Es la agenda del dia de la recepcion (M13).
		 *
		 * <p><b>Trae tambien los cancelados.</b> A diferencia de las consultas de solapamiento,
		 * que filtran por {@code deletedAt IS NULL} porque preguntan por ocupacion, esta pregunta
		 * por <b>que paso hoy</b>: alguien puede presentarse al mostrador con un turno que se
		 * cancelo, y esconderlo deja a la recepcionista sin nada que decirle.
		 *
		 * <p>Se filtra por {@code inicio} y no por solapamiento porque la recepcion piensa en
		 * "los turnos de hoy", que son los que empiezan hoy. Un turno que arranco ayer 23:30 y
		 * termina hoy 00:30 pertenece a la agenda de ayer, que es donde su paciente lo busca.
		 */
		List<Turno> findDeLaSedeEnVentana(
				long organizationId, long consultorioId, Instant desde, Instant hasta);

		/**
		 * Los turnos de esas memberships en la sede que EMPIEZAN en {@code [desde, hasta)}, en cualquier
		 * estado y aunque esten cancelados: para el historial de agenda, que pregunta si un cierre de sede
		 * toco a la persona y cuantos turnos suyos cayeron adentro.
		 */
		List<Turno> findDeProfesionalesEnSedeEnVentana(
				long organizationId, long consultorioId, Collection<Long> profesionalMembershipIds,
				Instant desde, Instant hasta);

		/**
		 * Los turnos CANCELADOS de una sede que empiezan en {@code [desde, hasta)}, del mas temprano al mas
		 * tarde: los horarios que se liberaron, venga de donde venga la cancelacion (panel, portal del
		 * paciente, serie o lote). Si el lugar sigue libre lo decide quien llama.
		 */
		List<Turno> findCanceladosDeLaSedeEnVentana(
				long organizationId, long consultorioId, Instant desde, Instant hasta);

		/**
		 * El turno creado con esa clave de idempotencia, si existe.
		 *
		 * <p>El alcance es la ORGANIZACION y no la sede, igual que el unique de V30: una clave
		 * reusada apuntando a otra sede sigue siendo la misma clave, y devolver dos turnos
		 * distintos para ella romperia la promesa de idempotencia en el unico caso en que
		 * importa —el reintento de un cliente confundido—.
		 */
		Optional<Turno> findByIdempotencyKey(long organizationId, String idempotencyKey);

		/**
		 * Turnos vivos de un profesional que se cruzan con {@code [inicio, fin)}.
		 *
		 * <p><b>Se cruzan, no coinciden.</b> Dos ofertas de duraciones distintas producen slots
		 * que no caen en la misma grilla, asi que comparar igualdad de {@code inicio} dejaria
		 * pasar un turno de 09:30 sobre uno de 09:00 a 10:00. Ningun unique de la base puede
		 * expresar esto; lo decide esta consulta, bajo el lock de la sede.
		 */
		List<Turno> findVivosDeProfesionalQueCruzan(
				long organizationId, long profesionalMembershipId, Instant inicio, Instant fin);

		/**
		 * Lo mismo para todas las memberships de una misma persona, en cualquier sede: es el cruce
		 * que impide darle dos turnos a la misma hora en dos sedes (agenda de profesionales §9.2).
		 */
		List<Turno> findVivosDeProfesionalesQueCruzan(
				long organizationId, Collection<Long> profesionalMembershipIds, Instant inicio, Instant fin);

		/** Lo mismo para un espacio. Ver {@link #findVivosDeProfesionalQueCruzan}. */
		List<Turno> findVivosDeEspacioQueCruzan(
				long organizationId, long espacioId, Instant inicio, Instant fin);

		/** Cuantos turnos vivos ocupan ese slot. Es el cupo consumido de una oferta grupal. */
		long contarVivosEnSlot(long organizationId, long ofertaId, Instant inicio);

		/**
		 * El cupo de un slot con profesional: el suyo y no el de la oferta. Dos profesionales que
		 * atienden la misma oferta a la misma hora son dos lugares, aunque la capacidad sea uno.
		 */
		long contarVivosEnSlotDelProfesional(
				long organizationId, long ofertaId, long profesionalMembershipId, Instant inicio);

		/**
		 * Cuantos sobreturnos vivos de la sede se cruzan con {@code [inicio, fin)} (politica de agenda,
		 * V56). Con profesional, los suyos; sin profesional ({@code -1}), los de la oferta.
		 *
		 * @param profesionalMembershipId el profesional, o {@code -1} para contar por oferta
		 * @param turnoExcluidoId         el turno que se esta moviendo, o {@code -1}
		 */
		long contarSobreturnosQueCruzan(
				long organizationId, long consultorioId, long ofertaId, long profesionalMembershipId,
				Instant inicio, Instant fin, long turnoExcluidoId);

		/** Lo que ocupa a esos profesionales o a esos espacios en la ventana, en cualquier sede. */
		List<Turno> findVivosDeRecursosEnVentana(
				long organizationId, Collection<Long> profesionalIds, Collection<Long> espacioIds,
				Instant desde, Instant hasta);

		/** Todos los turnos asociados a esos planes, cancelados incluidos. */
		List<Turno> findDeLosPlanes(long organizationId, Collection<Long> planIds);

		/** Los turnos de una persona en una sede: los mas nuevos primero, o con {@code soloFuturos} el mas cercano. */
		List<Turno> findDeLaPersonaEnSede(
				long organizationId, long consultorioId, long personaId, boolean soloFuturos, Instant ahora,
				int pagina, int tamano);

		long contarDeLaPersonaEnSede(
				long organizationId, long consultorioId, long personaId, boolean soloFuturos, Instant ahora);

		/** Portal del paciente: un turno del centro por id, en cualquier sede. Quien llama compara la persona. */
		Optional<Turno> findByIdEnOrganizacion(long organizationId, long turnoId);

		/** Portal del paciente: sus turnos en todas las sedes con inicio en {@code [desde, hasta)}, cancelados incluidos. */
		List<Turno> findDeLaPersonaEnOrganizacion(long organizationId, long personaId, Instant desde, Instant hasta);

		/** Portal del paciente: sus turnos vivos y futuros reservados con ese origen, en todo el centro. */
		long contarFuturosDeLaPersonaPorOrigen(
				long organizationId, long personaId, com.akine.scheduling.domain.OrigenDeTurno origen, Instant ahora);

		/**
		 * Los turnos vivos de una oferta dentro de una ventana.
		 *
		 * <p>Es lo que el motor de slots usa para descontar el cupo ya vendido. Sin esta lectura la
		 * agenda ofrece huecos que ya tienen turno: no corrompe nada —la reserva revalida bajo el
		 * lock— pero convierte un caso normal en un 409 que el usuario no se merece.
		 */
		List<Turno> findVivosDeLaOfertaEnVentana(
				long organizationId, long ofertaId, Instant desde, Instant hasta);

		/**
		 * Lo mismo que {@link #findVivosDeLaOfertaEnVentana}, proyectado a inicio y recursos: es lo
		 * que lee el motor de slots en cada dia de una busqueda, y no necesita la entidad.
		 */
		List<OcupacionDeTurno> findOcupacionDeLaOfertaEnVentana(
				long organizationId, long ofertaId, Instant desde, Instant hasta);

		/**
		 * Los turnos de una persona en la organizacion, mas nuevos primero (AKINE-03.02).
		 *
		 * <p>Lo consume el Paciente 360 a traves de {@code TurnosEnElResumenDePersona}.
		 *
		 * <p><b>Alcance ORGANIZACION y no sede.</b> La Persona pertenece a la organizacion, y el
		 * mostrador que abre su ficha necesita saber que tiene turno el jueves en la otra sede del
		 * mismo centro. Filtrar por la sede del contexto haria que la misma ficha se viera distinta
		 * segun donde este parado el operador, que es la clase de inconsistencia que produce
		 * sobreturnos.
		 *
		 * <p><b>Incluye los cancelados.</b> Un turno cancelado es informacion de la ficha —"vino
		 * tres veces y cancelo dos"— y esconderlo dejaria al 360 contando una historia incompleta.
		 * Separarlos por estado es trabajo del contribuyente, no de la consulta.
		 */
		List<Turno> findDeLaPersona(long organizationId, long personaId, int limite);

		/**
		 * Los turnos de una serie, del mas temprano al mas tarde por su horario ACTUAL (AKINE E-3).
		 * Todos, vivos o no: el alcance decide cuales se tocan y cuales se informan como omitidos.
		 */
		List<Turno> findDeLaSerie(long organizationId, long serieId);

		/**
		 * Los turnos de un lote de series, en cualquier estado (AKINE E-8). Es lo que la bandeja de
		 * series resume —total, pendientes, proximo—: una consulta para toda la pagina, no una por
		 * serie. Una serie tiene a lo sumo 52 turnos, asi que una pagina trae pocos miles de filas.
		 */
		List<Turno> findDeLasSeries(long organizationId, Collection<Long> serieIds);

		// -----------------------------------------------------------------------------
		// Sondas de impacto de F2 (paquete E-1)
		// -----------------------------------------------------------------------------
		//
		// "Pendiente" es mas estricto que "vivo": ademas de {@code deletedAt IS NULL} exige un
		// estado que todavia comprometa a alguien —RESERVADO o CONFIRMADO— y que el
		// turno no haya terminado ({@code fin > at}). AUSENTE queda afuera aunque conserve
		// {@code deletedAt} nulo: es un hecho consumado, no un compromiso que la baja de un
		// recurso deje huerfano. El turno EN CURSO cuenta: el paciente esta en la sala.

		/** Cuantos turnos pendientes tiene la sede desde {@code at}. */
		long contarPendientesDeLaSede(long organizationId, long consultorioId, Instant at);

		/** Los turnos pendientes de un espacio desde {@code at}, para calcular el pico. */
		List<Turno> findPendientesDelEspacio(long organizationId, long espacioId, Instant at);

		/**
		 * Los turnos pendientes de un profesional desde {@code at}, en cualquier sede de la
		 * organizacion, del mas temprano al mas tarde.
		 */
		List<Turno> findPendientesDelProfesional(
				long organizationId, long profesionalMembershipId, Instant at);

		/**
		 * Los turnos pendientes de un profesional en una sede que EMPIEZAN en
		 * {@code [desde, hasta)}, del mas temprano al mas tarde.
		 */
		List<Turno> findPendientesDelProfesionalEnLaSede(
				long organizationId, long consultorioId, long profesionalMembershipId,
				Instant desde, Instant hasta);

		/**
		 * Los turnos pendientes de TODOS los profesionales de una sede que EMPIEZAN en
		 * {@code [desde, hasta)}, del mas temprano al mas tarde. Lo pide el impacto de una
		 * excepcion de disponibilidad de alcance sede (A-11).
		 */
		List<Turno> findPendientesEnLaSede(
				long organizationId, long consultorioId, Instant desde, Instant hasta);
	}

	/**
	 * Historial de transiciones (RF-M12-008). <b>Solo escribe e itera: no actualiza ni borra.</b>
	 *
	 * <p>La ausencia de {@code delete} y de {@code update} en este contrato no es un olvido: es la
	 * unica garantia real de que el historial sea inmutable. La misma decision que
	 * {@code platform.spi.audit.AuditTrail} tomo para la auditoria.
	 */
	/** La lista de espera de turnos. Sin {@code delete}: la fila queda como historia. */
	public interface ListaDeEsperaRepositoryPort {

		EntradaDeListaDeEspera save(EntradaDeListaDeEspera entrada);

		/** Con flush: la vista que se devuelve lleva la version que deja el cambio. */
		EntradaDeListaDeEspera saveAndFlush(EntradaDeListaDeEspera entrada);

		Optional<EntradaDeListaDeEspera> findByIdInScope(
				long organizationId, long consultorioId, long entradaId);

		List<EntradaDeListaDeEspera> listar(
				long organizationId, long consultorioId, EstadoListaDeEspera estado, Long ofertaId,
				Long personaId, int pagina, int tamano);

		long contar(
				long organizationId, long consultorioId, EstadoListaDeEspera estado, Long ofertaId,
				Long personaId);

		List<EntradaDeListaDeEspera> findActivasDeLaOferta(
				long organizationId, long consultorioId, long ofertaId);

		/** Todas las entradas activas de la sede, para cruzarlas con los horarios que se liberaron. */
		List<EntradaDeListaDeEspera> findActivasDeLaSede(long organizationId, long consultorioId);
	}

	public interface TurnoEventoRepositoryPort {

		TurnoEvento registrar(TurnoEvento evento);

		/** Los eventos de un turno, del mas viejo al mas nuevo. */
		List<TurnoEvento> historial(long organizationId, long turnoId);

		/**
		 * Los eventos de varios turnos (de cualquier sede de la organizacion), del mas viejo al mas
		 * nuevo. Una consulta para todo el lote: el historial que sigue la cadena de traslados.
		 */
		List<TurnoEvento> historialDe(long organizationId, Collection<Long> turnoIds);

		/**
		 * Las reprogramaciones y las reservas de varios turnos en UNA consulta, del mas viejo al mas
		 * nuevo: lo que necesita el indicador "reprogramado" de la agenda (sin N+1).
		 */
		List<TurnoEvento> reprogramacionesYReservas(long organizationId, Collection<Long> turnoIds);
	}

	/** Reglas de serie de turnos (AKINE E-3). Sin {@code delete}: una serie no se borra nunca. */
	public interface TurnoSerieRepositoryPort {

		TurnoSerie save(TurnoSerie serie);

		Optional<TurnoSerie> findByIdInScope(long organizationId, long consultorioId, long serieId);

		Optional<TurnoSerie> findByIdempotencyKey(long organizationId, String idempotencyKey);

		/**
		 * Las series de una sede, mas nuevas primero, para la bandeja (AKINE E-8).
		 *
		 * @param personaId filtro opcional por paciente; {@code null} = todas
		 * @param estado    filtro opcional por estado DERIVADO: una serie es {@code VIGENTE} si le
		 *                  queda un turno RESERVADO o CONFIRMADO, vivo y con {@code inicio > ahora};
		 *                  {@code null} = todas
		 * @param pagina    base cero
		 */
		List<TurnoSerie> listar(
				long organizationId, long consultorioId, Long personaId, EstadoDeSerie estado,
				Instant ahora, int pagina, int tamano);

		/** El total del mismo filtro que {@link #listar}. */
		long contar(long organizationId, long consultorioId, Long personaId, EstadoDeSerie estado, Instant ahora);

		/**
		 * DP-45: la misma pagina con el orden que pide el cliente, por campo del contrato
		 * ({@code creadaEn}, {@code fechaDesde}, {@code fechaHasta}) y con desempate por id. Vacio
		 * es el orden de {@link #listar}: las mas nuevas primero.
		 */
		List<TurnoSerie> listar(
				long organizationId, long consultorioId, Long personaId, EstadoDeSerie estado,
				Instant ahora, Optional<OrdenDeListado> orden, int pagina, int tamano);

		/**
		 * DP-45: todas las series del filtro, sin paginar y en el orden de {@link #listar}. Para
		 * buscar por texto en el paciente, el profesional y la oferta, que viven en otros modulos y
		 * se resuelven en lote: las series de una sede son pocas comparadas con sus turnos.
		 */
		List<TurnoSerie> todas(
				long organizationId, long consultorioId, Long personaId, EstadoDeSerie estado,
				Instant ahora);
	}

	/** Ocurrencias que el alta de una serie no reservo (U-22). Append-only. */
	public interface OcurrenciaOmitidaRepositoryPort {

		OcurrenciaOmitida registrar(OcurrenciaOmitida omitida);

		/** Las omitidas de una serie, de la mas temprana a la mas tarde. */
		List<OcurrenciaOmitida> deLaSerie(long organizationId, long serieId);
	}

	// =================================================================================
	// Recepcion — M13, AKINE E-4 (DP-16)
	// =================================================================================

	/**
	 * El turno bloqueado para registrar una llegada.
	 *
	 * <p>Separado de {@link TurnoRepositoryPort} porque no es una consulta: es el control de
	 * concurrencia del check-in. Ver {@code docs/diseno/AKINE-E-4-recepcion.md} §8.
	 */
	public interface BloqueoDeTurnoPort {

		/** {@code SELECT ... FOR UPDATE} del turno en su sede. Vacio si no existe ahi. */
		Optional<Turno> bloquear(long organizationId, long consultorioId, long turnoId);

		/**
		 * Avanza la version del turno sin tocar ninguna otra columna.
		 *
		 * <p>Para la transaccion que crea una recepcion: escribe solo en la tabla hija, asi que sin
		 * esto el {@code @Version} del turno no veria nada y una cancelacion concurrente podria
		 * dejar un turno CANCELADO con un paciente en espera. Es legitimo por la reciproca de la
		 * regla 3: esa transaccion no ensucia el turno, asi que la version avanza una sola vez.
		 */
		void forzarVersion(Turno turno);
	}

	public interface RecepcionRepositoryPort {

		Recepcion saveAndFlush(Recepcion recepcion);

		/** La recepcion vigente —no ANULADA— del turno. Hay a lo sumo una. */
		Optional<Recepcion> findVigente(long organizationId, long turnoId);

		/** Las recepciones vigentes de un lote de turnos, para la agenda del dia. */
		List<Recepcion> findVigentesDeTurnos(long organizationId, Collection<Long> turnoIds);
	}

	/** Append-only: no hay actualizacion ni borrado. */
	public interface RecepcionEventoRepositoryPort {

		RecepcionEvento registrar(RecepcionEvento evento);

		/** Todas las transiciones de todas las recepciones del turno, de la mas vieja a la mas nueva. */
		List<RecepcionEvento> historial(long organizationId, long turnoId);
	}

	/** La politica de agenda de una sede (V56). Sin fila, la sede no tiene tope. */
	public interface PoliticaDeAgendaRepositoryPort {

		Optional<PoliticaDeAgenda> findDeLaSede(long organizationId, long consultorioId);

		PoliticaDeAgenda guardar(PoliticaDeAgenda politica);
	}
}
