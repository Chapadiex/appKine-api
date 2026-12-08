---
id: permisos-por-rol
titulo: Permisos por rol
grupo: Configuración
rutas: ["/organizacion/permisos"]
permisos: [tenant:update]
relacionadas: [colaboradores, organizacion]
palabras: [permisos, roles, rol, secretaria, secretaría, administrativo, profesional, plantilla, accesos, qué puede hacer, habilitar, restringir]
---

## Para qué sirve

Desde esta pantalla decidís qué puede hacer cada rol en tu centro: la **secretaría** (en
**Colaboradores** aparece como **Administrativo**) y el **profesional**. Cada pantalla de la
aplicación tiene sus permisos, con una casilla para cada uno.
Lo que marques vale para todas las personas con ese rol, en todas las sedes.

AKINE trae una **plantilla por defecto** pensada para un centro típico: la secretaría da turnos,
cobra y opera la caja; el profesional atiende y escribe la historia clínica. Partís de ella y la
ajustás a cómo trabaja tu equipo.

Los dos roles ven todos los permisos, también los de **Historia clínica y atención**: vos decidís
a quién se los das y te hacés cargo. La plantilla por defecto no le da a la secretaría nada clínico.
Lo único que no se configura acá es administrar el centro y su plan.

El administrador ya tiene todo lo administrativo. La historia clínica y las atenciones las tiene
sólo si además es profesional en una sede.

## Tareas

### Cambiar lo que puede hacer un rol

1. Entrá a **Configuración → Organización** y tocá la pestaña **Permisos por rol**.
2. Arriba, en **Rol**, elegí **Secretaría** o **Profesional**.
3. A la izquierda está el árbol de pantallas, agrupadas como en el menú. Al lado de cada una ves
   cuántos permisos tiene marcados, por ejemplo **2/4**. Tocá la pantalla que querés ajustar.
4. A la derecha, marcá o desmarcá sus casillas. Si marcás un permiso que necesita otro (por
   ejemplo, **Dar, mover y cancelar turnos** necesita **Ver la agenda y los turnos**), el otro se
   marca solo; si desmarcás uno que otros necesitan, esos también se desmarcan. Con **Marcar
   todos** o **Quitar todos** cambiás la pantalla entera.
5. Repetí con las pantallas que haga falta. Las que tienen cambios sin guardar llevan un punto al
   lado del nombre.
6. Tocá **Guardar**, arriba a la derecha.

El cambio vale desde la próxima acción de cada persona. Para que su menú se actualice, tiene que
recargar la página o volver a elegir el centro.

### Descartar lo que cambiaste sin guardar

1. Mientras tenés cambios sin guardar, aparece **Descartar cambios** al lado de **Guardar**.
2. Tocalo. Las casillas vuelven a como estaban guardadas.

### Volver a la plantilla por defecto

1. Con el rol elegido en **Rol**, tocá **Volver a la plantilla por defecto**.
2. Confirmá con **Sí, volver**, o tocá **Cancelar**. Las casillas vuelven a como vienen con AKINE.

### Dar un permiso a una sola persona

La plantilla es para todo el rol. Para darle algo más a una persona puntual —por ejemplo, que una
profesional pueda dar turnos en la agenda de toda la sede— usá **Permisos adicionales** en su
ficha de **Colaboradores**.

## Qué significa cada marca

- **Plantilla por defecto**: el rol está como viene con AKINE.
- **Personalizada**: el rol tiene cambios respecto de la plantilla por defecto.
- **agregado** o **quitado**, al lado de un permiso: esa casilla está distinta de la plantilla por
  defecto.
- **N de M permisos**, arriba: cuántos permisos tiene marcados el rol en total.

## Problemas

- **"La plantilla cambió mientras la mirabas"**: otra persona guardó antes que vos. Te mostramos lo
  que quedó guardado: revisalo y, si hace falta, volvé a marcar y guardar.
- **Una persona sigue viendo una pantalla que le quitaste**: tiene que recargar la página. Aunque
  la vea, la aplicación ya no la deja hacer la acción.
- **Le quité un permiso y lo sigue teniendo**: puede tenerlo como **permiso adicional** en
  **Colaboradores**. Quitáselo ahí.
