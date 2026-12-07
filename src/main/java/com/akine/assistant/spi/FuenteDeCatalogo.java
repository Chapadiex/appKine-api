package com.akine.assistant.spi;

import java.util.List;
import java.util.Map;

/** Lectura de catálogo implementada por el módulo dueño del dato. */
public interface FuenteDeCatalogo {
 String tipo();
 List<Map<String,Object>> buscar(ActorDelAsistente actor, String texto, ContextoDeConsulta contexto);
}
