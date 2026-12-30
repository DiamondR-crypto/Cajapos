-- Numero de control compartido entre cajas.
--
-- Una fila por cuenta + serie + sucursal + tipo de documento, con el ultimo numero
-- reservado y el ultimo confirmado. La reserva es atomica: el incremento y la lectura
-- pasan en una sola sentencia, asi dos cajas pidiendo a la vez nunca sacan el mismo
-- numero. No toca ninguna tabla existente.
--
-- Para aplicarlo: Supabase -> SQL Editor -> pegar y ejecutar.

create table if not exists public."pos_fiscal_numeros" (
  "ownerEmail" text not null,
  "serie" text not null default '',
  "sucursal" text not null default '',
  "tipoDocumento" text not null default '01',
  "ultimoReservado" bigint not null default 0,
  "ultimoUsado" bigint not null default 0,
  "updatedAt" timestamp with time zone not null default now(),
  primary key ("ownerEmail", "serie", "sucursal", "tipoDocumento")
);

-- Misma politica que el resto de las tablas pos_*: cada cuenta ve solo lo suyo.
alter table public."pos_fiscal_numeros" enable row level security;
revoke all on public."pos_fiscal_numeros" from anon;
drop policy if exists "dueno_lee_y_escribe" on public."pos_fiscal_numeros";
create policy "dueno_lee_y_escribe" on public."pos_fiscal_numeros"
  for all to authenticated
  using (lower("ownerEmail") = lower(auth.jwt() ->> 'email'))
  with check (lower("ownerEmail") = lower(auth.jwt() ->> 'email'));

-- Reserva atomica: devuelve el siguiente numero y lo deja marcado como reservado.
-- p_desde es el arranque configurado a mano en Ajustes (0 = no aplica): si es mayor
-- que lo ya reservado, la numeracion salta hasta ahi.
create or replace function public.pos_reservar_numero_control(
  p_serie text default '',
  p_sucursal text default '',
  p_tipo_documento text default '01',
  p_desde bigint default 0
) returns bigint
language plpgsql
security invoker
set search_path = public
as $$
declare
  v_owner text := lower(coalesce(auth.jwt() ->> 'email', ''));
  v_numero bigint;
begin
  if v_owner = '' then
    raise exception 'Sin sesion de Supabase' using errcode = '42501';
  end if;
  insert into public."pos_fiscal_numeros" as t (
    "ownerEmail", "serie", "sucursal", "tipoDocumento", "ultimoReservado"
  ) values (
    v_owner,
    coalesce(p_serie, ''),
    coalesce(p_sucursal, ''),
    coalesce(p_tipo_documento, '01'),
    greatest(coalesce(p_desde, 0), 0) + 1
  )
  on conflict ("ownerEmail", "serie", "sucursal", "tipoDocumento") do update
    set "ultimoReservado" = greatest(t."ultimoReservado", coalesce(p_desde, 0)) + 1,
        "updatedAt" = now()
  returning t."ultimoReservado" into v_numero;
  return v_numero;
end;
$$;

-- Marca el numero como emitido. No vuelve atras nunca.
create or replace function public.pos_confirmar_numero_control(
  p_numero bigint,
  p_serie text default '',
  p_sucursal text default '',
  p_tipo_documento text default '01'
) returns bigint
language plpgsql
security invoker
set search_path = public
as $$
declare
  v_owner text := lower(coalesce(auth.jwt() ->> 'email', ''));
  v_usado bigint;
begin
  update public."pos_fiscal_numeros" as t
     set "ultimoUsado" = greatest(t."ultimoUsado", p_numero),
         "updatedAt" = now()
   where t."ownerEmail" = v_owner
     and t."serie" = coalesce(p_serie, '')
     and t."sucursal" = coalesce(p_sucursal, '')
     and t."tipoDocumento" = coalesce(p_tipo_documento, '01')
  returning t."ultimoUsado" into v_usado;
  return v_usado;
end;
$$;

-- Suelta un numero reservado que no se llego a emitir (fallo que no fue duplicado).
-- Solo lo suelta si sigue siendo el ultimo reservado: si otra caja ya tomo uno
-- posterior, el numero queda quemado y no se reusa.
create or replace function public.pos_devolver_numero_control(
  p_numero bigint,
  p_serie text default '',
  p_sucursal text default '',
  p_tipo_documento text default '01'
) returns bigint
language plpgsql
security invoker
set search_path = public
as $$
declare
  v_owner text := lower(coalesce(auth.jwt() ->> 'email', ''));
  v_libre bigint;
begin
  update public."pos_fiscal_numeros" as t
     set "ultimoReservado" = greatest(t."ultimoUsado", t."ultimoReservado" - 1),
         "updatedAt" = now()
   where t."ownerEmail" = v_owner
     and t."serie" = coalesce(p_serie, '')
     and t."sucursal" = coalesce(p_sucursal, '')
     and t."tipoDocumento" = coalesce(p_tipo_documento, '01')
     and t."ultimoReservado" = p_numero
  returning t."ultimoReservado" into v_libre;
  return v_libre;
end;
$$;

grant execute on function public.pos_reservar_numero_control(text, text, text, bigint) to authenticated;
grant execute on function public.pos_confirmar_numero_control(bigint, text, text, text) to authenticated;
grant execute on function public.pos_devolver_numero_control(bigint, text, text, text) to authenticated;
