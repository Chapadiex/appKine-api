---
id: evolucion-del-paciente
titulo: Evolución del paciente
grupo: Pacientes
rutas: ["/historia-clinica/personas/:personaId/evolucion"]
permisos: [hc:read]
servicio: KINESIOLOGIA
relacionadas: [historias-clinicas, caso-clinico, atencion, ficha-de-la-persona, glosario]
palabras: [evolución, cómo viene, dolor, EVA, mediciones, medidas, sesión por sesión, tratamientos aplicados, comparar episodios, historial completo, para hoy, reevaluar, lo que refiere el paciente]
---

## Para qué sirve

La pestaña **Evolución** de la ficha del paciente muestra cómo viene en cada problema: el dolor,
las medidas, lo que refiere en cada sesión y qué se le aplicó. Arriba está lo que se mira antes de
atender; **Todas las medidas** se despliega al reevaluar o informar, y **Historial completo** reúne
todos sus casos.

> [!importante]
> La pantalla describe lo registrado en las sesiones: no indica tratamientos ni prueba qué causó un
> cambio. Cada lectura queda registrada, igual que la historia clínica.

## Tareas

### Entrar a la evolución

1. Abrí la ficha del paciente desde **Pacientes**, o su historia clínica.
2. Tocá la pestaña **Evolución**, al lado de **Historia clínica**.

Si no atendés a esta persona en tu sede, primero te pide el motivo del acceso y tocás **Ver la
evolución**. El motivo vale para toda la visita: la historia, sus casos y la evolución.

### Leer lo de hoy

La franja **Para hoy** resume en una línea la tendencia del dolor, en qué sesión del plan está, las
autorizaciones que quedan, si toca reevaluar y el turno de hoy. Solo va en ámbar, con
:icono[advertencia]:, lo que pide hacer algo.

### Elegir el problema

Cada botón de **Problema** es una zona y un lado (por ejemplo, **Rodilla derecha**). Primero va el
que está en tratamiento; los otros dicen el año en que se cerraron. Al tocar uno se ve su caso: el
abierto o, si no hay, el más reciente.

Debajo están el encabezado del caso (diagnóstico, fechas, sesiones, plan y objetivo) y:

- **Cómo viene**: el dolor de hoy y cómo empezó, la función, la meta principal y lo que refirió el
  paciente en las últimas sesiones. Con pocas sesiones dice «Pocos datos todavía».
- **Desde la última sesión**: qué quedó dicho, qué cambió desde entonces y hace cuánto se tomó cada
  medida. Solo en el caso que está en tratamiento.
- **Sesión por sesión**: el dolor, lo que refirió el paciente y los tratamientos de cada sesión en un
  solo gráfico. Con **Ver** elegís **Últimas 4 semanas** o **Todo el caso**.

### Ver todas las medidas

1. Tocá **Todas las medidas** para desplegarla.
2. Tocá una fila para ver las fechas de la primera y la última toma y su gráfico.

### Comparar con el episodio anterior

Si el paciente ya tuvo un caso cerrado del mismo problema, el encabezado ofrece **Caso actual** y
**Comparar con** el año de ese caso. Al compararlos se ven el dolor y las medidas de los dos
episodios, alineados por número de sesión. Tocá **Caso actual** para volver.

### Ver el historial completo

1. Tocá **Historial completo**, al final de los problemas.
2. En **Período** elegí **6 meses**, **1 año** o **Todo**.
3. Tocá un caso en la **Línea de tiempo** o en **Resumen por caso** para abrir ese problema.

## Qué significa cada estado

- **Mejora importante**: el dolor promedio de las últimas 3 sesiones bajó al menos 2 puntos y al
  menos un 30 % respecto de las 2 primeras.
- **Mejora, sin llegar a la referencia**: bajó, pero menos que eso.
- **Empeora**: subió al menos 2 puntos y un 30 %. Se marca con la palabra, no solo con el color.
- **Pocos datos todavía**: menos de 4 sesiones con dolor registrado.

## Problemas comunes

- **«La evolución no está habilitada en este centro.»**: la pestaña está apagada en esta
  instalación. La historia clínica y sus casos se siguen viendo como siempre.
- **No veo la pestaña Evolución**: hace falta el permiso para leer historias clínicas, y la persona
  tiene que ser paciente.
- **No aparece «Comparar con…»**: solo se ofrece si hay un caso cerrado anterior del mismo problema.
- **Función o Meta dicen «Sin datos cargados»**: todavía no se cargaron esas medidas en el caso.
