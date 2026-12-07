-- Tipo de cambio traido de internet (06/12/2026, pedido del usuario).
--
-- Hasta aca la plataforma lo cargaba a mano. Ahora el backend consulta el dolar oficial del Banco
-- Nacion (venta) en dolarapi.com cada pocas horas y, si cambio, inserta uno nuevo; la consola
-- suma un boton para traerlo en el momento. La carga manual sigue.
--
-- Un tipo de cambio automatico no tiene cuenta que lo cargue: cargado_por pasa a ser opcional y
-- origen dice de donde salio. Los ya cargados son todos MANUAL.
--
-- V78 a V80 las toman api #260, #264 y #265 (07/12/2026).

ALTER TABLE tipo_de_cambio
    ALTER COLUMN cargado_por DROP NOT NULL;

ALTER TABLE tipo_de_cambio
    ADD COLUMN origen varchar(20) DEFAULT 'MANUAL' NOT NULL;

ALTER TABLE tipo_de_cambio
    ADD CONSTRAINT ck_tipo_de_cambio_origen CHECK (origen IN ('MANUAL', 'AUTOMATICO'));

-- Uno manual siempre tiene quien lo cargo.
ALTER TABLE tipo_de_cambio
    ADD CONSTRAINT ck_tipo_de_cambio_manual_con_cuenta CHECK (origen <> 'MANUAL' OR cargado_por IS NOT NULL);
