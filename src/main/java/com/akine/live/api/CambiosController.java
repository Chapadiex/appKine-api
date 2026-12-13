package com.akine.live.api;

import com.akine.live.application.CambiosEnVivo;
import com.akine.live.application.CambiosEnVivo.Cambio;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionQuery;
import com.akine.platform.spi.tenant.AuthenticatedPrincipal;
import com.akine.platform.spi.tenant.RequestTenantContext;
import com.akine.platform.spi.tenant.TenantContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Los cambios de turnos y caja de la sede, por SSE, para que Agenda y Caja se actualicen sin F5
 * (docs/diseno/AKINE-cambios-en-vivo.md).
 *
 * <p>Los eventos no llevan datos: la pantalla vuelve a pedir lo suyo con sus permisos. Igual se
 * filtra al suscribirse: "turnos" solo a quien tiene {@code turno:read} y "caja" solo a quien tiene
 * {@code caja:operate} en esa sede.
 */
@RestController
@Tag(name = "Cambios en vivo", description = "Avisos de cambios de la sede por Server-Sent Events")
class CambiosController {

	static final String SIN_BUFFER_DEL_PROXY = "X-Accel-Buffering";
	/** El cliente se reconecta solo; cortar cada media hora libera conexiones olvidadas. */
	static final long DURACION_MS = 30 * 60 * 1000L;
	/** Cloudflare corta una conexion que pasa 100 s sin datos. */
	static final long LATIDO_MS = 25_000L;
	static final String TURNO_READ = "turno:read";
	static final String CAJA_OPERATE = "caja:operate";
	static final String COBRO_REGISTER = "cobro:register";

	private final CambiosEnVivo cambios;
	private final PermissionEvaluator permisos;
	private final TenantContextHolder tenant;
	private final Clock clock;
	private final Set<SseEmitter> abiertos = ConcurrentHashMap.newKeySet();
	private final ScheduledExecutorService latidos = Executors.newSingleThreadScheduledExecutor(
			Thread.ofPlatform().daemon().name("cambios-en-vivo-latido").factory());
	/** Escribir en cada conexion fuera del hilo que escucha a la base: un cliente lento no frena a nadie. */
	private final ExecutorService envios = Executors.newVirtualThreadPerTaskExecutor();

	CambiosController(CambiosEnVivo cambios, PermissionEvaluator permisos, TenantContextHolder tenant) {
		this.cambios = cambios;
		this.permisos = permisos;
		this.tenant = tenant;
		this.clock = Clock.systemUTC();
		latidos.scheduleAtFixedRate(this::latir, LATIDO_MS, LATIDO_MS, TimeUnit.MILLISECONDS);
	}

	@GetMapping(path = "/api/v1/consultorios/{consultorioId}/cambios", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	@Operation(summary = "Cambios en vivo de la sede",
			description = """
					Stream SSE. Al conectar llega `listo` (data `{}`); despues, `cambio` con data \
					`{"tema":"turnos"|"caja"|"cobros","tipo":"alta"|"cambio","ids":[...],"personaIds":[...],"cuentaId":n|null}` \
					cada vez que se graba un turno, una llegada, un movimiento de caja, la jornada o un cobro \
					(alta al registrarlo, cambio al anularlo). `personaIds` son los pacientes afectados (turnos y \
					cobros). Sin datos de negocio: la \
					pantalla vuelve a pedir lo suyo. Comentarios de latido cada 25 s; el servidor corta a los 30 \
					minutos y el cliente se reconecta. Solo llegan los temas que la cuenta puede ver en la sede: \
					turnos con `turno:read`, caja con `caja:operate`, cobros con `cobro:register`.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Stream de eventos",
					content = @Content(mediaType = MediaType.TEXT_EVENT_STREAM_VALUE,
							schema = @Schema(type = "string"))),
			@ApiResponse(responseCode = "403", description = "Sin permiso de ver turnos, caja ni cobros en la sede",
					content = @Content(mediaType = "application/problem+json",
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "La sede no es la del contexto actual",
					content = @Content(mediaType = "application/problem+json",
							schema = @Schema(implementation = ProblemDetail.class)))})
	public SseEmitter cambios(@PathVariable long consultorioId, HttpServletResponse response) {
		AuthenticatedPrincipal principal = principal();
		RequestTenantContext contexto = tenant.current().orElse(null);
		if (principal == null) {
			throw new AccessDeniedException("La operacion requiere una sesion autenticada");
		}
		if (contexto == null || contexto.consultorioId() != consultorioId) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "La sede no es la del contexto actual");
		}
		long organizationId = contexto.organizationId();
		Set<String> temas = new LinkedHashSet<>();
		if (puede(principal, TURNO_READ, organizationId, consultorioId)) {
			temas.add(CambiosEnVivo.TURNOS);
		}
		if (puede(principal, CAJA_OPERATE, organizationId, consultorioId)) {
			temas.add(CambiosEnVivo.CAJA);
		}
		if (puede(principal, COBRO_REGISTER, organizationId, consultorioId)) {
			temas.add(CambiosEnVivo.COBROS);
		}
		if (temas.isEmpty()) {
			throw new AccessDeniedException("Sin permiso de ver turnos, caja ni cobros en esta sede");
		}

		response.setHeader(SIN_BUFFER_DEL_PROXY, "no");
		SseEmitter emitter = new SseEmitter(DURACION_MS);
		CambiosEnVivo.Suscripcion suscripcion = cambios.suscribir(organizationId, consultorioId, temas,
				cambio -> envios.execute(() -> enviar(emitter, cambio)));
		Runnable cerrar = () -> {
			suscripcion.close();
			abiertos.remove(emitter);
		};
		emitter.onCompletion(cerrar);
		emitter.onTimeout(() -> {
			cerrar.run();
			emitter.complete();
		});
		emitter.onError(e -> cerrar.run());
		abiertos.add(emitter);
		try {
			emitter.send(SseEmitter.event().name("listo").data(Map.of(), MediaType.APPLICATION_JSON));
		}
		catch (IOException e) {
			cerrar.run();
		}
		return emitter;
	}

	private void enviar(SseEmitter emitter, Cambio cambio) {
		Map<String, Object> datos = new LinkedHashMap<>();
		datos.put("tema", cambio.tema());
		datos.put("tipo", cambio.tipo());
		datos.put("ids", cambio.ids());
		datos.put("personaIds", cambio.personaIds());
		datos.put("cuentaId", cambio.cuentaId());
		try {
			emitter.send(SseEmitter.event().name("cambio").data(datos, MediaType.APPLICATION_JSON));
		}
		catch (IOException | IllegalStateException e) {
			// El cliente se fue: onError/onCompletion lo sacan del reparto.
			emitter.completeWithError(e);
		}
	}

	private void latir() {
		for (SseEmitter emitter : abiertos) {
			envios.execute(() -> {
				try {
					emitter.send(SseEmitter.event().comment("latido"));
				}
				catch (IOException | IllegalStateException e) {
					emitter.completeWithError(e);
				}
			});
		}
	}

	private boolean puede(AuthenticatedPrincipal principal, String permiso, long organizationId, long consultorioId) {
		return permisos.evaluate(new PermissionQuery(principal.accountId(), permiso, organizationId, consultorioId,
				null, clock.instant())).granted();
	}

	private static AuthenticatedPrincipal principal() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication == null || !authentication.isAuthenticated()) {
			return null;
		}
		return authentication.getPrincipal() instanceof AuthenticatedPrincipal akine ? akine : null;
	}

	/** Cantidad de conexiones abiertas, para los tests. */
	int abiertos() {
		return abiertos.size();
	}

	@PreDestroy
	void apagar() {
		latidos.shutdownNow();
		abiertos.forEach(SseEmitter::complete);
		envios.shutdownNow();
	}
}
