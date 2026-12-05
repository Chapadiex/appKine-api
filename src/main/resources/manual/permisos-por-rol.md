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

Desde esta pantalla decidís qué puede hacer cada rol en tu centro: la **secretaría** y el
**profesional**. Cada pantalla de la aplicación tiene sus permisos, con una casilla para cada uno.
Lo que marques vale para todas las personas con ese rol, en todas las sedes.

AKINE trae una **plantilla por defecto** pensada para un centro típico: la secretaría da turnos,
cobra y opera la caja; el profesional atiende y escribe la historia clínica. Partís de ella y la
ajustás a cómo trabaja tu equipo.

Los dos roles ven todos los permisos, también los de **Historia clínica y atención**: vos decidís
a quién se los das y te hacés cargo. La plantilla por defecto no le da a la secretaría nada clínico.
Lo único que no se configura acá es el plan del centro, que lo maneja AKINE.

El administrador ya tiene todo lo administrativo. La historia clínica y las atenciones las tiene
sólo si además es profesional en una sede.

## Tareas

### Cambiar lo que puede hacer un rol

1. Entrá a **Configuración → Organización** y tocá la pestaña **Permisos por rol**.
2. Elegí el rol: **Secretaría** o **Profesional**.
3. Marcá o desmarcá las casillas de cada pantalla. Si marcás un permiso que necesita otro (por
   ejemplo, **Dar, mover y cancelar turnos** necesita **Ver la agenda y los turnos**), el otro se
   marca solo; si desmarcás uno que otros necesitan, esos también se desmarcan.
4. Tocá **Guardar**.

El cambio vale desde la próxima acción de cada persona. Para que su menú se actualice, tiene que
recargar la página o volver a elegir el centro.

### Volver a la plantilla por defecto

1. En el rol que querés restablecer, tocá **Volver a la plantilla por defecto**.
2. Confirmá. Las casillas vuelven a como vienen con AKINE.

### Dar un permiso a una sola persona

La plantilla es para todo el rol. Para darle algo más a una persona puntual —por ejemplo, que una
profesional pueda dar turnos en la agenda de toda la sede— usá **Permisos adicionales** en su
ficha de **Colaboradores**.

## Qué significa cada marca

- **Por defecto**: la casilla viene así en la plantilla de AKINE.
- **Personalizada**: el rol tiene cambios respecto de la plantilla por defecto.

## Problemas

- **"Otra persona cambió la plantilla mientras la mirabas"**: te mostramos lo que quedó guardado.
  Revisalo y, si hace falta, volvé a marcar y guardar.
- **Una persona sigue viendo una pantalla que le quitaste**: tiene que recargar la página. Aunque
  la vea, la aplicación ya no la deja hacer la acción.
- **Le quité un permiso y lo sigue teniendo**: puede tenerlo como **permiso adicional** en
  **Colaboradores**. Quitáselo ahí.
