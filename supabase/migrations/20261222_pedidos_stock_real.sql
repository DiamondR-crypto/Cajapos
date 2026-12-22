-- Catalogo Cajapos: el pedido mueve el stock real del POS y la anulacion lo devuelve.
-- Requiere la tabla productos.origen_id (id del producto en el POS) ya poblada.

-- ---------------------------------------------------------------------------
-- 1) Un solo lugar que mueve el stock: p_signo = -1 descuenta, +1 devuelve.
-- ---------------------------------------------------------------------------
create or replace function public.catalogo_mover_stock(
  p_negocio_id uuid,
  p_detalle jsonb,
  p_signo integer
) returns void
language plpgsql
security definer
set search_path to 'public'
as $mover$
declare
  v_item jsonb; v_var uuid; v_prod uuid; v_cant integer;
  v_origen text; v_email text;
begin
  select coalesce(nullif(lower(n.pos_email), ''), lower(u.email)) into v_email
    from public.negocios n
    left join auth.users u on u.id = n.dueno
   where n.id = p_negocio_id;

  for v_item in select * from jsonb_array_elements(coalesce(p_detalle, '[]'::jsonb)) loop
    v_cant := greatest(0, coalesce((v_item ->> 'cantidad')::integer, 0));
    if v_cant = 0 then continue; end if;

    begin
      v_var := nullif(v_item ->> 'variante_id', '')::uuid;
    exception when others then
      v_var := null;
    end;

    if v_var is not null then
      update public.producto_variantes
         set existencia = greatest(0, coalesce(existencia, 0) + (p_signo * v_cant))
       where id = v_var and negocio_id = p_negocio_id;
    else
      begin
        v_prod := nullif(v_item ->> 'producto_id', '')::uuid;
      exception when others then
        v_prod := null;
      end;

      if v_prod is not null then
        select p.origen_id into v_origen
          from public.productos p
         where p.id = v_prod and p.negocio_id = p_negocio_id;

        -- Productos cargados a mano en el panel: existencia propia del catalogo.
        update public.productos
           set existencia = greatest(0, existencia + (p_signo * v_cant))
         where id = v_prod and negocio_id = p_negocio_id and existencia is not null;

        -- Productos que vienen del POS: se mueve el stock real.
        if v_origen is not null and v_email is not null then
          update public.pos_products pp
             set stock = greatest(0, coalesce(pp.stock, 0) + (p_signo * v_cant))
           where lower(pp."ownerEmail") = v_email
             and lower(regexp_replace(pp.id, '^p:', '')) = lower(regexp_replace(v_origen, '^p:', ''));
        end if;
      end if;
    end if;
  end loop;
end;
$mover$;

-- ---------------------------------------------------------------------------
-- 2) registrar_pedido usa el helper (descuenta al confirmar el pedido).
-- ---------------------------------------------------------------------------
create or replace function public.registrar_pedido(
  p_negocio_id uuid,
  p_detalle jsonb,
  p_total numeric,
  p_nota text default null,
  p_estado text default 'pendiente',
  p_telefono text default null,
  p_nombre text default null,
  p_cedula text default null,
  p_metodo_pago text default null,
  p_correo text default null,
  p_descuento_pct numeric default 0,
  p_descuento_usd numeric default 0
) returns uuid
language plpgsql security definer set search_path to 'public'
as $function$
declare
  v_id uuid; v_pub boolean;
  v_nombre text; v_cedula text; v_pago text; v_nota text;
  v_parts text[]; v_i integer; v_part text;
  v_det jsonb := '[]'::jsonb; v_elem jsonb; v_origen text;
  v_precio numeric; v_oferta numeric; v_cant integer; v_total numeric := 0;
begin
  select publicado into v_pub from public.negocios where id = p_negocio_id;
  if v_pub is not true then
    raise exception 'La tienda no esta disponible' using errcode = '42501';
  end if;

  v_nota := nullif(btrim(coalesce(p_nota, '')), '');
  v_nombre := nullif(btrim(coalesce(p_nombre, '')), '');
  v_cedula := nullif(btrim(coalesce(p_cedula, '')), '');
  v_pago := nullif(btrim(coalesce(p_metodo_pago, '')), '');

  -- La tienda actual manda nombre, whatsapp, cedula, pago y nota dentro de la nota,
  -- separados por " · ". Se separan aca para guardarlos en sus columnas, sin
  -- obligar a cambiar la tienda. Si la tienda los manda por parametro, esos ganan.
  if v_nota is not null and (v_nombre is null or v_cedula is null or v_pago is null) then
    v_parts := string_to_array(v_nota, ' · ');
    v_i := 1;
    while v_i <= coalesce(array_length(v_parts, 1), 0) loop
      v_part := btrim(v_parts[v_i]);
      if v_part <> '' then
        if v_nombre is null and v_i = 1 then
          v_nombre := v_part;
        elsif v_cedula is null and v_part ~* '^(v|e|j|g|p|c)[- ]?[0-9]' then
          v_cedula := v_part;
        elsif v_pago is null and v_part ~* '(efectivo|pago m[oó]vil|transferencia|punto de venta|punto|divisa|zelle|cashea|tarjeta|pago)' then
          v_pago := v_part;
        end if;
      end if;
      v_i := v_i + 1;
    end loop;
  end if;

  -- El precio que se congela en el pedido es el del inventario en ese momento.
  -- Para productos que vienen del POS se toma pos_products."priceUsd"; si el
  -- catalogo tiene oferta propia, se respeta el precio que mando la tienda.
  for v_elem in select * from jsonb_array_elements(coalesce(p_detalle, '[]'::jsonb)) loop
    v_origen := nullif(v_elem ->> 'origen_id', '');
    if v_origen is not null then
      select coalesce(pp."priceUsd", 0) into v_precio
        from public.pos_products pp
        join auth.users u on lower(u.email) = lower(pp."ownerEmail")
        join public.negocios n on n.dueno = u.id
       where pp.id = v_origen and n.id = p_negocio_id
       limit 1;

      select coalesce(p.oferta_precio, 0) into v_oferta
        from public.productos p
       where p.negocio_id = p_negocio_id and p.origen_id = v_origen
       limit 1;

      if coalesce(v_precio, 0) > 0 and coalesce(v_oferta, 0) = 0 then
        v_elem := v_elem || jsonb_build_object('precio', v_precio);
      end if;
    end if;
    v_cant := greatest(0, coalesce((v_elem ->> 'cantidad')::integer, 0));
    v_total := v_total + (coalesce((v_elem ->> 'precio')::numeric, 0) * v_cant);
    v_det := v_det || jsonb_build_array(v_elem);
  end loop;

  if jsonb_array_length(v_det) > 0 then
    p_detalle := v_det;
    -- El total es la suma de las lineas menos el descuento por pago en divisas.
    p_total := round(v_total - greatest(0, coalesce(p_descuento_usd, 0)), 2);
  end if;

  insert into public.pedidos (
    negocio_id, detalle, total, nota, estado, telefono,
    nombre, cedula, metodo_pago, correo, descuento_pct, descuento_usd
  ) values (
    p_negocio_id,
    coalesce(p_detalle, '[]'::jsonb),
    coalesce(p_total, 0),
    p_nota,
    coalesce(nullif(p_estado, ''), 'pendiente'),
    nullif(regexp_replace(coalesce(p_telefono, ''), '\D', '', 'g'), ''),
    coalesce(v_nombre, ''),
    coalesce(v_cedula, ''),
    coalesce(v_pago, ''),
    coalesce(nullif(btrim(coalesce(p_correo, '')), ''), ''),
    coalesce(p_descuento_pct, 0),
    coalesce(p_descuento_usd, 0)
  ) returning id into v_id;

  perform public.catalogo_mover_stock(p_negocio_id, p_detalle, -1);

  return v_id;
end;
$function$;

revoke all on function public.registrar_pedido(uuid, jsonb, numeric, text, text, text, text, text, text, text, numeric, numeric) from public;
grant execute on function public.registrar_pedido(uuid, jsonb, numeric, text, text, text, text, text, text, text, numeric, numeric) to anon, authenticated;

-- ---------------------------------------------------------------------------
-- 3) Anular un pedido devuelve el stock (una sola vez por pedido).
-- ---------------------------------------------------------------------------
create or replace function public.pedidos_stock_al_anular()
returns trigger
language plpgsql
security definer
set search_path to 'public'
as $anular$
begin
  if upper(coalesce(new.estado, '')) = 'ANULADO'
     and upper(coalesce(old.estado, '')) <> 'ANULADO' then
    perform public.catalogo_mover_stock(new.negocio_id, new.detalle, 1);
  end if;
  return new;
end;
$anular$;

drop trigger if exists pedidos_stock_al_anular on public.pedidos;
create trigger pedidos_stock_al_anular
  after update of estado on public.pedidos
  for each row execute function public.pedidos_stock_al_anular();
