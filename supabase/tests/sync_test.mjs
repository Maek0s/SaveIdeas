import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { afterEach, beforeEach, test } from 'node:test';
import { PGlite } from '@electric-sql/pglite';

const migration = await readFile(
  new URL('../migrations/202612250001_sync.sql', import.meta.url),
  'utf8',
);

const userA = '00000000-0000-4000-8000-00000000000a';
const userB = '00000000-0000-4000-8000-00000000000b';

// What the migration expects from Supabase, including its default privileges:
// new tables and functions are open to anon and authenticated unless revoked.
const supabaseStub = `
  create role anon nologin;
  create role authenticated nologin;
  create schema auth;
  create table auth.users (id uuid primary key);
  create function auth.uid() returns uuid language sql stable as
    $$ select nullif(current_setting('request.jwt.claim.sub', true), '')::uuid $$;
  grant usage on schema auth, public to anon, authenticated;
  alter default privileges in schema public grant all on tables to anon, authenticated;
  alter default privileges in schema public grant execute on functions to anon, authenticated;
  insert into auth.users values ('${userA}'), ('${userB}');
`;

let db;

beforeEach(async () => {
  db = new PGlite();
  await db.exec(supabaseStub);
  await db.exec(migration);
});

afterEach(() => db.close());

/** Runs [work] as [role], signed in as [user]. */
async function as(role, user, work) {
  await db.query("select set_config('request.jwt.claim.sub', $1, false)", [user ?? '']);
  await db.exec(`set role ${role}`);
  try {
    return await work();
  } finally {
    await db.exec('reset role');
  }
}

function sync(changes = [], after = 0, user = userA) {
  return as('authenticated', user, async () => {
    const result = await db.query('select public.sync_items($1::jsonb, $2) as response', [
      JSON.stringify(changes),
      after,
    ]);
    return result.rows[0].response;
  });
}

function change(overrides = {}) {
  return {
    kind: 'idea',
    id: 'idea-1',
    base: 0,
    format: 1,
    deleted: false,
    data: { title: 'First' },
    ...overrides,
  };
}

function deletion(base, overrides = {}) {
  return change({ base, deleted: true, data: null, ...overrides });
}

function item(version, overrides = {}) {
  return {
    kind: 'idea',
    id: 'idea-1',
    version,
    format: 1,
    deleted: false,
    data: { title: 'First' },
    ...overrides,
  };
}

async function count(table) {
  const result = await db.query(`select count(*)::int as n from public.${table}`);
  return result.rows[0].n;
}

test('a new item gets version 1', async () => {
  assert.deepEqual(await sync([change()]), { items: [item(1)], cursor: 1 });
});

test('repeating a change changes nothing and returns the stored item', async () => {
  await sync([change()]);

  assert.deepEqual(await sync([change()]), { items: [item(1)], cursor: 1 });
});

test('a change from the current version is accepted', async () => {
  await sync([change()]);

  const data = { title: 'Second' };
  assert.deepEqual(await sync([change({ base: 1, data })]), {
    items: [item(2, { data })],
    cursor: 2,
  });
});

test('a change from an old version is rejected', async () => {
  await sync([change()]);
  await sync([change({ base: 1, data: { title: 'Second' } })]);

  const response = await sync([change({ base: 1, data: { title: 'Other' } })], 2);

  // The stored item comes back even though the device already passed its version.
  assert.deepEqual(response, { items: [item(2, { data: { title: 'Second' } })], cursor: 2 });
});

test('a deleted item has no data and can be brought back from the deletion', async () => {
  await sync([change()]);
  await sync([change({ base: 1 })]);

  assert.deepEqual(await sync([deletion(2)]), {
    items: [item(3, { deleted: true, data: null })],
    cursor: 3,
  });

  const stale = await sync([change({ base: 1, data: { title: 'Stale' } })], 3);
  assert.deepEqual(stale, { items: [item(3, { deleted: true, data: null })], cursor: 3 });

  const data = { title: 'Back' };
  assert.deepEqual(await sync([change({ base: 3, data })]), {
    items: [item(4, { data })],
    cursor: 4,
  });
});

test('deleting an item the server never saw stores the deletion', async () => {
  assert.deepEqual(await sync([deletion(0)]), {
    items: [item(1, { deleted: true, data: null })],
    cursor: 1,
  });
});

test('a change with a base for an unknown item is rejected', async () => {
  assert.deepEqual(await sync([change({ base: 5 })]), { items: [], cursor: 0 });
  assert.equal(await count('items'), 0);
});

test('format is kept as sent', async () => {
  assert.equal((await sync([change({ format: 7 })])).items[0].format, 7);
});

test('only items after the cursor come back, ordered by version', async () => {
  await sync([change({ id: 'a' }), change({ id: 'b' }), change({ id: 'c' })]);
  await sync([change({ id: 'a', base: 1 })]);

  const response = await sync([], 2);

  assert.deepEqual(
    response.items.map((each) => [each.id, each.version]),
    [['c', 3], ['a', 4]],
  );
  assert.equal(response.cursor, 4);
});

test('the same id in different kinds is a different item', async () => {
  const response = await sync([
    change({ kind: 'project' }),
    change({ kind: 'category' }),
    change({ kind: 'idea' }),
  ]);

  assert.deepEqual(
    response.items.map((each) => [each.kind, each.version]),
    [['project', 1], ['category', 2], ['idea', 3]],
  );
});

test('each account sees and changes only its own items', async () => {
  await sync([change()]);

  assert.deepEqual(await sync([], 0, userB), { items: [], cursor: 0 });
  const select = () => db.query('select id from public.items');
  assert.equal((await as('authenticated', userB, select)).rows.length, 0);
  assert.equal((await as('authenticated', userA, select)).rows.length, 1);

  const data = { title: 'Theirs' };
  assert.deepEqual(await sync([change({ data })], 0, userB), {
    items: [item(1, { data })],
    cursor: 1,
  });
  assert.deepEqual(await sync(), { items: [item(1)], cursor: 1 });
});

test('anon cannot use the function or the tables', async () => {
  await as('anon', null, async () => {
    for (const sql of [
      'select public.sync_items()',
      'select * from public.items',
      'select * from public.sync_counters',
    ]) {
      await assert.rejects(db.query(sql), /permission denied/, sql);
    }
  });
});

test('authenticated cannot write the tables directly or read the counters', async () => {
  await sync([change()]);

  await as('authenticated', userA, async () => {
    for (const sql of [
      `insert into public.items values ('${userA}', 'idea', 'x', 9, 1, false, '{}')`,
      'update public.items set version = 9',
      'delete from public.items',
      'truncate public.items',
      'select * from public.sync_counters',
      `insert into public.sync_counters values ('${userA}', 9)`,
      'update public.sync_counters set value = 0',
      'delete from public.sync_counters',
    ]) {
      await assert.rejects(db.query(sql), /permission denied/, sql);
    }
  });
});

test('row level security is on and the function pins its rights and search path', async () => {
  const tables = await db.query(
    `select relname, relrowsecurity from pg_class
     where oid in ('public.items'::regclass, 'public.sync_counters'::regclass)
     order by relname`,
  );
  assert.deepEqual(tables.rows, [
    { relname: 'items', relrowsecurity: true },
    { relname: 'sync_counters', relrowsecurity: true },
  ]);

  const functions = await db.query(
    "select prosecdef, proconfig from pg_proc where oid = 'public.sync_items(jsonb,bigint)'::regprocedure",
  );
  assert.deepEqual(functions.rows, [{ prosecdef: true, proconfig: ['search_path=""'] }]);
});

test('the function locks the counter row even when there is nothing to save', async () => {
  await sync([change()]);

  // PGlite has a single connection, so look at the row lock the call leaves
  // behind: xmax is the transaction that locked the row.
  await db.exec('begin');
  await sync();
  const result = await db.query(
    'select xmax::text = txid_current()::text as locked from public.sync_counters',
  );
  await db.exec('commit');

  assert.equal(result.rows[0].locked, true);
});

test('a call without a signed in user is refused', async () => {
  await assert.rejects(sync([change()], 0, null), /not signed in/);
});

test('a cursor beyond the counter is an error', async () => {
  await assert.rejects(sync([], 1), /cursor ahead/);
  await sync([change()]);
  await assert.rejects(sync([change({ id: 'other' })], 2), /cursor ahead/);

  assert.equal(await count('items'), 1);
});

const invalidChanges = {
  'an unknown kind': { kind: 'otro' },
  'a missing kind': { kind: undefined },
  'an empty id': { id: '' },
  'an id of 65 characters': { id: 'x'.repeat(65) },
  'a numeric id': { id: 5 },
  'a negative base': { base: -1 },
  'a fractional base': { base: 0.5 },
  'a text base': { base: '0' },
  'a missing base': { base: undefined },
  'a zero format': { format: 0 },
  'a fractional format': { format: 1.5 },
  'a format too large to store': { format: 2147483648 },
  'a missing format': { format: undefined },
  'a text deleted flag': { deleted: 'false' },
  'a missing deleted flag': { deleted: undefined },
  'data that is an array': { data: [] },
  'data that is text': { data: 'First' },
  'missing data': { data: undefined },
  'data over 262144 bytes': { data: { t: 'x'.repeat(262144 - 8) } },
};

for (const [name, overrides] of Object.entries(invalidChanges)) {
  test(`${name} is invalid and nothing is saved`, async () => {
    // The valid change goes first, so that saving it would be noticed.
    const changes = [change({ id: 'good' }), change(overrides)];

    await assert.rejects(sync(changes), /^error: invalid$/);

    assert.equal(await count('items'), 0);
    assert.equal(await count('sync_counters'), 0);
  });
}

const invalidRequests = {
  '101 changes': [Array.from({ length: 101 }, (_, i) => change({ id: `idea-${i}` })), 0],
  'two changes to the same item': [[change(), change({ base: 1 })], 0],
  'a change that is not an object': [[change(), 'idea'], 0],
  'changes that are not an array': [{}, 0],
  'a negative cursor': [[], -1],
  'a null cursor': [[], null],
};

for (const [name, [changes, after]] of Object.entries(invalidRequests)) {
  test(`${name} is invalid and nothing is saved`, async () => {
    await assert.rejects(sync(changes, after), /^error: invalid$/);

    assert.equal(await count('items'), 0);
    assert.equal(await count('sync_counters'), 0);
  });
}

test('the limits themselves are accepted', async () => {
  // {"t": "..."} adds 9 bytes around the text.
  const big = change({ id: 'x'.repeat(64), data: { t: 'x'.repeat(262144 - 9) } });
  const rest = Array.from({ length: 99 }, (_, i) => change({ id: `idea-${i}` }));

  assert.equal((await sync([big, ...rest])).cursor, 100);
});

test('deleting the user removes their rows', async () => {
  await sync([change()]);

  await db.query('delete from auth.users where id = $1', [userA]);

  assert.equal(await count('items'), 0);
  assert.equal(await count('sync_counters'), 0);
});
