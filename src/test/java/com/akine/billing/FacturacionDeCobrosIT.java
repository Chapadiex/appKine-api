package com.akine.billing;

import com.akine.TestcontainersConfiguration;
import com.akine.billing.application.CobroCommand;
import com.akine.billing.application.CobroPosteriorService;
import com.akine.billing.application.CobroService;
import com.akine.billing.application.CobroView;
import com.akine.billing.application.ComprobanteFiscalView;
import com.akine.billing.application.FacturacionDeCobros;
import com.akine.billing.application.OperatingActor;
import com.akine.billing.domain.ClaseComprobanteFiscal;
import com.akine.billing.domain.EstadoComprobanteFiscal;
import com.akine.billing.domain.MedioDePago;
import com.akine.billing.domain.exception.ArcaNoConfiguradaException;
import com.akine.billing.domain.exception.CobroNoAnuladoException;
import com.akine.billing.domain.exception.PacienteSinCorreoException;
import com.akine.notification.spi.NotificationType;
import com.akine.organization.application.ArcaService;
import com.akine.organization.spi.AmbienteArca;
import com.akine.organization.spi.CondicionIva;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Factura electronica de los cobros contra PostgreSQL real, con la ARCA simulada (fase 2 de ARCA).
 *
 * <p>Lo que decide la correctitud es el indice unico parcial de la factura viva, el {@code FOR UPDATE}
 * sobre el comprobante y sobre {@code organization_arca}, y que la emision corra despues del commit
 * del cobro: un mock no puede mostrar que dos clicks a la vez dejan una sola factura con un solo
 * numero.
 *
 * <p>Cada caso arma su propio centro con un punto de venta al azar: la ARCA simulada numera por CUIT,
 * punto de venta y tipo, y los ITs corren en paralelo.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class FacturacionDeCobrosIT {

	private static final String ZONA = "America/Argentina/Cordoba";
	private static final String CUIT = "20123456786";
	private static final BigDecimal IMPORTE = new BigDecimal("8500.00");

	@Autowired private CobroService cobroService;
	@Autowired private CobroPosteriorService posteriorService;
	@Autowired private FacturacionDeCobros facturacion;
	@Autowired private ArcaService arca;
	@Autowired private JdbcTemplate jdbc;

	@Test
	@DisplayName("con facturacion automatica: el cobro sale facturado, y al anularlo sale la nota de credito")
	void automatica_factura_y_nota_de_credito() {
		Fixture fixture = crearFixture();
		configurarArca(fixture, true);

		CobroView cobro = cobrar(fixture);

		List<ComprobanteFiscalView> emitidos = facturacion.delCobro(fixture.actor(), fixture.consultorioId(), cobro.id());
		assertThat(emitidos).singleElement().satisfies(factura -> {
			assertThat(factura.clase()).isEqualTo(ClaseComprobanteFiscal.FACTURA);
			assertThat(factura.estado()).isEqualTo(EstadoComprobanteFiscal.AUTORIZADO);
			assertThat(factura.tipoComprobante()).as("monotributo: Factura C").isEqualTo(11);
			assertThat(factura.numero()).isEqualTo(String.format("%05d-%08d", fixture.puntoVenta(), 1));
			assertThat(factura.cae()).hasSize(14).containsOnlyDigits();
			assertThat(factura.importe()).isEqualByComparingTo(IMPORTE);
			assertThat(factura.receptorDocTipo()).as("sin DNI: consumidor final sin identificar").isEqualTo(99);
		});

		posteriorService.anular(fixture.actor(), fixture.consultorioId(), cobro.id(), "Cobro cargado por error");

		List<ComprobanteFiscalView> despues = facturacion.delCobro(fixture.actor(), fixture.consultorioId(), cobro.id());
		ComprobanteFiscalView factura = despues.stream()
				.filter(c -> c.clase() == ClaseComprobanteFiscal.FACTURA).findFirst().orElseThrow();
		assertThat(despues).filteredOn(c -> c.clase() == ClaseComprobanteFiscal.NOTA_DE_CREDITO)
				.singleElement().satisfies(nota -> {
					assertThat(nota.estado()).isEqualTo(EstadoComprobanteFiscal.AUTORIZADO);
					assertThat(nota.tipoComprobante()).isEqualTo(13);
					assertThat(nota.comprobanteAsociadoId()).isEqualTo(factura.id());
					assertThat(nota.numero()).isEqualTo(String.format("%05d-%08d", fixture.puntoVenta(), 1));
				});

		byte[] pdf = facturacion.pdf(fixture.actor(), fixture.consultorioId(), factura.id()).contenido();
		assertThat(new String(pdf, 0, 4, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF");
	}

	@Test
	@DisplayName("a demanda: un cobro de antes de configurar ARCA no tiene factura, y dos clicks a la vez dejan una con un numero")
	void a_demanda_dos_clicks_a_la_vez() {
		Fixture fixture = crearFixture();
		// Desde el 08/12/2026 todo cobro con ARCA lista se factura solo: el que se factura a demanda
		// es el que se registro antes de configurarla.
		CobroView cobro = cobrar(fixture);
		configurarArca(fixture, false);
		assertThat(facturacion.delCobro(fixture.actor(), fixture.consultorioId(), cobro.id())).isEmpty();

		List<Object> resultados = enParalelo(List.of(
				() -> facturacion.facturar(fixture.actor(), fixture.consultorioId(), cobro.id()),
				() -> facturacion.facturar(fixture.actor(), fixture.consultorioId(), cobro.id())));

		assertThat(resultados).as("ninguno falla: %s", resultados).noneMatch(r -> r instanceof Exception);
		assertThat(jdbc.queryForList(
				"SELECT estado || ':' || numero FROM comprobante_fiscal WHERE cobro_id = ?", String.class, cobro.id()))
				.containsExactly("AUTORIZADO:1");

		assertThatThrownBy(() -> facturacion.notaDeCredito(fixture.actor(), fixture.consultorioId(), cobro.id()))
				.isInstanceOf(CobroNoAnuladoException.class);
	}

	@Test
	@DisplayName("con correo: la factura sale por correo con su PDF, y se puede reenviar")
	void factura_por_correo_y_reenvio() {
		Fixture fixture = crearFixture();
		String correo = "paciente-" + fixture.personaId() + "@ejemplo.test";
		jdbc.update("UPDATE persona SET email = ? WHERE id = ?", correo, fixture.personaId());
		configurarArca(fixture, true);

		CobroView cobro = cobrar(fixture);
		ComprobanteFiscalView factura = facturacion.delCobro(fixture.actor(), fixture.consultorioId(), cobro.id())
				.getFirst();
		assertThat(enviosA(correo)).isEqualTo(1);

		assertThat(facturacion.reenviar(fixture.actor(), fixture.consultorioId(), factura.id())).isEqualTo(correo);
		assertThat(enviosA(correo)).isEqualTo(2);

		assertThat(facturacion.adjunto(NotificationType.COMPROBANTE_FISCAL, fixture.organizationId(),
				fixture.consultorioId() + ":" + factura.id()))
				.hasValueSatisfying(archivo -> {
					assertThat(archivo.tipoMime()).isEqualTo("application/pdf");
					assertThat(archivo.nombre()).endsWith(".pdf");
					assertThat(new String(archivo.contenido(), 0, 4, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF");
				});
		assertThat(facturacion.adjunto(NotificationType.COMPROBANTE_FISCAL, fixture.organizationId(), "sin-formato"))
				.isEmpty();
	}

	@Test
	@DisplayName("sin correo: la factura sale igual y reenviarla responde paciente-sin-correo")
	void reenvio_sin_correo() {
		Fixture fixture = crearFixture();
		configurarArca(fixture, true);
		CobroView cobro = cobrar(fixture);
		ComprobanteFiscalView factura = facturacion.delCobro(fixture.actor(), fixture.consultorioId(), cobro.id())
				.getFirst();

		assertThatThrownBy(() -> facturacion.reenviar(fixture.actor(), fixture.consultorioId(), factura.id()))
				.isInstanceOf(PacienteSinCorreoException.class);
	}

	@Test
	@DisplayName("sin ARCA configurada: facturar responde arca-no-configurada y no deja filas")
	void sin_arca() {
		Fixture fixture = crearFixture();
		CobroView cobro = cobrar(fixture);

		assertThatThrownBy(() -> facturacion.facturar(fixture.actor(), fixture.consultorioId(), cobro.id()))
				.isInstanceOf(ArcaNoConfiguradaException.class);
		assertThat(jdbc.queryForObject(
				"SELECT COUNT(*) FROM comprobante_fiscal WHERE cobro_id = ?", Integer.class, cobro.id())).isZero();
	}

	// =================================================================================

	private int enviosA(String correo) {
		return jdbc.queryForObject(
				"SELECT COUNT(*) FROM notification_outbox WHERE tipo = 'COMPROBANTE_FISCAL' AND destinatario = ?",
				Integer.class, correo);
	}

	private void configurarArca(Fixture fixture, boolean automatica) {
		arca.actualizar(fixture.organizationId(), CUIT, CondicionIva.MONOTRIBUTO, fixture.puntoVenta(),
				AmbienteArca.SIMULADO, automatica, 0, null);
	}

	private CobroView cobrar(Fixture fixture) {
		return cobroService.registrar(fixture.actor(), fixture.consultorioId(), new CobroCommand(
				fixture.personaId(), IMPORTE,
				List.of(new CobroCommand.MedioPedido(MedioDePago.EFECTIVO, IMPORTE, null)),
				List.of(), null, IMPORTE, "ARS"));
	}

	/** La barrera es lo que hace real la carrera. Devuelve el resultado o la excepcion de cada tarea. */
	private static List<Object> enParalelo(List<Callable<Object>> tareas) {
		CyclicBarrier salida = new CyclicBarrier(tareas.size());
		try (ExecutorService pool = Executors.newFixedThreadPool(tareas.size())) {
			List<Future<Object>> futuros = new ArrayList<>();
			for (Callable<Object> tarea : tareas) {
				futuros.add(pool.submit(() -> {
					salida.await(10, TimeUnit.SECONDS);
					try {
						return tarea.call();
					} catch (Exception error) {
						return error;
					}
				}));
			}
			List<Object> resultados = new ArrayList<>();
			for (Future<Object> futuro : futuros) {
				resultados.add(futuro.get(60, TimeUnit.SECONDS));
			}
			return resultados;
		} catch (Exception fallo) {
			throw new IllegalStateException("La ejecucion concurrente no pudo completarse", fallo);
		}
	}

	// =================================================================================
	// Fixture — insercion directa, como AnticipoYAnulacionIT
	// =================================================================================

	private record Fixture(long organizationId, long consultorioId, long personaId, int puntoVenta,
			OperatingActor actor) {
	}

	private Fixture crearFixture() {
		String sufijo = UUID.randomUUID().toString().substring(0, 8);

		long organizationId = insertar("""
				INSERT INTO organization (name, slug, timezone, active, version, created_at, updated_at)
				VALUES (?, ?, ?, true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", "SELECT id FROM organization WHERE slug = ?",
				new Object[]{"Centro " + sufijo, "factura-it-" + sufijo, ZONA},
				new Object[]{"factura-it-" + sufijo});

		long consultorioId = insertar("""
				INSERT INTO consultorio (organization_id, name, timezone, active, version, created_at, updated_at)
				VALUES (?, ?, ?, true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", "SELECT id FROM consultorio WHERE organization_id = ? AND name = ?",
				new Object[]{organizationId, "Sede " + sufijo, ZONA},
				new Object[]{organizationId, "Sede " + sufijo});

		String email = "factura-it-" + sufijo + "@ejemplo.test";
		long cuentaId = insertar("""
				INSERT INTO cuenta (email, email_normalizado, nombre, apellido, estado, active,
				                    version, created_at, updated_at)
				VALUES (?, ?, 'Sintetico', 'DePrueba', 'ACTIVA', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", "SELECT id FROM cuenta WHERE email_normalizado = ?",
				new Object[]{email, email}, new Object[]{email});

		jdbc.update("""
				INSERT INTO membership (organization_id, consultorio_id, account_id, role_code,
				                        is_founder, valid_from, estado, active, version,
				                        created_at, updated_at)
				VALUES (?, ?, ?, 'ADMINISTRATIVO', false, (CURRENT_TIMESTAMP - INTERVAL '5 years'),
				        'ACTIVA', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", organizationId, consultorioId, cuentaId);

		jdbc.update("""
				INSERT INTO jornada_caja (organization_id, consultorio_id, fecha_negocio, moneda,
				                          estado, saldo_inicial, saldo_arqueo, abierta_en,
				                          abierta_por_cuenta_id, created_at, updated_at)
				VALUES (?, ?, CAST(? AS date), 'ARS', 'ABIERTA', 0.00, 0.00, CURRENT_TIMESTAMP, ?,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", organizationId, consultorioId, LocalDate.now(ZoneId.of(ZONA)).toString(), cuentaId);

		String apellido = "Paciente" + sufijo;
		long personaId = insertar("""
				INSERT INTO persona (organization_id, apellido, nombre, apellido_clave, nombre_clave,
				                     active, version, created_at, updated_at)
				VALUES (?, ?, 'Sintetico', ?, 'SINTETICO', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", "SELECT id FROM persona WHERE organization_id = ? AND apellido = ?",
				new Object[]{organizationId, apellido, apellido.toUpperCase()},
				new Object[]{organizationId, apellido});

		return new Fixture(organizationId, consultorioId, personaId,
				ThreadLocalRandom.current().nextInt(1, 99_999),
				new OperatingActor(cuentaId, false, organizationId, consultorioId));
	}

	private long insertar(String insert, String select, Object[] insertArgs, Object[] selectArgs) {
		jdbc.update(insert, insertArgs);
		return jdbc.queryForObject(select, Long.class, selectArgs);
	}
}
