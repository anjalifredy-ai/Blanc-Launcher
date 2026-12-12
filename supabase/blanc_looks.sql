-- Blanc looks: lets other Blanc players see your skin and animated cape in game.
-- Run once in the Supabase SQL Editor. Nothing here is secret; the table is not readable directly,
-- only through the two functions below.
create table if not exists public.blanc_looks (
  name text primary key,
  token_hash text not null,
  slim boolean not null default false,
  skin text not null default '',
  frames text not null default '',
  updated_at timestamptz not null default now()
);
alter table public.blanc_looks enable row level security;

create or replace function public.blanc_look_put(p_name text, p_token text, p_slim boolean, p_skin text, p_frames text)
returns text language plpgsql security definer set search_path = public as $$
declare
  h text := encode(sha256(convert_to(p_token, 'utf8')), 'hex');
  r public.blanc_looks;
begin
  if p_name !~ '^[A-Za-z0-9_]{2,16}$' or length(coalesce(p_token, '')) < 16
     or length(coalesce(p_skin, '')) > 60000 or length(coalesce(p_frames, '')) > 600000 then
    return 'bad';
  end if;
  select * into r from public.blanc_looks where name = lower(p_name);
  if not found then
    insert into public.blanc_looks(name, token_hash, slim, skin, frames) values (lower(p_name), h, p_slim, p_skin, p_frames);
    return 'claimed';
  elsif r.token_hash = h then
    update public.blanc_looks set slim = p_slim, skin = p_skin, frames = p_frames, updated_at = now() where name = lower(p_name);
    return 'ok';
  end if;
  return 'taken';
end $$;

-- "slim(0/1)|skin(base64 png)|frame1|frame2|..." or null
create or replace function public.blanc_look_get(p_name text)
returns text language sql security definer set search_path = public stable as $$
  select (case when slim then '1' else '0' end) || '|' || skin || case when frames <> '' then '|' || frames else '' end
  from public.blanc_looks where name = lower(p_name);
$$;

grant execute on function public.blanc_look_put(text, text, boolean, text, text) to anon, authenticated;
grant execute on function public.blanc_look_get(text) to anon, authenticated;
