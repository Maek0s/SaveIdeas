-- Notebook synchronization: one item table, one version counter per account and
-- the function through which every write goes.
begin;

create table public.items (
    owner uuid not null references auth.users (id) on delete cascade,
    kind text not null check (kind in ('idea', 'project', 'category')),
    id text not null check (char_length(id) between 1 and 64),
    version bigint not null,
    format int not null check (format > 0),
    deleted boolean not null,
    data jsonb,
    primary key (owner, kind, id)
);

-- Last version handed out to each account.
create table public.sync_counters (
    owner uuid primary key references auth.users (id) on delete cascade,
    value bigint not null
);

alter table public.items enable row level security;
alter table public.sync_counters enable row level security;

revoke all on table public.items, public.sync_counters from public, anon, authenticated;
grant select on table public.items to authenticated;

create policy items_select_own on public.items
    for select to authenticated
    using (owner = (select auth.uid()));

-- Saves the changes made from the stored version of each item (base 0 when
-- there is none) and ignores the rest. Returns everything after p_after plus the
-- stored state of every item sent, so a device can see what was not accepted.
-- An invalid request raises an error and saves nothing.
create function public.sync_items(p_changes jsonb default '[]', p_after bigint default 0)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    account uuid := auth.uid();
    latest bigint;
    change jsonb;
    accepted boolean;
    response jsonb;
begin
    if account is null then
        raise exception 'not signed in' using errcode = '42501';
    end if;

    -- Lock the account's counter before reading anything: two calls then run one
    -- after the other, and no change can appear behind a cursor already returned.
    insert into public.sync_counters (owner, value) values (account, 0)
        on conflict (owner) do nothing;
    select c.value into latest from public.sync_counters c where c.owner = account for update;

    if p_after is null or p_after < 0
        or p_changes is null or jsonb_typeof(p_changes) <> 'array' then
        raise exception 'invalid';
    end if;
    if p_after > latest then
        raise exception 'cursor ahead';
    end if;
    if jsonb_array_length(p_changes) > 100
        or (select count(*) <> count(distinct (e -> 'kind', e -> 'id'))
            from jsonb_array_elements(p_changes) e) then
        raise exception 'invalid';
    end if;

    for change in select * from jsonb_array_elements(p_changes) loop
        -- A missing field makes jsonb_typeof null, hence "is distinct from".
        if jsonb_typeof(change -> 'kind') is distinct from 'string'
            or change ->> 'kind' not in ('idea', 'project', 'category')
            or jsonb_typeof(change -> 'id') is distinct from 'string'
            or char_length(change ->> 'id') not between 1 and 64
            or jsonb_typeof(change -> 'base') is distinct from 'number'
            or jsonb_typeof(change -> 'format') is distinct from 'number'
            or jsonb_typeof(change -> 'deleted') is distinct from 'boolean' then
            raise exception 'invalid';
        end if;
        if (change ->> 'base')::numeric < 0
            or (change ->> 'base')::numeric % 1 <> 0
            or (change ->> 'format')::numeric not between 1 and 2147483647
            or (change ->> 'format')::numeric % 1 <> 0 then
            raise exception 'invalid';
        end if;
        if not (change ->> 'deleted')::boolean
            and (jsonb_typeof(change -> 'data') is distinct from 'object'
                or octet_length((change -> 'data')::text) > 262144) then
            raise exception 'invalid';
        end if;

        accepted := (change ->> 'base')::numeric = coalesce(
            (select i.version from public.items i
             where i.owner = account and i.kind = change ->> 'kind' and i.id = change ->> 'id'),
            0);
        continue when not accepted;

        latest := latest + 1;
        insert into public.items (owner, kind, id, version, format, deleted, data)
        values (
            account,
            change ->> 'kind',
            change ->> 'id',
            latest,
            (change ->> 'format')::numeric::int,
            (change ->> 'deleted')::boolean,
            case when not (change ->> 'deleted')::boolean then change -> 'data' end
        )
        on conflict (owner, kind, id) do update
            set version = excluded.version,
                format = excluded.format,
                deleted = excluded.deleted,
                data = excluded.data;
    end loop;

    update public.sync_counters c set value = latest
        where c.owner = account and c.value <> latest;

    select jsonb_build_object(
        'items', coalesce(jsonb_agg(jsonb_build_object(
            'kind', i.kind,
            'id', i.id,
            'version', i.version,
            'format', i.format,
            'deleted', i.deleted,
            'data', i.data
        ) order by i.version), '[]'),
        'cursor', latest)
    into response
    from public.items i
    where i.owner = account
        and (i.version > p_after or exists (
            select 1 from jsonb_array_elements(p_changes) e
            where e ->> 'kind' = i.kind and e ->> 'id' = i.id));

    return response;
end;
$$;

revoke all on function public.sync_items(jsonb, bigint) from public, anon, authenticated;
grant execute on function public.sync_items(jsonb, bigint) to authenticated;

commit;
