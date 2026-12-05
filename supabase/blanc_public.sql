-- Blanc public server list. Run once in the Supabase SQL Editor (after blanc_cloud.sql).
alter table public.blanc_names add column if not exists listed boolean not null default false;
alter table public.blanc_names add column if not exists last_seen timestamptz not null default now();

-- Same as before, but every publish also counts as a heartbeat.
create or replace function public.blanc_publish(p_name text, p_token text, p_address text)
returns text language plpgsql security definer set search_path = public as $$
declare
  h text := encode(sha256(convert_to(p_token, 'utf8')), 'hex');
  r public.blanc_names;
begin
  if p_name !~ '^[a-z0-9-]{3,24}$' or length(coalesce(p_token, '')) < 16 or length(coalesce(p_address, '')) > 200 then
    return 'bad';
  end if;
  select * into r from public.blanc_names where name = p_name;
  if not found then
    insert into public.blanc_names(name, token_hash, address) values (p_name, h, p_address);
    return 'claimed';
  elsif r.token_hash = h then
    update public.blanc_names set address = p_address, updated_at = now(), last_seen = now() where name = p_name;
    return 'ok';
  end if;
  return 'taken';
end $$;

create or replace function public.blanc_set_listed(p_name text, p_token text, p_listed boolean)
returns text language plpgsql security definer set search_path = public as $$
declare h text := encode(sha256(convert_to(p_token, 'utf8')), 'hex');
begin
  update public.blanc_names set listed = p_listed where name = p_name and token_hash = h;
  if found then return 'ok'; end if;
  return 'no';
end $$;

-- Only servers that opted in and sent a heartbeat in the last 10 minutes; newest first, max 30.
create or replace function public.blanc_list()
returns table(name text, address text) language sql security definer set search_path = public stable as $$
  select name, address from public.blanc_names
  where listed and address <> '' and last_seen > now() - interval '10 minutes'
  order by last_seen desc limit 30;
$$;

revoke all on function public.blanc_set_listed(text, text, boolean) from public;
revoke all on function public.blanc_list() from public;
grant execute on function public.blanc_set_listed(text, text, boolean) to anon, authenticated;
grant execute on function public.blanc_list() to anon, authenticated;
