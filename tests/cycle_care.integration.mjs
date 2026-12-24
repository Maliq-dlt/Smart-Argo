// Private care for pots without a unit. Needs the local backend (npm run backend:local).
import test from 'node:test'
import assert from 'node:assert/strict'
import { randomUUID, randomBytes } from 'node:crypto'
import { readFile } from 'node:fs/promises'
import { execFile } from 'node:child_process'
import { promisify } from 'node:util'

const config = JSON.parse(await readFile('.tmp/phase1/settings.json', 'utf8'))
const exec = promisify(execFile)
const sql = async input => (await exec('docker', ['exec', 'smart-agro-phase1-db-1', 'psql', '-X', '-q', '-At', '-v', 'ON_ERROR_STOP=1', '-U', 'postgres', '-c', input])).stdout.trim()
async function post(path, token, body) {
  const r = await fetch('http://127.0.0.1:54321' + path, { method: 'POST', headers: { apikey: config.anon, 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) }, body: JSON.stringify(body), signal: AbortSignal.timeout(15000) })
  assert.equal(r.status, 200, path)
  return r.json()
}
const rpc = (name, token, body = {}) => post('/rest/v1/rpc/' + name, token, body)
async function account() {
  const { access_token: token } = await post('/auth/v1/signup', null, { email: `cycle-${randomUUID()}@example.test`, password: randomBytes(20).toString('base64url') })
  return { token, id: (await rpc('ensure_my_account', token)).account.id }
}

await test('Cycle care: private, append-only observations for plants without a unit', async t => {
  const [a, b] = await Promise.all([account(), account()])
  const { slot_ids: [one, two] } = await rpc('add_my_site', a.token, { p_request_id: randomUUID(), p_name: 'Kebun', p_kind: 'garden', p_placement: 'indoor', p_latitude: null, p_longitude: null, p_zones: ['A', 'B'] })
  const planted = new Date(Date.now() - 86400000).toISOString().slice(0, 10)
  const plant = async slot => (await rpc('plant_in_my_slot', a.token, { p_request_id: randomUUID(), p_slot_id: slot, p_species_id: 1, p_planted_on: planted, p_nickname: null })).cycle.id
  const first = await plant(one), second = await plant(two)
  const midnight = `${planted}T00:00:00+07:00`
  const request = { p_cycle_id: first, p_request_id: randomUUID(), p_kind: 'watering', p_observed_at: midnight, p_amount_ml: 200, p_notes: '  Pagi  ' }
  const append = (patch = {}, token = a.token) => rpc('append_my_cycle_care', token, { ...request, p_request_id: randomUUID(), ...patch })
  const read = (body = {}, token = a.token) => rpc('read_my_cycle_care', token, body)

  await t.test('one write at Jakarta midnight, identical retry and conflicting payloads', async () => {
    const results = await Promise.all([append(request), append(request)])
    const saved = results.find(r => r.idempotent === false)
    assert.equal(saved?.ok, true, JSON.stringify(results))
    assert.deepEqual(results.find(r => r.idempotent), { ...saved, idempotent: true })
    assert.deepEqual(Object.keys(saved.entry).sort(), ['amount_ml', 'created_at', 'cycle_id', 'id', 'kind', 'notes', 'observed_at'])
    assert.equal(saved.entry.cycle_id, first)
    assert.equal(saved.entry.notes, 'Pagi')
    assert.equal(saved.entry.amount_ml, 200)
    assert.deepEqual(await read(), { ok: true, entries: [saved.entry] })
    for (const patch of [{ p_notes: 'changed' }, { p_cycle_id: second }, { p_amount_ml: 201 }])
      assert.equal((await append({ ...request, ...patch })).code, 'request_conflict')
  })

  await t.test('other owners, anonymous calls and direct table access are refused', async () => {
    assert.equal((await append(request, b.token)).code, 'cycle_unavailable')
    assert.deepEqual((await read({}, b.token)).entries, [])
    for (const call of ['read_my_cycle_care()', 'append_my_cycle_care(null,null,null,null)'])
      await assert.rejects(sql(`SET ROLE anon; SELECT public.${call}`), /permission denied/)
    for (const statement of ['SELECT * FROM cycle_care', 'INSERT INTO cycle_care DEFAULT VALUES', "UPDATE cycle_care SET notes='x'", 'DELETE FROM cycle_care'])
      await assert.rejects(sql(`BEGIN; SET LOCAL ROLE authenticated; ${statement}; ROLLBACK`), /permission denied/)
  })

  await t.test('invalid care, a millisecond before planting and far future times are refused', async () => {
    for (const patch of [{ p_observed_at: new Date(Date.parse(midnight) - 1).toISOString() }, { p_observed_at: new Date(Date.now() + 600000).toISOString() },
      { p_observed_at: 'infinity' }, { p_amount_ml: 0 }, { p_amount_ml: 100001 }, { p_amount_ml: null }, { p_kind: 'fertilizing' },
      { p_kind: 'note', p_amount_ml: null, p_notes: ' ' }, { p_notes: 'x'.repeat(2001) }, { p_kind: 'other' }, { p_request_id: null }])
      assert.equal((await append(patch)).code, 'invalid_request')
    assert.equal((await read({ p_since: '-infinity' })).code, 'invalid_request')
  })

  await t.test('all active cycles, newest first, with an inclusive lower bound', async () => {
    const since = new Date(Date.now() - 60000).toISOString()
    for (const [kind, cycle, at] of [['fertilizing', first, new Date(Date.now() - 120000).toISOString()], ['inspection', second, since], ['note', second, new Date().toISOString()]])
      assert.equal((await append({ p_cycle_id: cycle, p_kind: kind, p_amount_ml: null, p_observed_at: at })).ok, true)
    assert.deepEqual((await read()).entries.map(e => e.kind), ['note', 'inspection', 'fertilizing', 'watering'])
    assert.deepEqual((await read({ p_since: since })).entries.map(e => e.kind), ['note', 'inspection'])
  })

  await t.test('attaching a unit routes new observations to its journal', async () => {
    const product = randomUUID(), unit = randomUUID(), profile = randomUUID(), contribution = randomUUID(), version = randomUUID()
    await sql(`INSERT INTO product(id,serial_public,variant,issuer_signature) VALUES('${product}','CYCLE-${product}','single_pot','Synthetic test');
      INSERT INTO ownership(product_id,account_id) VALUES('${product}','${a.id}');
      INSERT INTO plant_profile(id,species_variety,context_scope) VALUES('${profile}','Cycle ${profile}','Synthetic test');
      INSERT INTO contribution(id,profile_id,author_account_id,source_method_license,evidence_ref,proposed_parameters,status) VALUES('${contribution}','${profile}','${a.id}','Synthetic test','Fixture','{}','approved');
      INSERT INTO profile_version(id,profile_id,contribution_id,version,parameters_and_scope,evidence_level) VALUES('${version}','${profile}','${contribution}',1,'{}','Synthetic test');
      INSERT INTO unit(id,product_id,profile_version_id,location_label) VALUES('${unit}','${product}','${version}','Pot B')`)
    assert.equal((await rpc('set_my_slot_unit', a.token, { p_slot_id: two, p_unit_id: unit })).ok, true)
    assert.equal((await append({ p_cycle_id: second })).code, 'use_unit_journal')
    assert.equal((await rpc('set_my_slot_unit', a.token, { p_slot_id: two, p_unit_id: null })).ok, true)
  })

  await t.test('the 20/minute limit spans cycles and exempts retries', async () => {
    for (let i = 4; i < 20; i++) assert.equal((await append()).ok, true)
    assert.equal((await append({ p_cycle_id: second })).code, 'rate_limited')
    assert.equal((await append(request)).idempotent, true)
    assert.equal((await append({ ...request, p_notes: 'changed' })).code, 'request_conflict')
  })

  await t.test('replacement closes a cycle without erasing its care', async () => {
    const swapped = await rpc('switch_my_plant', a.token, { p_request_id: randomUUID(), p_slot_id: one, p_species_id: 2, p_on: new Date().toISOString().slice(0, 10), p_outcome: 'berhasil', p_nickname: null })
    assert.equal(swapped.closed.id, first)
    assert.equal((await append()).code, 'cycle_unavailable')
    assert.deepEqual((await read()).entries.map(e => e.cycle_id), [second, second])
    assert.equal(await sql(`SELECT count(*) FROM cycle_care WHERE account_id='${a.id}'`), '20')
  })

  await t.test('the latest 500 entries include only active cycles and break ties by descending id', async () => {
    await sql(`INSERT INTO cycle_care(account_id,cycle_id,request_id,kind,observed_at,notes)
      SELECT '${a.id}','${second}',gen_random_uuid(),'inspection',now()-interval '12 hours','Synthetic test' FROM generate_series(1,501)`)
    const { entries } = await read()
    assert.equal(entries.length, 500)
    assert.deepEqual(entries.slice(0, 2).map(e => e.kind), ['note', 'inspection'])
    assert.ok(entries.every(e => e.cycle_id === second))
    const ids = entries.slice(2).map(e => e.id)
    assert.deepEqual(ids, ids.toSorted().reverse())
  })

  await t.test('deletion revokes the session, then purges care for closed and active cycles', async () => {
    assert.equal((await rpc('request_account_deletion', a.token)).ok, true)
    assert.equal((await read()).code, 'unauthorized')
    assert.equal((await append()).code, 'unauthorized')
    await sql(`UPDATE account_deletion SET requested_at=requested_at-interval '15 days', purge_after=purge_after-interval '15 days' WHERE account_id='${a.id}'`)
    assert.ok((await rpc('purge_due_account_deletions', config.service)).purged >= 1)
    for (const table of ['cycle_care', 'plant_cycle'])
      assert.equal(await sql(`SELECT count(*) FROM ${table} WHERE account_id='${a.id}'`), '0')
  })
})
