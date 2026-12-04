-- Blanc Cloud names: a stable "name.blanc" that always points at a realm's latest address.
-- Run this once in the Supabase SQL Editor.
create table if not exists public.blanc_names (
  name text primary key check (name ~ '^[a-z0-9-]{3,24}$'),
  token_hash text not null,
  address text not null default '',
  updated_at timestamptz not null default now()
);
alter table public.blanc_names enable row level security;
-- No policies on purpose: the app can only use the two functions below, never read the table or the owner tokens.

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
    update public.blanc_names set address = p_address, updated_at = now() where name = p_name;
    return 'ok';
  end if;
  return 'taken';
end $$;

create or replace function public.blanc_resolve(p_name text)
returns text language sql security definer set search_path = public stable as $$
  select address from public.blanc_names where name = lower(p_name) and address <> '';
$$;

revoke all on function public.blanc_publish(text, text, text) from public;
revoke all on function public.blanc_resolve(text) from public;
grant execute on function public.blanc_publish(text, text, text) to anon, authenticated;
grant execute on function public.blanc_resolve(text) to anon, authenticated;
