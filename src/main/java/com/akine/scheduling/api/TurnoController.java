package com.akine.scheduling.api;

import com.akine.scheduling.api.dto.AgendaDelDiaResponse;
import com.akine.scheduling.api.dto.AsociarContextoDeTurnoRequest;
import com.akine.scheduling.api.dto.TurnosDePersonaResponse;
import com.akine.scheduling.api.dto.CancelarTurnoRequest;
import com.akine.scheduling.api.dto.EventoDeTurnoResponse;
import com.akine.scheduling.api.dto.RegistrarAusenciaRequest;
import com.akine.scheduling.api.dto.ReprogramarTurnoRequest;
import com.akine.scheduling.api.dto.ReservarTurnoRequest;
import com.akine.scheduling.api.dto.TurnoDelDiaResponse;
import com.akine.scheduling.api.dto.TurnoResponse;
import com.akine.scheduling.api.dto.TurnosDeSedeResponse;
import com.akine.scheduling.api.dto.ActualizarObservacionesDeTurnoRequest;
import com.akine.scheduling.api.dto.CambiarPracticaDeTurnoRequest;
import com.akine.scheduling.api.dto.CancelacionEnLoteResponse;
import com.akine.scheduling.api.dto.CancelarTurnosEnLoteRequest;
import com.akine.scheduling.api.dto.TrasladarTurnoRequest;
import com.akine.scheduling.api.dto.TrasladoDeTurnoResponse;
import com.akine.scheduling.application.CambioDePracticaDelTurnoService;
import com.akine.scheduling.application.CancelacionEnLoteService;
import com.akine.scheduling.application.CicloDeRecepcionService;
import com.akine.scheduling.application.NombresDeAgenda;
import com.akine.scheduling.application.CicloDeTurnoService;
import com.akine.scheduling.application.FiltroDeTurnos;
import com.akine.scheduling.application.TrasladoCommand;
import com.akine.scheduling.application.TrasladoDeTurnoService;
import com.akine.scheduling.application.ReprogramacionCommand;
import com.akine.scheduling.application.RecepcionService;
import com.akine.scheduling.application.ReservaCommand;
import com.akine.scheduling.application.TurnoService;
import com.akine.scheduling.application.TurnoView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;

/**
 * Reserva y confirmacion de turnos (M12).
 *
 * <p>La ruta cuelga de la SEDE y no de la oferta, a diferencia de la agenda: un turno pertenece a
 * la sede y su oferta es un dato suyo, mientras que un slot solo existe en relacion a una oferta.
 * Colgar el turno de la oferta obligaria a conocerla para leer un turno que ya existe.
 */
@RestController
@RequestMapping(
		path = "/api/v1/consultorios/{consultorioId}/turnos",
		produces = {MediaType.APPLICATION_JSON_VALUE, "application/problem+json"})
@Tag(name = "Turnos", description = "Reserva de slots con revalidacion atomica e idempotencia (M12)")
public class TurnoController {

	private final TurnoService turnoService;
	private final CicloDeTurnoService cicloService;
	private final RecepcionService recepcionService;
	private final CicloDeRecepcionService cicloDeRecepcion;
	private final TrasladoDeTurnoService trasladoService;
	private final CancelacionEnLoteService cancelacionEnLote;
	private final CambioDePracticaDelTurnoService cambioDePractica;
	private final NombresDeAgenda nombres;
	private final SchedulingApiActor apiActor;

	public TurnoController(
			TurnoService turnoService,
			CicloDeTurnoService cicloService,
			RecepcionService recepcionService,
			CicloDeRecepcionService cicloDeRecepcion,
			TrasladoDeTurnoService trasladoService,
			CancelacionEnLoteService cancelacionEnLote,
			CambioDePracticaDelTurnoService cambioDePractica,
			NombresDeAgenda nombres,
			SchedulingApiActor apiActor) {

		this.turnoService = turnoService;
		this.cicloService = cicloService;
		this.recepcionService = recepcionService;
		this.cicloDeRecepcion = cicloDeRecepcion;
		this.trasladoService = trasladoService;
		this.cancelacionEnLote = cancelacionEnLote;
		this.cambioDePractica = cambioDePractica;
		this.nombres = nombres;
		this.apiActor = apiActor;
	}

	// =================================================================================
	// Agenda operativa — observaciones, cambio de sede y cancelacion en lote
	// =================================================================================

	@PutMapping("/{turnoId}/observaciones")
	@Operation(
			operationId = "actualizarObservacionesDeTurno",
			summary = "Cambiar las observaciones de un turno",
			description = """
					Observaciones administrativas ("trae estudios"). **Nunca informacion clinica.** Vacias o \
					ausentes las borran. No mueve nada de la agenda. Queda en el historial del turno \
					(`OBSERVACIONES`) y en la auditoria con el texto de antes y el de despues.

					Exige `turno:manage` y la version leida. Con alcance propio (el `PROFESIONAL`), solo en los turnos \
					que atiende: los ajenos responden 403.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Turno actualizado"),
			@ApiResponse(responseCode = "400", description = "Mas de 500 caracteres o sin version",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Sin `turno:manage` en esa sede, o el turno es de otro profesional (alcance propio)",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "El turno o la sede no existen, o son de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "El turno esta cancelado o ausente, o la version quedo vieja",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<TurnoResponse> actualizarObservaciones(
			@PathVariable long consultorioId,
			@PathVariable long turnoId,
			@RequestBody @Valid ActualizarObservacionesDeTurnoRequest request) {

		return ResponseEntity.ok(respuesta(turnoService.actualizarObservaciones(
				apiActor.current(), consultorioId, turnoId, request.observaciones(), request.expectedVersion())));
	}

	@PutMapping("/{turnoId}/practica")
	@Operation(
			operationId = "cambiarPracticaDeTurno",
			summary = "Cambiar la practica de un turno",
			description = """
					Recepcion cambia la practica del turno antes del cierre de la atencion: la oferta y la \n					practica cambian juntas. La nueva tiene que ser una practica de la misma sede, vigente el dia \n					del turno. El horario no cambia. Queda en el historial (`PRACTICA_CAMBIADA`) y en la auditoria.
					""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Turno con la practica nueva"),
			@ApiResponse(responseCode = "400", description = "La oferta no es una practica vigente de esta sede, o falta la version",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Sin `turno:manage` en esa sede, o el turno es de otro profesional (alcance propio)",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "El turno o la sede no existen, o son de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "La atencion ya se cerro (`turno-con-atencion-cerrada`), el turno esta cancelado o ausente, o la version quedo vieja",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<TurnoResponse> cambiarPractica(
			@PathVariable long consultorioId,
			@PathVariable long turnoId,
			@RequestBody @Valid CambiarPracticaDeTurnoRequest request) {

		return ResponseEntity.ok(respuesta(cambioDePractica.cambiar(
				apiActor.current(), consultorioId, turnoId, request.ofertaId(), request.expectedVersion())));
	}

	@PostMapping("/{turnoId}/traslado")
	@Operation(
			operationId = "trasladarTurno",
			summary = "Pasar un turno a otra sede",
			description = """
					Reprogramar mueve el **mismo** turno, pero la sede no se puede mover. Esta operacion \
					**cancela el original** (atribuido a `INSTITUCION`, con el motivo) y **reserva uno nuevo** \
					en la sede de destino con `origen = TURNO_ANTERIOR` y `turnoOrigenId` apuntando al \
					original. Las dos cosas ocurren en una sola transaccion: si el destino no tiene lugar, el \
					original queda como estaba.

					El destino se revalida entero, igual que una reserva. La oferta es la de la sede de \
					destino. La cobertura elegida, el caso, el plan y las observaciones viajan con el turno.

					Rechaza un original con Sesion (`turno-con-atencion`) o con recepcion registrada \
					(`turno-transicion-no-permitida`). Exige `turno:manage` en las dos sedes. Con alcance propio (el \
					`PROFESIONAL`), el turno tiene que ser suyo y el `profesionalId` de destino tambien: su \
					membership en la otra sede. Si no, 403.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "El original cancelado y el turno nuevo"),
			@ApiResponse(responseCode = "400", description = "Datos invalidos, o la sede de destino es la misma",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Sin `turno:manage` en alguna de las dos sedes, o con alcance propio el turno o el destino son de otro profesional",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "El turno, una de las sedes o la oferta no existen, o son de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "El destino no tiene lugar, el original tiene atencion o "
					+ "recepcion, ya empezo o cerro su ciclo, o la version quedo vieja",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<TrasladoDeTurnoResponse> trasladar(
			@PathVariable long consultorioId,
			@PathVariable long turnoId,
			@RequestBody @Valid TrasladarTurnoRequest request) {

		return ResponseEntity.ok(TrasladoDeTurnoResponse.de(trasladoService.trasladar(
				apiActor.current(), consultorioId, turnoId,
				new TrasladoCommand(request.consultorioDestinoId(), request.ofertaId(), request.inicio(),
						request.profesionalId(), request.espacioId(), request.motivo(), request.expectedVersion()))));
	}

	@PostMapping("/cancelacion-en-lote")
	@Operation(
			operationId = "cancelarTurnosEnLote",
			summary = "Cancelar varios turnos con un mismo motivo",
			description = """
					Para los turnos que un bloqueo dejo afuera. Cada turno se cancela **por separado**, con los \
					mismos controles, evento, auditoria y aviso que `cancelarTurno`: un rechazo no deshace los \
					demas y vuelve con el `problemType` que habria recibido solo.

					**Reintento seguro:** un turno que ya estaba cancelado vuelve `YA_CANCELADO`, no como error. \
					Hasta 200 turnos por pedido. Exige `turno:manage`; con alcance propio, los turnos de otro profesional \
					vuelven `RECHAZADO` con `forbidden`, cada uno por separado.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Un resultado por turno"),
			@ApiResponse(responseCode = "400", description = "Lote vacio, de mas de 200, o sin motivo",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Sin contexto de trabajo activo",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "La sede no existe o es de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<CancelacionEnLoteResponse> cancelarEnLote(
			@PathVariable long consultorioId,
			@RequestBody @Valid CancelarTurnosEnLoteRequest request) {

		return ResponseEntity.ok(CancelacionEnLoteResponse.de(cancelacionEnLote.cancelar(
				apiActor.current(), consultorioId,
				request.items().stream()
						.map(item -> new CancelacionEnLoteService.Item(item.turnoId(), item.expectedVersion()))
						.toList(),
				request.motivo(), request.origen())));
	}

	@PostMapping("/ofertas/{ofertaId}")
	@Operation(
			summary = "Reservar un turno",
			description = """
					Toma un slot de una oferta. **El servidor revalida todo**: que la oferta siga \
					vigente ese dia, que el profesional siga habilitado y atendiendo en ese \
					horario, que quede cupo y que ni el profesional ni el box tengan otro turno \
					que se cruce.

					**Una sola reserva gana.** Dos peticiones concurrentes por el mismo hueco se \
					serializan; la segunda recibe un 409 con el tipo que corresponde a su caso.

					Los cuatro conflictos son tipos distintos a proposito, porque llevan a la \
					pantalla a acciones distintas: `slot-no-disponible` (recargar la agenda), \
                    `slot-completo` (ofrecer el siguiente), `recurso-ocupado` (elegir otro \
					horario o profesional) y `persona-sin-perfil-paciente` (activar el perfil).

					Deshacer la reserva es otra operacion: `POST /{turnoId}/cancelacion`.""")
	@ApiResponses({
			@ApiResponse(responseCode = "201", description = "Turno reservado"),
			@ApiResponse(
					responseCode = "200",
					description = "Reintento con la misma clave de idempotencia y el mismo pedido: "
							+ "se devuelve el turno ya creado, sin crear otro"),
			@ApiResponse(
					responseCode = "403",
					description = "Sin `turno:manage` en esa sede, o sin contexto de trabajo activo",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "404",
					description = "La sede, la oferta o la persona no existen, o son de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "409",
					description = "El hueco dejo de existir, no queda cupo, el recurso esta ocupado, "
							+ "la persona no es paciente, o la clave de idempotencia se reuso con "
							+ "otro pedido",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<TurnoResponse> reservar(
			@PathVariable long consultorioId,
			@PathVariable long ofertaId,
			@RequestBody @Valid ReservarTurnoRequest request) {

		var resultado = turnoService.reservar(
				apiActor.current(), consultorioId, ofertaId,
				new ReservaCommand(
						request.personaId(),
						request.inicio(),
						request.profesionalId(),
						request.idempotencyKey(),
						request.coberturaId(),
						request.espacioId(),
						request.casoId(),
						request.planId(),
						request.origen(),
						request.sobreturnoMotivo(),
						request.observaciones()));

		TurnoResponse cuerpo = respuesta(resultado.turno());

		// 200 cuando la clave de idempotencia ya tenia turno: un 201 afirmaria que se creo algo
		// que no se creo, y el contrato promete 200 para ese caso.
		if (!resultado.creado()) {
			return ResponseEntity.ok(cuerpo);
		}
		return ResponseEntity
				.created(URI.create(
						"/api/v1/consultorios/" + consultorioId + "/turnos/" + resultado.turno().id()))
				.body(cuerpo);
	}

	/**
	 * <p><b>Idempotente</b>: confirmar un turno ya confirmado devuelve 200 y no mueve la fecha de
	 * confirmacion. El doble click es el caso normal y castigarlo con un 409 obligaria a la pantalla
	 * a distinguir dos situaciones que para el usuario son la misma.
	 */
	@PostMapping("/{turnoId}/confirmacion")
	@Operation(
			operationId = "confirmarTurno",
			summary = "Confirmar un turno reservado",
			description = """
					Marca la reserva como confirmada. **Es idempotente**: confirmar dos veces \
					devuelve 200 sin cambiar nada.

					Confirmar es un estado de la RESERVA y no del cobro ni de la llegada del \
					paciente: DP-06 deja el prepago como politica configurable y nunca como \
					condicion del dominio clinico.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Turno confirmado"),
			@ApiResponse(
					responseCode = "403",
					description = "Sin `turno:manage` en esa sede",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "404",
					description = "El turno o la sede no existen, o son de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<TurnoResponse> confirmar(
			@PathVariable long consultorioId,
			@PathVariable long turnoId) {

		return ResponseEntity.ok(respuesta(
				turnoService.confirmar(apiActor.current(), consultorioId, turnoId)));
	}

	// =================================================================================
	// Ciclo de vida — AKINE-05.03
	// =================================================================================

	/**
	 * <p><b>POST a un sub-recurso y no DELETE sobre el turno</b>, en las tres transiciones. Un
	 * DELETE prometeria que el turno deja de existir, y RN-M12-002 dice exactamente lo contrario:
	 * la fila queda, con su motivo y su historial. Ademas una cancelacion lleva cuerpo —motivo y
	 * version— y un DELETE con cuerpo es una discusion que no hace falta tener.
	 */
	@PostMapping("/{turnoId}/cancelacion")
	@Operation(
			operationId = "cancelarTurno",
			summary = "Cancelar un turno futuro",
			description = """
					**Cancelar no borra** (RN-M12-002): la fila queda con su motivo, su actor y su \
					historial. Lo que si hace es **liberar el lugar**, que vuelve a estar \
					disponible en la agenda.

					**El motivo es obligatorio** (DP-04), y la version tambien: si otro operador \
					toco el turno entre medio, la cancelacion se rechaza en vez de pisarlo.

					**Solo turnos futuros.** Un turno que ya empezo es inalterable; lo que se \
					registra sobre el es una ausencia.

					**No es idempotente**, a diferencia de confirmar: entre dos cancelaciones el \
					lugar pudo haber sido tomado por otro paciente, y contestar 200 en silencio le \
					haria creer al operador que su motivo quedo registrado.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Turno cancelado"),
			@ApiResponse(
					responseCode = "403",
					description = "Sin `turno:manage` en esa sede",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "404",
					description = "El turno o la sede no existen, o son de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "409",
					description = "El turno ya cerro su ciclo, ya empezo, tiene una atencion "
							+ "registrada, o la version quedo vieja",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<TurnoResponse> cancelar(
			@PathVariable long consultorioId,
			@PathVariable long turnoId,
			@RequestBody @Valid CancelarTurnoRequest request) {

		return ResponseEntity.ok(respuesta(cicloService.cancelar(
				apiActor.current(), consultorioId, turnoId,
				request.motivo(), request.origen(), request.expectedVersion())));
	}

	@PostMapping("/{turnoId}/contexto")
	@Operation(
			operationId = "asociarContextoDeTurno",
			summary = "Asociar un turno a un caso y un plan",
			description = """
					Cambia para que es el turno: la primera consulta que ya tiene caso, o el turno que se \
					dio sin asociarlo al plan. Omitir los dos lo desasocia.

					**No mueve nada de la agenda**, asi que no compite con ninguna reserva. El caso y el \
					plan se validan igual que al reservar, incluidas las sesiones pendientes del plan.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Turno actualizado"),
			@ApiResponse(
					responseCode = "403",
					description = "Sin `turno:manage` en esa sede",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "404",
					description = "El turno o la sede no existen, o son de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "409",
					description = "El caso o el plan no sirven para este turno, el plan no tiene sesiones, "
							+ "el turno ya cerro su ciclo, o la version quedo vieja",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<TurnoResponse> asociarContexto(
			@PathVariable long consultorioId,
			@PathVariable long turnoId,
			@RequestBody @Valid AsociarContextoDeTurnoRequest request) {

		return ResponseEntity.ok(respuesta(turnoService.asociarContexto(
				apiActor.current(), consultorioId, turnoId,
				request.casoId(), request.planId(), request.expectedVersion())));
	}

	@PostMapping("/{turnoId}/reprogramacion")
	@Operation(
			operationId = "reprogramarTurno",
			summary = "Mover un turno a otro horario",
			description = """
					**Es el mismo turno**: conserva id, paciente e historial (DP-04). No se cancela \
					uno y se crea otro, entre otras cosas porque la Sesion de M14 cuelga del \
					`turnoId` y ese vinculo se cortaria.

					El servidor **revalida el destino entero** —vigencia de la oferta, habilitacion \
					y horario del profesional, cupo y solapamiento— bajo el mismo lock de sede que \
					usa una reserva, asi que dos reprogramaciones al mismo hueco no pasan las dos.

					Un turno confirmado **vuelve a `RESERVADO`**: lo que el paciente confirmo era \
					otro horario.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Turno reprogramado"),
			@ApiResponse(
					responseCode = "403",
					description = "Sin `turno:manage` en esa sede",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "404",
					description = "El turno, la sede o la oferta no existen, o son de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "409",
					description = "El horario nuevo ya no existe o no tiene lugar, el turno ya "
							+ "empezo o cerro su ciclo, tiene una atencion registrada, o la "
							+ "version quedo vieja",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<TurnoResponse> reprogramar(
			@PathVariable long consultorioId,
			@PathVariable long turnoId,
			@RequestBody @Valid ReprogramarTurnoRequest request) {

		return ResponseEntity.ok(respuesta(cicloService.reprogramar(
				apiActor.current(), consultorioId, turnoId,
				new ReprogramacionCommand(
						request.inicio(), request.profesionalId(),
						request.motivo(), request.expectedVersion(), request.espacioId()))));
	}

	@PostMapping("/{turnoId}/ausencia")
	@Operation(
			summary = "Registrar que el paciente no vino",
			description = """
					**No libera el lugar**: la hora se consumio igual, el profesional estuvo ahi. \
					Es la diferencia con cancelar.

					**Nunca elimina nada, ni este turno ni ningun otro** (DP-04). El documento \
					historico de 2019 borraba la serie ante la primera ausencia y esa conducta \
					esta explicitamente derogada.

					Solo se registra **despues** de la hora del turno: una ausencia anticipada no \
					es una ausencia, es una cancelacion.

					No prueba nada clinico. Que el paciente haya sido atendido lo dice la Sesion \
					(DP-05), y por eso un turno con atencion registrada no admite esta marca.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Ausencia registrada"),
			@ApiResponse(
					responseCode = "403",
					description = "Sin `turno:manage` en esa sede",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "404",
					description = "El turno o la sede no existen, o son de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "409",
					description = "El turno todavia no empezo, ya cerro su ciclo, tiene una "
							+ "atencion registrada, o la version quedo vieja",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<TurnoResponse> registrarAusencia(
			@PathVariable long consultorioId,
			@PathVariable long turnoId,
			@RequestBody @Valid RegistrarAusenciaRequest request) {

		return ResponseEntity.ok(respuesta(cicloService.marcarAusente(
				apiActor.current(), consultorioId, turnoId,
				request.motivo(), request.consumeSesionDelPlan(), request.expectedVersion())));
	}

	@GetMapping("/{turnoId}/historial")
	@Operation(
			operationId = "historialTurno",
			summary = "Historial de estados de un turno",
			description = """
					Todas las transiciones del turno, de la mas vieja a la mas nueva, con actor, \
					fecha, motivo y —cuando hubo reprogramacion— el horario del que vino \
					(RF-M12-008).

					Exige `turno:read` y no `turno:manage`: leer quien cancelo y por que es parte \
					de mirar la agenda, no de operarla.

					Los turnos anteriores a la migracion `V38` tienen su evento de reserva \
					reconstruido desde la propia fila; en esos, el actor de la confirmacion viaja \
					vacio porque nunca se habia guardado.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Historial del turno"),
			@ApiResponse(
					responseCode = "403",
					description = "Sin `turno:read` en esa sede",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "404",
					description = "El turno o la sede no existen, o son de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<List<EventoDeTurnoResponse>> historial(
			@PathVariable long consultorioId,
			@PathVariable long turnoId) {

		return ResponseEntity.ok(
				cicloService.historial(apiActor.current(), consultorioId, turnoId).stream()
						.map(EventoDeTurnoResponse::de)
						.toList());
	}

	// =================================================================================
	// Recepcion — M13, AKINE-05.04
	// =================================================================================

	/**
	 * <p><b>Es la unica lectura de un turno que existe</b>, y por eso nace con la recepcion: hasta
	 * ahora el contrato solo publicaba slots libres y el historial de transiciones, asi que una
	 * pantalla que llegara por un enlace directo tenia que deducir el estado desde los eventos.
	 */
	@GetMapping("/{turnoId}")
	@Operation(
			summary = "Ver un turno",
			description = """
					El turno con el paciente y la oferta ya resueltos, que es lo que necesita \
					cualquier pantalla que llegue por un enlace directo.

					Exige `turno:read`. **No lleva ningun dato clinico**: la atencion es otra \
					cosa y otra pantalla (DP-05).""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "El turno"),
			@ApiResponse(
					responseCode = "403",
					description = "Sin `turno:read` en esa sede",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "404",
					description = "El turno o la sede no existen, o son de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<TurnoDelDiaResponse> verTurno(
			@PathVariable long consultorioId,
			@PathVariable long turnoId) {

		return ResponseEntity.ok(TurnoDelDiaResponse.de(
				recepcionService.ver(apiActor.current(), consultorioId, turnoId)));
	}

	/**
	 * <p>El dia se resuelve en la <b>zona de la sede</b>. Un turno es un instante UTC pero "el 7 de
	 * septiembre" es una fecha local: convertir con la zona del servidor haria que la agenda
	 * empiece y termine en horas distintas segun donde este desplegado.
	 */
	@GetMapping
	@Operation(
			operationId = "delDiaTurno",
			summary = "Agenda del dia de la sede",
			description = """
					Los turnos de la sede en un dia, del mas temprano al mas tarde. Es la pantalla \
					de recepcion: quien viene hoy, quien ya llego y quien falta.

					**Incluye los cancelados, con su motivo.** No es un descuido: alguien puede \
					presentarse al mostrador con un turno que se cancelo, y una lista que los \
					esconda deja a la recepcionista sin nada que decirle.

					El dia se interpreta en la zona horaria de la sede. Exige `turno:read`.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Turnos del dia"),
			@ApiResponse(
					responseCode = "400",
					description = "`fecha` ausente o mal formada",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "403",
					description = "Sin `turno:read` en esa sede",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "404",
					description = "La sede no existe o es de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<AgendaDelDiaResponse> delDia(
			@PathVariable long consultorioId,
			@RequestParam
			@DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
			@Parameter(description = "Dia a listar, en la zona de la sede", example = "2026-09-15")
			LocalDate fecha) {

		var vista = recepcionService.delDia(apiActor.current(), consultorioId, fecha);
		return ResponseEntity.ok(new AgendaDelDiaResponse(
				vista.fecha(),
				vista.timezone(),
				vista.turnos().stream().map(TurnoDelDiaResponse::de).toList()));
	}

	/**
	 * <p>Ruta propia y no un segundo {@code GET} sobre {@code /turnos}: ese ya es la agenda del dia
	 * (parametro {@code fecha}) y dos operaciones con el mismo metodo y la misma ruta no caben en el
	 * contrato.
	 */
	@GetMapping("/calendario")
	@Operation(
			operationId = "listarTurnosDeSede",
			summary = "Turnos de la sede en un rango de fechas",
			description = """
					Los turnos reservados de la sede que empiezan en `[desde, hasta)`, del mas \
					temprano al mas tarde (desempate por id). Es la fuente del calendario semanal \
					con panel de detalle.

					Las fechas son dias locales de la **zona de la sede**, que viaja en la \
					respuesta. `hasta` es **exclusivo**, como en la busqueda de horarios. **El \
					rango tiene un maximo de 42 dias**: mas que eso responde 400 \
					`validation-error`. No hay paginacion, el tope la hace innecesaria.

					**Los cancelados no vienen** salvo `incluirCancelados=true`. Cada turno trae lo \
					mismo que la agenda del dia (paciente, oferta, espacio, recepcion, serie, \
					cobertura elegida) mas el nombre del profesional. **Nada clinico.**

					Exige `turno:read`, igual que la agenda del dia.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Turnos del rango"),
			@ApiResponse(
					responseCode = "400",
					description = "Fechas ausentes o mal formadas, `hasta` no posterior a `desde`, o rango de mas de 42 dias",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "403",
					description = "Sin `turno:read` en esa sede, o sin contexto de trabajo activo",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "404",
					description = "La sede no existe o es de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<TurnosDeSedeResponse> listarTurnosDeSede(
			@PathVariable long consultorioId,
			@RequestParam
			@DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
			@Parameter(description = "Primer dia, inclusivo, en la zona de la sede", example = "2026-10-26")
			LocalDate desde,
			@RequestParam
			@DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
			@Parameter(description = "Ultimo dia, EXCLUSIVO. Maximo 42 dias desde `desde`", example = "2026-11-02")
			LocalDate hasta,
			@RequestParam(required = false)
			@Parameter(description = "Membership del profesional, para ver solo sus turnos", example = "31")
			Long profesionalId,
			@RequestParam(required = false)
			@Parameter(description = "Oferta, para ver solo sus turnos", example = "42")
			Long ofertaId,
			@RequestParam(defaultValue = "false")
			@Parameter(description = "Incluir los turnos cancelados (por defecto no)")
			boolean incluirCancelados,
			@RequestParam(required = false)
			@Parameter(description = "Estados operativos a mostrar (RESERVADO, CONFIRMADO, PRESENTE, RETIRADO, "
					+ "EN_ATENCION, ATENDIDO, AUSENTE, CANCELADO); repetible. Vacio = todos. CANCELADO trae los "
					+ "cancelados sin `incluirCancelados`", example = "CONFIRMADO")
			List<String> estado,
			@RequestParam(required = false)
			@Parameter(description = "Persona, para ver solo sus turnos", example = "77")
			Long personaId) {

		return ResponseEntity.ok(TurnosDeSedeResponse.de(recepcionService.delRango(
				apiActor.current(), consultorioId, desde, hasta,
				profesionalId, ofertaId, incluirCancelados, FiltroDeTurnos.de(estado, personaId))));
	}

	@GetMapping("/personas/{personaId}")
	@Operation(
			operationId = "listarTurnosDePersona",
			summary = "Turnos de una persona en la sede",
			description = """
					Los turnos de la persona en esta sede, los mas nuevos primero, con lo mismo que trae el \
					calendario. Con `soloFuturos=true` deja afuera lo que ya paso y lo cancelado, y el \
					orden es el inverso: el mas cercano primero.

					Exige `turno:read`. **Nada clinico.**""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Pagina de turnos"),
			@ApiResponse(
					responseCode = "403",
					description = "Sin `turno:read` en esa sede",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "404",
					description = "La sede no existe o es de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<TurnosDePersonaResponse> listarTurnosDePersona(
			@PathVariable long consultorioId,
			@PathVariable long personaId,
			@RequestParam(defaultValue = "false") boolean soloFuturos,
			@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {

		return ResponseEntity.ok(TurnosDePersonaResponse.de(recepcionService.deLaPersona(
				apiActor.current(), consultorioId, personaId, soloFuturos, page, size)));
	}

	/**
	 * <p><b>Deprecado desde E-4 (DP-16).</b> Se mantiene para no romper al cliente de 05.04: abre la
	 * recepcion igual que {@code POST /{turnoId}/recepcion} y devuelve el turno con la hora de
	 * llegada.
	 */
	@PostMapping("/{turnoId}/llegada")
	@Operation(
			summary = "Registrar la llegada del paciente (deprecado)",
			deprecated = true,
			description = """
					**Deprecado desde 0.63.0**: usar `POST /{turnoId}/recepcion` (DP-16).

					Abre la recepcion del turno en `LLEGO`, igual que aquella, y devuelve el turno \
					con `llegadaEn`. **El turno ya no pasa a `EN_ESPERA`**: la espera es un estado \
					de la recepcion, no de la reserva, y el turno sigue en `RESERVADO` o \
					`CONFIRMADO`.

					Es idempotente: marcar dos veces devuelve 200 sin mover la hora.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Paciente en espera"),
			@ApiResponse(
					responseCode = "403",
					description = "Sin `turno:manage` en esa sede",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "404",
					description = "El turno o la sede no existen, o son de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "409",
					description = "El turno esta cancelado o ya marcado ausente. `problemType`: `turno-transicion-no-permitida`",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<TurnoResponse> registrarLlegada(
			@PathVariable long consultorioId,
			@PathVariable long turnoId) {

		var resultado = cicloDeRecepcion.registrarLlegada(apiActor.current(), consultorioId, turnoId);
		return ResponseEntity.ok(respuesta(
				resultado.turno().conLlegada(resultado.recepcion().llegadaEn())));
	}

	@DeleteMapping("/{turnoId}/llegada")
	@Operation(
			summary = "Deshacer un check-in (deprecado)",
			deprecated = true,
			description = """
					**Deprecado desde 0.63.0**: usar `POST /{turnoId}/recepcion/anulacion` (DP-16).

					Anula la recepcion abierta del turno: la llegada no vale. La fila y su \
					historial quedan. Devuelve el turno, que no cambia de estado.

					**No es idempotente**: sin recepcion abierta responde 409 \
					(`recepcion-transicion-no-permitida`).""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Check-in revertido"),
			@ApiResponse(
					responseCode = "403",
					description = "Sin `turno:manage` en esa sede",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "404",
					description = "El turno o la sede no existen, o son de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(
					responseCode = "409",
					description = "No hay recepcion abierta. `problemType`: `recepcion-transicion-no-permitida`",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<TurnoResponse> deshacerLlegada(
			@PathVariable long consultorioId,
			@PathVariable long turnoId) {

		return ResponseEntity.ok(respuesta(
				cicloDeRecepcion.deshacerLlegadaDeprecada(apiActor.current(), consultorioId, turnoId)));
	}

	/**
	 * El turno con el nombre de su practica (AKINE-turno-por-practica): una consulta al catalogo.
	 * Sin organizacion en el contexto o sin practica, viaja sin nombre.
	 */
	private TurnoResponse respuesta(TurnoView vista) {
		Long organizationId = apiActor.current().contextOrganizationId();
		if (organizationId == null || vista.practicaId() == null) {
			return TurnoResponse.de(vista);
		}
		return TurnoResponse.de(vista.conPracticaNombre(
				nombres.practicas(organizationId, List.of(vista.practicaId())).get(vista.practicaId())));
	}
}
