package com.akine.resource.infrastructure;
import com.akine.resource.domain.Practica;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
class ResourceCatalogoDirectoryTest {
 @Test void incluye_practica_historica_y_excluye_baja_anterior_y_ventana_posterior() {
  var repo = mock(PracticaRepository.class);
  var vieja = mock(Practica.class); var baja = mock(Practica.class); var futura = mock(Practica.class);
  var desde = Instant.parse("2024-01-01T00:00:00Z"); var hasta = Instant.parse("2024-02-01T00:00:00Z");
  when(vieja.getValidFrom()).thenReturn(Instant.EPOCH); when(vieja.getValidUntil()).thenReturn(hasta);
  when(vieja.getDeletedAt()).thenReturn(hasta); when(vieja.getId()).thenReturn(1L);
  when(baja.getValidFrom()).thenReturn(Instant.EPOCH); when(baja.getDeletedAt()).thenReturn(desde);
  when(futura.getValidFrom()).thenReturn(hasta);
  when(repo.buscar(any(), eq("%"), eq(-1), eq(-1L))).thenReturn(List.of(vieja, baja, futura));
  var directorio = new ResourceCatalogoDirectory(mock(EspecialidadRepository.class), repo, mock(NomencladorItemRepository.class));
  assertThat(directorio.practicasEnPeriodo(7L, desde, hasta)).extracting("id").containsExactly(1L);
 }
}
