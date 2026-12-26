-- Blanc Remote Panel: control the servers hosted by the Blanc Launcher on a phone from the website.
-- Run once in the Supabase SQL editor. Nothing here is readable without the device key, and the
-- key itself is never stored (only its SHA-256).

create table if not exists blanc_devices (
  key_hash   text primary key,
  state      jsonb not null default '{}'::jsonb,
  console    text not null default '',
  watch      text not null default '',
  viewed_at  timestamptz not null default 'epoch',
  updated_at timestamptz not null default now(),
  created_at timestamptz not null default now()
);
create table if not exists blanc_cmds (
  id         bigserial primary key,
  key_hash   text not null,
  cmd        jsonb not null,
  created_at timestamptz not null default now()
);
create index if not exists blanc_cmds_key on blanc_cmds (key_hash, id);
alter table blanc_devices enable row level security;
alter table blanc_cmds enable row level security;

create or replace function blanc_hash(p text) returns text language sql immutable as
$$ select encode(sha256(convert_to(p, 'utf8')), 'hex') $$;

-- Phone: publish state and console; learn which server the panel is watching and whether anyone is looking.
create or replace function blanc_dev_push(p_key text, p_state jsonb, p_console text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare h text; w text; v timestamptz;
begin
  if p_key is null or length(p_key) < 20 or length(p_key) > 64 then return null; end if;
  if length(p_state::text) > 400000 then return null; end if;
  h := blanc_hash(p_key);
  insert into blanc_devices (key_hash, state, console) values (h, p_state, left(coalesce(p_console, ''), 60000))
  on conflict (key_hash) do update set state = excluded.state, console = excluded.console, updated_at = now();
  select watch, viewed_at into w, v from blanc_devices where key_hash = h;
  delete from blanc_cmds where created_at < now() - interval '1 day';
  return jsonb_build_object('watch', w, 'active', v > now() - interval '40 seconds');
end $$;

-- Phone: take the waiting commands (oldest first).
create or replace function blanc_dev_pull(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare h text; r jsonb;
begin
  if p_key is null or length(p_key) < 20 or length(p_key) > 64 then return '[]'::jsonb; end if;
  h := blanc_hash(p_key);
  with d as (delete from blanc_cmds where key_hash = h returning id, cmd)
  select coalesce(jsonb_agg(cmd order by id), '[]'::jsonb) into r from d;
  return r;
end $$;

-- Website: read the latest state and console.
create or replace function blanc_panel_get(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare h text; r jsonb;
begin
  if p_key is null or length(p_key) < 20 or length(p_key) > 64 then return null; end if;
  h := blanc_hash(p_key);
  update blanc_devices set viewed_at = now() where key_hash = h;
  select jsonb_build_object('state', state, 'console', console, 'age', extract(epoch from (now() - updated_at)), 'watch', watch)
    into r from blanc_devices where key_hash = h;
  return r;
end $$;

-- Website: queue a command for the phone.
create or replace function blanc_panel_cmd(p_key text, p_cmd jsonb) returns text
language plpgsql security definer set search_path = public as $$
declare h text; n int;
begin
  if p_key is null or length(p_key) < 20 or length(p_key) > 64 then return 'bad'; end if;
  if p_cmd is null or length(p_cmd::text) > 300000 then return 'big'; end if;
  h := blanc_hash(p_key);
  if not exists (select 1 from blanc_devices where key_hash = h) then return 'unknown'; end if;
  if p_cmd->>'t' = 'watch' then
    update blanc_devices set watch = left(coalesce(p_cmd->>'id', ''), 16), viewed_at = now() where key_hash = h;
    return 'ok';
  end if;
  select count(*) into n from blanc_cmds where key_hash = h;
  if n >= 40 then return 'busy'; end if;
  insert into blanc_cmds (key_hash, cmd) values (h, p_cmd);
  return 'ok';
end $$;

grant execute on function blanc_dev_push(text, jsonb, text), blanc_dev_pull(text), blanc_panel_get(text), blanc_panel_cmd(text, jsonb) to anon, authenticated;
