-- La tasa BCV del perfil de la empresa ya no arranca en 1.
--
-- Con `default 1` una fila creada sin tasa publicaba 1,00 Bs por dolar: la web y la tienda
-- mostraban esa tasa como si fuera la del BCV, y un dolar valia un bolivar. Ahora el default es 0,
-- que significa "sin tasa todavia" y se muestra asi, no como un numero.
--
-- No se tocan las filas existentes: las que ya tienen 1 se revisan aparte, con el dueno.
alter table public."pos_company_profiles"
  alter column "bcvRate" set default 0;
