import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";
import worker from "./gateway.mjs";

const TOKEN = "test-owner-token-secret".repeat(2);
const ENDPOINT = "https://gateway.example/assistant/ask";
const question = id => ({
  message: "Fictional test question", consent: true, protocol_version: 2,
  request_id: `12345678-1234-1234-1234-${String(id).padStart(12, "0")}`,
});

function fixture(t, limits = {}) {
  const database = new DatabaseSync(":memory:");
  t.after(() => database.close());
  database.exec(readFileSync(new URL("./migrations/0001_requests.sql", import.meta.url), "utf8"));
  const env = {
    OWNER_TOKEN: TOKEN, OPENAI_API_KEY: "fixture-only", ANALYSIS_ENABLED: "true",
    ALLOWANCE_EXPIRES_UTC: "2099-01-01T00:00:00Z", APPROVED_REQUEST_LIMIT: "3",
    CYCLE_LIMIT_MICRO_USD: "1000000", MONTHLY_LIMIT_MICRO_USD: "1000000", ...limits,
    LEDGER: {
      prepare(sql) {
        return { async run() { return database.prepare(sql).run(); }, async first() { return database.prepare(sql).get(); }, bind(...parameters) {
          const statement = database.prepare(sql);
          // D1 binds by ordinal. Node SQLite binds explicit ?N placeholders as names.
          const bindings = Object.fromEntries(parameters.map((value, index) => [String(index + 1), value]));
          return {
            async first() { return statement.get(bindings); },
            async run() { return statement.run(bindings); },
          };
        } };
      },
    },
  };
  const send = (body, token = TOKEN, url = ENDPOINT) => worker.fetch(new Request(url, {
    method: body === undefined ? "GET" : "POST",
    headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
    body: body === undefined ? undefined : JSON.stringify(body),
  }), env);
  return { database, send };
}

function upstream(t, options = {}) {
  let calls = 0;
  t.mock.method(globalThis, "fetch", async (url, request) => {
    calls++;
    assert.equal(url, "https://api.openai.com/v1/responses");
    assert.equal(request.redirect, "error");
    const body = JSON.parse(request.body);
    assert.equal(body.input, "Fictional test question");
    assert.equal(body.store, false);
    assert.equal(body.background, false);
    assert.equal(body.prompt_cache_options.mode, "explicit");
    assert.deepEqual(body.tools, []);
    if (options.fail) throw Error("Fixture upstream failure");
    return Response.json({
      model: "gpt-6-luna", status: "completed", service_tier: "default",
      usage: { input_tokens: 24, output_tokens: 10, input_tokens_details: { cached_tokens: options.cached ?? 0 } },
      output: [{ type: "message", role: "assistant", content: [{ type: "output_text", text: "Fictional reply" }] }],
    });
  });
  return () => calls;
}

test("authenticated GET reports consent policy without a reservation or provider call", async t => {
  const { send } = fixture(t);
  const calls = upstream(t);
  assert.equal((await send(undefined, "wrong")).status, 401);
  assert.equal((await send(undefined, TOKEN, ENDPOINT + "?query=private")).status, 404);
  const response = await send();
  assert.equal(response.status, 200);
  const status = await response.json();
  assert.equal(status.cloud_teacher.manual_only, true);
  assert.equal(status.budget.approved_requests_remaining, 3);
  assert.equal(status.assistant_context_max_chars, 4096);
  assert.equal(calls(), 0);
});

test("missing consent, automatic mode, excessive input and disabled funding never dispatch", async t => {
  const { send } = fixture(t, { ANALYSIS_ENABLED: "false" });
  const calls = upstream(t);
  assert.equal((await send({ ...question(1), consent: false })).status, 400);
  assert.equal((await send({ ...question(1), mode: "automatic" })).status, 400);
  assert.equal((await send({ ...question(1), message: "X".repeat(4097) })).status, 400);
  assert.equal((await send({ ...question(1), message: "X".repeat(33000) })).status, 400);
  assert.equal((await send(question(1))).status, 503);
  assert.equal(calls(), 0);
});

test("concurrent UUID replay and quota races reserve one paid request only", async t => {
  const { send, database } = fixture(t, { APPROVED_REQUEST_LIMIT: "1" });
  const calls = upstream(t);
  const responses = await Promise.all([send(question(1)), send(question(1)), send(question(2))]);
  assert.equal(responses.filter(response => response.status === 200).length, 1);
  assert.ok(responses.every(response => [200, 402, 409].includes(response.status)));
  const reply = await responses.find(response => response.status === 200).json();
  assert.equal(reply.answer, "Fictional reply");
  assert.equal(reply.provider_billing_verified, false);
  assert.equal(reply.budget.approved_requests_remaining, 0);
  assert.equal(calls(), 1);
  const row = database.prepare("SELECT * FROM assistant_requests").get();
  assert.deepEqual(Object.keys(row).sort(), ["completed_at", "outcome", "request_id", "reserved_at", "reserved_micro_usd"]);
  assert.equal(row.outcome, "completed");
  assert.equal((await send({ ...question(1), request_id: row.request_id })).status, 409);
});

test("upstream failure keeps its reservation and UTC monthly quota blocks new traffic", async t => {
  const { send, database } = fixture(t, { MONTHLY_LIMIT_MICRO_USD: "264000" });
  const calls = upstream(t, { fail: true });
  assert.equal((await send(question(1))).status, 502);
  assert.equal(database.prepare("SELECT outcome FROM assistant_requests").get().outcome, "uncertain");
  assert.equal((await send(question(1))).status, 409);
  assert.equal((await send(question(2))).status, 402);
  assert.equal(calls(), 1);
});


test("unexpected billing metadata halts new paid traffic across requests", async t => {
  const { send, database } = fixture(t);
  const calls = upstream(t, { cached: 8 });
  assert.equal((await send(question(1))).status, 503);
  assert.equal(database.prepare("SELECT outcome FROM assistant_requests").get().outcome, "uncertain");
  assert.equal((await (await send()).json()).budget.paid_requests_halted, true);
  assert.equal((await send(question(2))).status, 503);
  assert.equal(calls(), 1);
});


test("prior-month uncertain and in-flight reservations count until a known completion", async t => {
  const { send, database } = fixture(t, { MONTHLY_LIMIT_MICRO_USD: "600000" });
  const calls = upstream(t);
  const insert = database.prepare(
    "INSERT INTO assistant_requests (request_id, reserved_at, completed_at, reserved_micro_usd, outcome) VALUES (?, ?, ?, ?, ?)",
  );
  const previousMonth = Date.UTC(2001, 0, 1);
  insert.run("old-complete", previousMonth, previousMonth, 264000, "completed");
  insert.run("old-uncertain", previousMonth, null, 264000, "uncertain");
  insert.run("old-in-flight", previousMonth, null, 264000, "reserved");
  const available = await (await send()).json();
  assert.equal(available.budget.monthly_exposure_micro_usd, 528000);
  assert.equal((await send(question(1))).status, 402);
  assert.equal(calls(), 0);
});

test("public health identifies the independent Worker without exposing configuration", async () => {
  const response = await worker.fetch(new Request("https://gateway.example/health"), {});
  assert.equal(response.status, 200);
  assert.equal(response.headers.get("Cache-Control"), "no-store");
  assert.deepEqual(await response.json(), { status: "ok", service: "nova-openai-gateway" });
});
