-- Reinicio del contador compartido.
--
-- Deja el contador en el numero indicado para que la proxima reserva devuelva ese mismo
-- numero. Sirve cuando el contador quedo adelante de la imprenta por pruebas o por numeros
-- que se reservaron y no se usaron. No borra nada: solo mueve los dos contadores.
--
-- Para aplicarlo: Supabase -> SQL Editor -> pegar y ejecutar.

create or replace function public.pos_reiniciar_numero_control(
  p_desde bigint,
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
  v_quedo bigint;
begin
  if v_owner = '' then
    raise exception 'Sin sesion de Supabase' using errcode = '42501';
  end if;
  if coalesce(p_desde, 0) < 1 then
    raise exception 'El numero de reinicio tiene que ser mayor que cero' using errcode = '22023';
  end if;
  insert into public."pos_fiscal_numeros" as t (
    "ownerEmail", "serie", "sucursal", "tipoDocumento", "ultimoReservado", "ultimoUsado"
  ) values (
    v_owner, coalesce(p_serie, ''), coalesce(p_sucursal, ''), coalesce(p_tipo_documento, '01'),
    p_desde - 1, 0
  )
  on conflict ("ownerEmail", "serie", "sucursal", "tipoDocumento") do update
    set "ultimoReservado" = p_desde - 1,
        "ultimoUsado" = least(t."ultimoUsado", p_desde - 1),
        "updatedAt" = now()
  returning t."ultimoReservado" into v_quedo;
  return v_quedo;
end;
$$;

grant execute on function public.pos_reiniciar_numero_control(bigint, text, text, text) to authenticated;
