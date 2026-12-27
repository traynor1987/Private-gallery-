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
      ...(options.toolUsage ? { tool_usage: { unexpected: 1 } } : {}),
      usage: {
        input_tokens: options.input ?? 24, output_tokens: options.output ?? 10,
        input_tokens_details: { cached_tokens: options.cached ?? 0, ...(options.settle ? { cache_write_tokens: 0 } : {}) },
        ...(options.settle ? { total_tokens: (options.input ?? 24) + (options.output ?? 10),
          output_tokens_details: { reasoning_tokens: 0 } } : {}),
      },
      output: [{ type: "message", role: "assistant", content: [{ type: "output_text", text: options.analysis ? JSON.stringify(options.analysis) : "Fictional reply" }] }],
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
  assert.equal(status.assistant_budget_only, true);
  assert.equal(status.budget.approved_requests_remaining, null);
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
  const { send, database } = fixture(t, { APPROVED_REQUEST_LIMIT: "1", MONTHLY_LIMIT_MICRO_USD: "264000" });
  const calls = upstream(t);
  const responses = await Promise.all([send(question(1)), send(question(1)), send(question(2))]);
  assert.equal(responses.filter(response => response.status === 200).length, 1);
  assert.ok(responses.every(response => [200, 402, 409].includes(response.status)));
  const reply = await responses.find(response => response.status === 200).json();
  assert.equal(reply.answer, "Fictional reply");
  assert.equal(reply.provider_billing_verified, false);
  assert.equal(reply.assistant_budget_only, true);
  assert.equal(reply.budget.approved_requests_remaining, null);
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

const MESSAGE_STATUS = "https://gateway.example/messages/status";
const MESSAGE_ENDPOINT = "https://gateway.example/messages/analyze";
const scoped = id => ({ ...question(id), protocol_version: 1, scope_id: "12345678-1234-1234-1234-123456789001" });
const advisory = { assessment: "UNCERTAIN", uncertainty: "HIGH", patterns: [], intents: ["QUESTION"], summary: "Fictional question." };

test("message analysis is independently disabled, authenticated and bounded", async t => {
  const { send, database } = fixture(t);
  const calls = upstream(t, { analysis: advisory });
  assert.equal((await send(undefined, "wrong", MESSAGE_STATUS)).status, 401);
  const status = await (await send(undefined, TOKEN, MESSAGE_STATUS)).json();
  assert.equal(status.message_analysis_enabled, false);
  assert.equal(status.message_analysis_protocol, 1);
  assert.equal((await send(scoped(1), TOKEN, MESSAGE_ENDPOINT)).status, 503);
  assert.equal((await send(scoped(1), TOKEN)).status, 400);
  assert.equal(database.prepare("SELECT COUNT(*) AS n FROM assistant_requests").get().n, 0);
  assert.equal(calls(), 0);
});

test("message analysis shares existing ledger, validates output and cannot replay", async t => {
  const { send, database } = fixture(t, { MESSAGE_ANALYSIS_ENABLED: "true" });
  const calls = upstream(t, { analysis: advisory });
  const status = await (await send(undefined, TOKEN, MESSAGE_STATUS)).json();
  assert.equal(status.message_analysis_enabled, true);
  assert.equal((await send(scoped(1), "wrong", MESSAGE_ENDPOINT)).status, 401);
  for (const body of [{ ...scoped(1), consent: false }, { ...scoped(1), scope_id: "wrong" },
    { ...scoped(1), message: "password abc" }, { ...scoped(1), message: "Use 1234" },
    { ...scoped(1), message: "Visit https://example.test" }])
    assert.equal((await send(body, TOKEN, MESSAGE_ENDPOINT)).status, 400);
  const responses = await Promise.all([send(scoped(1), TOKEN, MESSAGE_ENDPOINT), send(scoped(1), TOKEN, MESSAGE_ENDPOINT)]);
  assert.deepEqual(responses.map(r => r.status).sort(), [200, 409]);
  const result = await responses.find(r => r.status === 200).json();
  assert.deepEqual(result.analysis, advisory);
  assert.equal(result.source, "message_prediction");
  assert.equal(result.scope_id, scoped(1).scope_id);
  assert.equal(result.request_id, scoped(1).request_id);
  assert.equal((await send(question(1))).status, 409);
  assert.equal(database.prepare("SELECT COUNT(*) AS n FROM assistant_requests").get().n, 1);
  assert.equal(calls(), 1);
});

test("invalid automatic model advisory retains uncertain reservation", async t => {
  const { send, database } = fixture(t, { MESSAGE_ANALYSIS_ENABLED: "true" });
  const calls = upstream(t, { analysis: { ...advisory, intents: ["EXECUTE"] } });
  assert.equal((await send(scoped(1), TOKEN, MESSAGE_ENDPOINT)).status, 502);
  assert.equal((await send(scoped(1), TOKEN, MESSAGE_ENDPOINT)).status, 409);
  assert.equal(database.prepare("SELECT outcome FROM assistant_requests").get().outcome, "uncertain");
  assert.equal(calls(), 1);
});

test("message budget-only admission survives legacy expiry and request count but keeps monetary caps", async t => {
  const { send, database } = fixture(t, {
    MESSAGE_ANALYSIS_ENABLED: "true", ALLOWANCE_EXPIRES_UTC: "2001-01-01T00:00:00Z",
    APPROVED_REQUEST_LIMIT: "1", CYCLE_LIMIT_MICRO_USD: "600000", MONTHLY_LIMIT_MICRO_USD: "528000",
  });
  const calls = upstream(t, { analysis: advisory });
  const status = await (await send(undefined, TOKEN, MESSAGE_STATUS)).json();
  assert.equal(status.message_analysis_budget_only, true);
  assert.equal(status.message_analysis_enabled, true);
  assert.equal(status.budget.expired, false);
  assert.equal(status.budget.approved_requests_remaining, null);
  assert.equal(status.budget.configured_ceiling_micro_usd, 600000);
  assert.equal(status.budget.monthly_spending_limit_micro_usd, 528000);
  assert.equal(calls(), 0);
  const responses = await Promise.all([send(scoped(1), TOKEN, MESSAGE_ENDPOINT),
    send(scoped(2), TOKEN, MESSAGE_ENDPOINT), send(scoped(3), TOKEN, MESSAGE_ENDPOINT)]);
  assert.deepEqual(responses.map(r => r.status).sort(), [200, 200, 402]);
  const completed = await responses.find(r => r.status === 200).json();
  assert.equal(completed.message_analysis_budget_only, true);
  assert.equal((await send(scoped(Number(completed.request_id.slice(-12))), TOKEN, MESSAGE_ENDPOINT)).status, 409);
  assert.equal(database.prepare("SELECT SUM(reserved_micro_usd) AS total FROM assistant_requests").get().total, 528000);
  assert.equal(calls(), 2);
  const manual = await (await send()).json();
  assert.equal(manual.analysis_enabled, true);
  assert.equal(manual.assistant_budget_only, true);
  assert.equal(manual.budget.expired, false);
  assert.equal(manual.budget.approved_requests_remaining, null);
  assert.equal((await send(question(100))).status, 402);
  assert.equal(manual.message_analysis_budget_only, undefined);
});

test("assistant chat ignores legacy slots and expiry while enforcing the shared dollar ledger", async t => {
  const { send, database } = fixture(t, {
    ALLOWANCE_EXPIRES_UTC: "2001-01-01T00:00:00Z", APPROVED_REQUEST_LIMIT: "3",
    CYCLE_LIMIT_MICRO_USD: "1000000", MONTHLY_LIMIT_MICRO_USD: "1000000",
  });
  const calls = upstream(t, { settle: true });
  for (let i = 1; i <= 5; i++) {
    const reply = await send(question(i));
    assert.equal(reply.status, 200);
    const body = await reply.json();
    assert.equal(body.assistant_budget_only, true);
    assert.equal(body.budget.approved_requests_remaining, null);
    assert.equal(body.answer, "Fictional reply");
  }
  assert.equal((await send(question(1))).status, 409);
  assert.equal(calls(), 5);
  assert.equal(database.prepare("SELECT SUM(reserved_micro_usd) AS total FROM assistant_requests").get().total, 40);
});

test("message budget-only policy cannot use missing monetary configuration", async t => {
  const { send, database } = fixture(t, { MESSAGE_ANALYSIS_ENABLED: "true", CYCLE_LIMIT_MICRO_USD: "" });
  const calls = upstream(t, { analysis: advisory });
  assert.equal((await send(scoped(1), TOKEN, MESSAGE_ENDPOINT)).status, 503);
  assert.equal(database.prepare("SELECT COUNT(*) AS n FROM assistant_requests").get().n, 0);
  assert.equal(calls(), 0);
});

test("verified automatic usage releases only the unused reservation without resetting its UUID", async t => {
  const { send, database } = fixture(t, {
    MESSAGE_ANALYSIS_ENABLED: "true", APPROVED_REQUEST_LIMIT: "1",
    CYCLE_LIMIT_MICRO_USD: "1000000", MONTHLY_LIMIT_MICRO_USD: "1000000",
  });
  const calls = upstream(t, { analysis: advisory, settle: true });
  for (let i = 1; i <= 8; i++) {
    const response = await send(scoped(i), TOKEN, MESSAGE_ENDPOINT);
    assert.equal(response.status, 200);
    const body = await response.json();
    assert.equal(body.usage_cost_micro_usd, 8);
    assert.equal(body.provider_billing_verified, false);
  }
  assert.equal((await send(scoped(1), TOKEN, MESSAGE_ENDPOINT)).status, 409);
  assert.equal(database.prepare("SELECT COUNT(*) AS n, SUM(reserved_micro_usd) AS total FROM assistant_requests").get().n, 8);
  assert.equal(database.prepare("SELECT SUM(reserved_micro_usd) AS total FROM assistant_requests").get().total, 64);
  assert.equal(calls(), 8);
  const status = await (await send(undefined, TOKEN, MESSAGE_STATUS)).json();
  assert.equal(status.budget.remaining_micro_usd, 999936);
  assert.equal(status.budget.request_reservation_micro_usd, 264000);
});

test("usage overrun retains full reservation and halts automatic traffic", async t => {
  const { send, database } = fixture(t, { MESSAGE_ANALYSIS_ENABLED: "true" });
  const calls = upstream(t, { analysis: advisory, input: 1_050_001, settle: true });
  assert.equal((await send(scoped(1), TOKEN, MESSAGE_ENDPOINT)).status, 503);
  assert.equal((await send(scoped(2), TOKEN, MESSAGE_ENDPOINT)).status, 503);
  const row = database.prepare("SELECT outcome, reserved_micro_usd FROM assistant_requests").get();
  assert.equal(row.outcome, "uncertain");
  assert.equal(row.reserved_micro_usd, 264000);
  assert.equal(calls(), 1);
});

test("unexpected tool usage halts automatic billing instead of releasing the bound", async t => {
  const { send, database } = fixture(t, { MESSAGE_ANALYSIS_ENABLED: "true" });
  const calls = upstream(t, { analysis: advisory, settle: true, toolUsage: true });
  assert.equal((await send(scoped(1), TOKEN, MESSAGE_ENDPOINT)).status, 503);
  assert.equal((await send(scoped(2), TOKEN, MESSAGE_ENDPOINT)).status, 503);
  const row = database.prepare("SELECT outcome, reserved_micro_usd FROM assistant_requests").get();
  assert.equal(row.outcome, "uncertain");
  assert.equal(row.reserved_micro_usd, 264000);
  assert.equal(calls(), 1);
});

test("contextual message analysis is negotiated, bounded, and keeps prior messages distinct from the target", async t => {
  const {send, database} = fixture(t, { MESSAGE_ANALYSIS_ENABLED: "true" });
  const status = await (await send(undefined, TOKEN, MESSAGE_STATUS)).json();
  assert.equal(status.message_analysis_context_max, 3);
  let calls = 0;
  t.mock.method(globalThis, "fetch", async (_url, req) => {
    calls++;
    const body = JSON.parse(req.body);
    assert.deepEqual(JSON.parse(body.input), {
      previous_messages: ["Earlier fictional request"],
      target_message: "Fictional test question"
    });
    assert.match(body.instructions, /target message/i);
    return Response.json({model:"gpt-6-luna", status:"completed", service_tier:"default",
      usage:{input_tokens:24,output_tokens:10,total_tokens:34,input_tokens_details:{cached_tokens:0,cache_write_tokens:0},output_tokens_details:{reasoning_tokens:0}},
      output:[{type:"message",role:"assistant",content:[{type:"output_text",text:JSON.stringify(advisory)}]}]});
  });
  for (const context of [["password abc"], ["https://example.test"], Array(4).fill("Fictional prior"), [123]]) {
    assert.equal((await send({...scoped(1), context}, TOKEN, MESSAGE_ENDPOINT)).status, 400);
  }
  assert.equal(database.prepare("SELECT COUNT(*) AS n FROM assistant_requests").get().n, 0);
  const result = await send({...scoped(1), context:["Earlier fictional request"]}, TOKEN, MESSAGE_ENDPOINT);
  assert.equal(result.status, 200);
  assert.equal((await result.json()).message_analysis_context_max, 3);
  assert.equal(calls, 1);
});

test("budget-only historical analysis processes 60 different captures, preserves one uncertain reservation and refuses replay", async t => {
  const { send, database } = fixture(t, { MESSAGE_ANALYSIS_ENABLED: "true",
    APPROVED_REQUEST_LIMIT: "1", CYCLE_LIMIT_MICRO_USD: "99000000", MONTHLY_LIMIT_MICRO_USD: "99000000" });
  let calls = 0;
  t.mock.method(globalThis, "fetch", async (_url, req) => {
    calls++;
    const body = JSON.parse(req.body);
    const target = JSON.parse(body.input).target_message;
    if (target === "Synthetic capture 17") throw Error("isolated fake transport failure");
    const result = target === "Synthetic capture 3" ?
      { assessment:"LOW_RISK", uncertainty:"LOW", patterns:[], intents:["EMPATHETIC"], summary:"Synthetic supportive communication." } :
      { assessment:"LOW_RISK", uncertainty:"LOW", patterns:[], intents:["GREETING"], summary:"Synthetic routine greeting." };
    return Response.json({ model:"gpt-6-luna", status:"completed", service_tier:"default",
      usage:{input_tokens:24,output_tokens:10,total_tokens:34,input_tokens_details:{cached_tokens:0,cache_write_tokens:0},output_tokens_details:{reasoning_tokens:0}},
      output:[{type:"message",role:"assistant",content:[{type:"output_text",text:JSON.stringify(result)}]}] });
  });
  for (let index = 1; index <= 60; index++) {
    const request = { ...scoped(index), message: "Synthetic capture " + index, context: ["Earlier fictional context"] };
    const result = await send(request, TOKEN, MESSAGE_ENDPOINT);
    assert.equal(result.status, index === 17 ? 502 : 200);
    if (index === 3) assert.deepEqual((await result.json()).analysis.intents, ["EMPATHETIC"]);
    assert.equal((await send(request, TOKEN, MESSAGE_ENDPOINT)).status, 409);
  }
  const totals = database.prepare("SELECT outcome, COUNT(*) AS n FROM assistant_requests GROUP BY outcome").all();
  assert.deepEqual(totals.map(x => [x.outcome,x.n]), [["completed",59],["uncertain",1]]);
  assert.equal(calls, 60);
  const current = await (await send(undefined,TOKEN,MESSAGE_STATUS)).json();
  assert.equal(current.budget.configured_spending_limit_micro_usd, 99000000);
  assert.equal(current.budget.approved_requests_remaining, null);
  assert.equal(current.budget.paid_requests_halted, false);
});

test("empathy tag is negotiated without breaking previous Android clients", async t => {
  const { send } = fixture(t, { MESSAGE_ANALYSIS_ENABLED: "true" });
  const calls = upstream(t, { analysis: { assessment:"LOW_RISK", uncertainty:"LOW", patterns:[],
    intents:["EMPATHETIC"], summary:"Synthetic supportive communication." }, settle: true });
  const legacy = await send(scoped(1), TOKEN, MESSAGE_ENDPOINT);
  assert.equal(legacy.status,200);
  assert.deepEqual((await legacy.json()).analysis.intents,[]);
  const current = await send({...scoped(2),context:[]}, TOKEN, MESSAGE_ENDPOINT);
  assert.equal(current.status,200);
  assert.deepEqual((await current.json()).analysis.intents,["EMPATHETIC"]);
  assert.equal(calls(),2);
});
