package com.akine.organization.api;

import java.time.Instant;

import com.akine.organization.application.ArcaPruebaView;
import com.akine.organization.application.ArcaService;
import com.akine.organization.application.ArcaView;
import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.CampoInvalidoException;
import com.akine.organization.application.EstadoArca;
import com.akine.organization.spi.AmbienteArca;
import com.akine.organization.spi.CondicionIva;
import com.akine.platform.spi.tenant.TenantContextHolder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Capa HTTP de ARCA: el centro edita con {@code tenant:update}, la plataforma por su ruta, la
 * clave nunca sale, y una prueba fallida es 200.
 */
@WebMvcTest({ArcaController.class, PlatformArcaController.class})
@Import(ApiSliceSecurityConfig.class)
class ArcaControllerTest {

	private static final String URL = "/api/v1/organizations/7/arca";
	private static final String URL_PLATAFORMA = "/api/v1/platform/organizations/7/arca";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private ArcaService servicio;

	@MockitoBean
	private AuthorizationGuard authorizationGuard;

	@MockitoBean
	private TenantContextHolder tenantContextHolder;

	private static ArcaView lista(long version) {
		return new ArcaView(7L, version, EstadoArca.LISTA, AmbienteArca.SIMULADO, "20123456786",
				CondicionIva.MONOTRIBUTO, 1, "20123456786", null, null, false, null, null, null, false);
	}

	@Test
	@DisplayName("Leer exige editar la organizacion y trae la letra del comprobante")
	void lectura() throws Exception {
		given(servicio.ver(7L)).willReturn(lista(2L));

		mockMvc.perform(get(URL).with(ApiActors.miembro(42L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("LISTA"))
				.andExpect(jsonPath("$.letraComprobante").value("C"))
				.andExpect(jsonPath("$.clavePrivadaCifrada").doesNotExist());

		verify(authorizationGuard).requireOrgDataEditor(eq(42L), eq(7L), any(), anyBoolean());
	}

	@Test
	@DisplayName("Guardar pasa datos, version y actor")
	void actualizar() throws Exception {
		given(servicio.actualizar(7L, "20-12345678-6", CondicionIva.MONOTRIBUTO, 1, AmbienteArca.SIMULADO, null, 0L, 42L))
				.willReturn(lista(1L));

		mockMvc.perform(put(URL).with(ApiActors.miembro(42L)).contentType(MediaType.APPLICATION_JSON).content("""
						{"cuit":"20-12345678-6","condicionIva":"MONOTRIBUTO","puntoVenta":1,"ambiente":"SIMULADO","version":0}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.version").value(1));
	}

	@Test
	@DisplayName("Punto de venta fuera de rango es 400 y no se guarda")
	void punto_de_venta_invalido() throws Exception {
		mockMvc.perform(put(URL).with(ApiActors.miembro(42L)).contentType(MediaType.APPLICATION_JSON).content("""
						{"cuit":"20123456786","condicionIva":"MONOTRIBUTO","puntoVenta":0,"ambiente":"SIMULADO","version":0}"""))
				.andExpect(status().isBadRequest());

		verify(servicio, never()).actualizar(anyLong(), any(), any(), any(Integer.class), any(), any(), anyLong(), any());
	}

	@Test
	@DisplayName("Un certificado que no sirve es 400 con el campo marcado")
	void certificado_invalido() throws Exception {
		willThrow(new CampoInvalidoException("certificadoPem", "El certificado esta vencido"))
				.given(servicio).cargarCertificado(anyLong(), any(), any(), anyLong(), any());

		mockMvc.perform(put(URL + "/certificado").with(ApiActors.miembro(42L))
						.contentType(MediaType.APPLICATION_JSON).content("""
								{"certificadoPem":"-----BEGIN CERTIFICATE-----","version":1}"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors.certificadoPem").value("El certificado esta vencido"));
	}

	@Test
	@DisplayName("Generar el pedido devuelve el CSR")
	void solicitar_certificado() throws Exception {
		given(servicio.solicitarCertificado(7L, 1L, 42L))
				.willReturn(new ArcaService.SolicitudDeCertificadoArca("-----BEGIN CERTIFICATE REQUEST-----", lista(2L)));

		mockMvc.perform(post(URL + "/solicitud-certificado").with(ApiActors.miembro(42L))
						.contentType(MediaType.APPLICATION_JSON).content("{\"version\":1}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.csrPem").value("-----BEGIN CERTIFICATE REQUEST-----"))
				.andExpect(jsonPath("$.arca.version").value(2));
	}

	@Test
	@DisplayName("Una prueba fallida responde 200 con la etapa")
	void prueba_fallida_es_200() throws Exception {
		given(servicio.probar(7L, 42L)).willReturn(new ArcaPruebaView(false, AmbienteArca.HOMOLOGACION, "ACCESO",
				"ARCA: certificado no emitido por AC de confianza", "Factura C", null, Instant.EPOCH, 3L));

		mockMvc.perform(post(URL + "/prueba").with(ApiActors.miembro(42L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ok").value(false))
				.andExpect(jsonPath("$.etapa").value("ACCESO"));
	}

	@Test
	@DisplayName("La plataforma usa su ruta y su permiso")
	void plataforma() throws Exception {
		given(servicio.ver(7L)).willReturn(lista(2L));

		mockMvc.perform(get(URL_PLATAFORMA).with(ApiActors.platformAdmin(1L))).andExpect(status().isOk());

		verify(authorizationGuard).requirePlatformAdmin(true);
	}

	@Test
	@DisplayName("Quien no es plataforma no entra por la ruta de plataforma")
	void plataforma_exige_rol() throws Exception {
		willThrow(new AccessDeniedException("no")).given(authorizationGuard).requirePlatformAdmin(false);

		mockMvc.perform(post(URL_PLATAFORMA + "/prueba").with(ApiActors.miembro(42L)))
				.andExpect(status().isForbidden());

		verify(servicio, never()).probar(anyLong(), any());
	}
	@Test
	@DisplayName("El centro carga el certificado y recibe la configuracion nueva")
	void cargar_certificado() throws Exception {
		given(servicio.cargarCertificado(7L, "-----BEGIN CERTIFICATE-----", null, 1L, 42L)).willReturn(lista(2L));

		mockMvc.perform(put(URL + "/certificado").with(ApiActors.miembro(42L))
						.contentType(MediaType.APPLICATION_JSON).content("""
								{"certificadoPem":"-----BEGIN CERTIFICATE-----","version":1}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.version").value(2));
	}

	@Test
	@DisplayName("La plataforma guarda los datos del centro con su cuenta como actor")
	void plataforma_actualiza() throws Exception {
		given(servicio.actualizar(7L, "20123456786", CondicionIva.MONOTRIBUTO, 3, AmbienteArca.SIMULADO, null, 1L, 1L))
				.willReturn(lista(2L));

		mockMvc.perform(put(URL_PLATAFORMA).with(ApiActors.platformAdmin(1L)).contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"cuit":"20123456786","condicionIva":"MONOTRIBUTO","puntoVenta":3,"ambiente":"SIMULADO","version":1}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.version").value(2));

		verify(authorizationGuard).requirePlatformAdmin(true);
	}

	@Test
	@DisplayName("La plataforma genera el pedido de certificado y carga el certificado")
	void plataforma_certificado() throws Exception {
		given(servicio.solicitarCertificado(7L, 1L, 1L))
				.willReturn(new ArcaService.SolicitudDeCertificadoArca("-----BEGIN CERTIFICATE REQUEST-----", lista(2L)));
		given(servicio.cargarCertificado(7L, "-----BEGIN CERTIFICATE-----", null, 2L, 1L)).willReturn(lista(3L));

		mockMvc.perform(post(URL_PLATAFORMA + "/solicitud-certificado").with(ApiActors.platformAdmin(1L))
						.contentType(MediaType.APPLICATION_JSON).content("{\"version\":1}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.csrPem").value("-----BEGIN CERTIFICATE REQUEST-----"));
		mockMvc.perform(put(URL_PLATAFORMA + "/certificado").with(ApiActors.platformAdmin(1L))
						.contentType(MediaType.APPLICATION_JSON).content("""
								{"certificadoPem":"-----BEGIN CERTIFICATE-----","version":2}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.version").value(3));
	}

	@Test
	@DisplayName("La plataforma prueba la conexion del centro")
	void plataforma_prueba() throws Exception {
		given(servicio.probar(7L, 1L)).willReturn(new ArcaPruebaView(true, AmbienteArca.SIMULADO, null,
				"Conexion correcta (simulada).", "Factura C", 0L, Instant.EPOCH, 2L));

		mockMvc.perform(post(URL_PLATAFORMA + "/prueba").with(ApiActors.platformAdmin(1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ok").value(true));
	}
}
