-- Meow Melody cloud backup storage.
-- Run this migration in the Supabase SQL Editor before enabling cloud sync.

create table if not exists public.meow_cloud_backups (
    user_id uuid primary key references auth.users(id) on delete cascade,
    revision bigint not null default 0 check (revision >= 0),
    payload jsonb not null default '{}'::jsonb,
    updated_at timestamptz not null default now()
);

alter table public.meow_cloud_backups enable row level security;

drop policy if exists "Users can read their own Meow cloud backup" on public.meow_cloud_backups;
create policy "Users can read their own Meow cloud backup"
    on public.meow_cloud_backups for select
    to authenticated
    using (auth.uid() = user_id);

drop policy if exists "Users can insert their own Meow cloud backup" on public.meow_cloud_backups;
create policy "Users can insert their own Meow cloud backup"
    on public.meow_cloud_backups for insert
    to authenticated
    with check (auth.uid() = user_id);

drop policy if exists "Users can update their own Meow cloud backup" on public.meow_cloud_backups;
create policy "Users can update their own Meow cloud backup"
    on public.meow_cloud_backups for update
    to authenticated
    using (auth.uid() = user_id)
    with check (auth.uid() = user_id);

create or replace function public.save_meow_cloud_backup(
    p_expected_revision bigint,
    p_payload jsonb
)
returns jsonb
language plpgsql
security invoker
set search_path = public
as $$
declare
    current_revision bigint;
    next_revision bigint;
    saved_at timestamptz;
    owner_id uuid := auth.uid();
begin
    if owner_id is null then
        raise exception 'Authentication required' using errcode = '42501';
    end if;
    if p_expected_revision is null or p_expected_revision < 0 then
        raise exception 'Invalid expected revision' using errcode = '22023';
    end if;
    if p_payload is null or jsonb_typeof(p_payload) <> 'object' then
        raise exception 'Payload must be a JSON object' using errcode = '22023';
    end if;

    insert into public.meow_cloud_backups(user_id, revision, payload)
    values (owner_id, 0, '{}'::jsonb)
    on conflict (user_id) do nothing;

    select revision into current_revision
    from public.meow_cloud_backups
    where user_id = owner_id
    for update;

    if current_revision <> p_expected_revision then
        return jsonb_build_object(
            'conflict', true,
            'revision', current_revision
        );
    end if;

    next_revision := current_revision + 1;
    saved_at := now();

    update public.meow_cloud_backups
    set revision = next_revision,
        payload = p_payload,
        updated_at = saved_at
    where user_id = owner_id;

    return jsonb_build_object(
        'conflict', false,
        'revision', next_revision,
        'updated_at', saved_at
    );
end;
$$;

revoke all on function public.save_meow_cloud_backup(bigint, jsonb) from public;
grant execute on function public.save_meow_cloud_backup(bigint, jsonb) to authenticated;
grant select, insert, update on public.meow_cloud_backups to authenticated;
