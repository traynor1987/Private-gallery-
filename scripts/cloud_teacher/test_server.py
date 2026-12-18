import io
import json
import os
import sqlite3
import tempfile
from pathlib import Path
import unittest
from http.client import HTTPConnection
from http.server import ThreadingHTTPServer
from threading import Thread
from unittest.mock import Mock, patch
from urllib.error import HTTPError, URLError
from uuid import uuid4

from server import Handler, RequestLimiter, analyze, authorize, request_cost_bound
from protocol import AnalysisResult
from budget import Budget

LESSON = {'assessment':'UNCERTAIN','patterns':['EMOTIONAL_PRESSURE'],
          'uncertainty':'HIGH','summary':'Possible pressure.'}


class TeacherTest(unittest.TestCase):
    def test_token_is_required_and_exact(self):
        self.assertFalse(authorize("", "owner"))
        self.assertFalse(authorize("Bearer owner", ""))
        self.assertTrue(authorize("Bearer owner", "owner"))

    def test_success_and_server_side_credential(self):
        def upstream(request, timeout):
            self.assertEqual(request.get_header("Authorization"), "Bearer server-test")
            self.assertEqual(json.loads(request.data)["input"], "only the selected message")
            self.assertFalse(json.loads(request.data)["store"])
            self.assertEqual(json.loads(request.data)["service_tier"], "default")
            self.assertEqual(json.loads(request.data)["max_output_tokens"], 1000)
            self.assertNotIn("reasoning", json.loads(request.data))
            return io.BytesIO(json.dumps({"status": "completed", "output": [
                {"type": "message", "content": [{"type": "output_text", "text": json.dumps(LESSON)}]}
            ]}).encode())
        result = analyze("only the selected message", "server-test", "gpt-5-mini", upstream)
        self.assertEqual(result.advice, "Possible pressure.")
        self.assertEqual(result.lesson, LESSON)
        self.assertIsNone(result.usage_cost_micro_usd, 'Missing usage must not invent a refund')

    def test_incomplete_response_is_rejected(self):
        with self.assertRaises(ValueError):
            analyze("selected", "server-test", "gpt-5-mini", lambda *a, **kw: io.BytesIO(b'{"status":"incomplete"}'))


    def test_model_effort_and_output_limits(self):
        for effort in (None, "minimal", "low", "medium", "high"):
            self.assertEqual(request_cost_bound("gpt-5-mini", 1000, effort), 102_000)
        self.assertEqual(request_cost_bound("gpt-5-mini-2025-08-07", 128_000, "low"), 356_000)
        for args in (("unknown", 1000, "low"), ("gpt-5-mini", 1000, "none"),
                     ("gpt-5-mini", 15, None), ("gpt-5-mini", 128_001, None)):
            with self.subTest(args=args), self.assertRaises(ValueError):
                request_cost_bound(*args)

        for effort in (None, "none", "low", "medium", "high", "xhigh", "max"):
            self.assertEqual(request_cost_bound("gpt-6-luna", 1000, effort), 211_000)
        self.assertEqual(request_cost_bound("gpt-6-luna", 128_000, "low"), 338_000)
        with self.assertRaises(ValueError):
            request_cost_bound("gpt-6-luna", 1000, "minimal")

        upstream = Mock(return_value=io.BytesIO(b'{"status":"incomplete"}'))
        with self.assertRaises(ValueError):
            analyze("selected", "server-test", "gpt-5-mini", upstream,
                    output_tokens=1600, reasoning_effort="low")
        payload = json.loads(upstream.call_args.args[0].data)
        self.assertEqual(payload["max_output_tokens"], 1600)
        self.assertEqual(payload["reasoning"], {"effort": "low"})

    def test_luna_request_disables_prompt_caching_and_storage(self):
        upstream = Mock(return_value=io.BytesIO(b'{"status":"incomplete"}'))
        with self.assertRaises(ValueError):
            analyze("fictional excerpt", "server-test", "gpt-6-luna", upstream,
                    output_tokens=1000, reasoning_effort="none")
        payload = json.loads(upstream.call_args.args[0].data)
        self.assertEqual(payload["model"], "gpt-6-luna")
        self.assertFalse(payload["store"])
        self.assertEqual(payload["tools"], [])
        self.assertEqual(payload["service_tier"], "default")
        self.assertEqual(payload["prompt_cache_options"], {"mode": "explicit"})

    def test_requests_without_consent_or_token_never_reach_openai(self):
        with ThreadingHTTPServer(("127.0.0.1", 0), Handler) as server:
            server.owner_token = "owner-test"
            server.openai_key = "server-only"
            server.model = "gpt-5-mini"
            server.output_tokens = 1000
            server.reasoning_effort = "low"
            server.cost_bound = request_cost_bound(server.model, server.output_tokens, server.reasoning_effort)
            server.analysis_enabled = True
            server.limiter = RequestLimiter(limit=1)
            server.budget = Mock()
            server.budget.begin_request.return_value = {'decision':'reserved'}
            server.budget.reserve_amount = 102_000
            server.budget.status.return_value = {'synthetic_fixture': True}
            worker = Thread(target=server.serve_forever, daemon=True)
            worker.start()
            try:
                def send(token, consent):
                    conn = HTTPConnection("127.0.0.1", server.server_port, timeout=3)
                    try:
                        conn.request("POST", "/guardian/analyze",
                                     json.dumps({"message": "synthetic", "consent": consent, "request_id":str(uuid4())}),
                                     {"Authorization": f"Bearer {token}"})
                        response = conn.getresponse()
                        return response.status, response.read()
                    finally:
                        conn.close()

                with patch("server.analyze", return_value=AnalysisResult({**LESSON,'summary':'Advisory'},None)) as upstream:
                    self.assertEqual(send("wrong", True)[0], 401)
                    self.assertEqual(send("owner-test", False)[0], 400)
                    upstream.assert_not_called()
                    status, body = send("owner-test", True)
                    self.assertEqual(status, 200)
                    self.assertEqual(json.loads(body)['advice'], 'Advisory')
                    self.assertEqual(json.loads(body)['lesson'], {**LESSON,'summary':'Advisory'})
                    self.assertEqual(json.loads(body)['source'], 'model_prediction')
                    self.assertFalse(json.loads(body)['provider_billing_verified'])
                    self.assertEqual(json.loads(body)['diagnostic_stage'], 'usage_unverified')
                    self.assertEqual(json.loads(body)['budget'], {'synthetic_fixture': True})
                    self.assertEqual(send("owner-test", True)[0], 429)
                    server.analysis_enabled = False
                    self.assertEqual(send("owner-test", True)[0], 503)
                    upstream.assert_called_once_with("synthetic", "server-only", "gpt-5-mini",
                                                     output_tokens=1000, reasoning_effort="low")

                server.analysis_enabled = True
                server.limiter = RequestLimiter()
                server.budget.begin_request.reset_mock()
                server.budget.reserve_amount = 101_999
                with patch("server.analyze") as upstream:
                    self.assertEqual(send("owner-test", True)[0], 503)
                    server.budget.begin_request.assert_not_called()
                    server.budget.reserve_amount = 102_000
                    server.budget.begin_request.return_value = {'decision':'monthly_limit_exhausted'}
                    self.assertEqual(send("owner-test", True)[0], 402)
                    upstream.assert_not_called()

                server.budget.begin_request.return_value = {'decision':'reserved'}
                server.budget.begin_request.reset_mock()
                failures = [(TimeoutError("sensitive"), 504), (URLError(TimeoutError("sensitive")), 504),
                            (HTTPError("https://api.openai.com", 429, "sensitive", {}, None), 502),
                            (ValueError("sensitive"), 502)]
                for error, expected in failures:
                    with self.subTest(error=type(error)), patch("server.analyze", side_effect=error) as upstream:
                        status, body = send("owner-test", True)
                        self.assertEqual(status, expected)
                        self.assertNotIn(b"sensitive", body)
                        upstream.assert_called_once()
                self.assertEqual(server.budget.begin_request.call_count, len(failures))
                self.assertGreaterEqual(server.budget.mark_uncertain.call_count, len(failures))
                server.limiter = RequestLimiter()
                with patch("server.analyze", return_value=AnalysisResult(LESSON,None,True)):
                    status, body = send("owner-test", True)
                    self.assertEqual(status, 503)
                    self.assertEqual(json.loads(body)["diagnostic_stage"], "pricing_unverified")
                    server.budget.halt_unverified_pricing.assert_called_once()

            finally:
                server.shutdown()
                worker.join()


    def test_provider_diagnostics_preserve_real_one_request_ledger(self):
        private = "private-provider-body-and-key"
        cases = [
            (HTTPError("https://api.openai.com/v1/responses", 404, private, {}, io.BytesIO(private.encode())), 502, "provider_http", 404),
            (HTTPError("https://api.openai.com/v1/responses", 429, private, {}, None), 502, "provider_http", 429),
            (TimeoutError(private), 504, "provider_timeout", None),
            (URLError(TimeoutError(private)), 504, "provider_timeout", None),
            (URLError(private), 502, "provider_transport", None),
            (b"not JSON "+private.encode(), 502, "response_json", None),
            (b"x"*65537, 502, "response_size", None),
            (json.dumps({"status":"incomplete","incomplete_details":{"reason":private}}).encode(), 502, "response_incomplete", None),
            (json.dumps({"status":"completed","output":[private]}).encode(), 502, "response_shape", None),
            (json.dumps({"status":"completed","output":[]}).encode(), 502, "response_text", None),
        ]
        for outcome, expected_status, stage, upstream_status in cases:
            with self.subTest(stage=stage, status=upstream_status), tempfile.TemporaryDirectory() as tmp:
                db_path = str(Path(tmp)/"budget.db")
                with ThreadingHTTPServer(("127.0.0.1", 0), Handler) as server:
                    server.owner_token = "owner-test"
                    server.openai_key = "server-only"
                    server.model = "gpt-5-mini"
                    server.output_tokens = 1000
                    server.reasoning_effort = "low"
                    server.cost_bound = 102000
                    server.analysis_enabled = True
                    server.limiter = RequestLimiter()
                    server.budget = Budget(db_path, "fixture", 2000000000, 5000000, 102000, 5000000,
                                           clock=lambda:1797550000, monthly_limit=5000000, request_limit=1)
                    worker = Thread(target=server.serve_forever, kwargs={"poll_interval":0.01}, daemon=True)
                    worker.start()
                    def send(request_id):
                        conn = HTTPConnection("127.0.0.1", server.server_port, timeout=3)
                        try:
                            conn.request("POST", "/assistant/ask", json.dumps({"message":"fictional", "consent":True, "request_id":request_id}), {"Authorization":"Bearer owner-test"})
                            response = conn.getresponse()
                            return response.status, json.loads(response.read())
                        finally:
                            conn.close()
                    try:
                        with patch("server.build_opener") as factory:
                            opener = factory.return_value.open
                            if isinstance(outcome, Exception):
                                opener.side_effect = outcome
                            else:
                                opener.return_value = io.BytesIO(outcome)
                            request_id = str(uuid4())
                            status, body = send(request_id)
                            self.assertEqual(status, expected_status)
                            self.assertEqual(body["error"], "paid_outcome_uncertain")
                            self.assertEqual(body.get("diagnostic_stage"), stage)
                            self.assertEqual(body.get("provider_http_status"), upstream_status)
                            self.assertNotIn(private, json.dumps(body))
                            self.assertNotIn("server-only", json.dumps(body))
                            self.assertEqual(send(request_id)[0], 409)
                            self.assertEqual(send(str(uuid4()))[0], 402)
                            opener.assert_called_once()
                            self.assertEqual(opener.call_args.kwargs["timeout"], 15)
                            req = opener.call_args.args[0]
                            self.assertEqual(req.full_url, "https://api.openai.com/v1/responses")
                            self.assertEqual(req.get_method(), "POST")
                            payload = json.loads(req.data)
                            self.assertEqual(payload["reasoning"], {"effort":"low"})
                            self.assertEqual(payload["max_output_tokens"], 1000)
                            self.assertEqual(payload["tools"], [])
                            self.assertFalse(payload["store"])
                            self.assertEqual(payload["service_tier"], "default")
                        with sqlite3.connect(db_path) as db:
                            self.assertEqual(db.execute("SELECT state,bound,actual FROM request_reservations").fetchall(), [("uncertain",102000,None)])
                        budget = server.budget.status()
                        self.assertEqual(budget["approved_requests_remaining"], 0)
                        self.assertEqual(budget["monthly_exposure_micro_usd"], 102000)
                    finally:
                        server.shutdown()
                        worker.join()

    def test_pricing_diagnostics_distinguish_missing_usage_and_unverified_pricing(self):
        from server import provider_reply
        envelope = {"status":"completed","model":"gpt-5-mini","service_tier":"default",
                    "output":[{"type":"message","content":[{"type":"output_text","text":"Fictional"}]}]}
        for changes, expected in [
            ({}, ("Fictional", None, False)),
            ({"service_tier":"priority"}, ("Fictional",None,True)),
            ({"tool_usage":{"web_search":{"num_requests":0}}}, ("Fictional",None,True)),
            ({"usage":{"input_tokens":10,"output_tokens":5,"total_tokens":15,
                       "input_tokens_details":{"cached_tokens":0},
                       "output_tokens_details":{"reasoning_tokens":0}}}, ("Fictional",13,False)),
        ]:
            with self.subTest(changes=changes):
                result = provider_reply("fictional","server-only","gpt-5-mini",
                    lambda *a, **kw: io.BytesIO(json.dumps({**envelope, **changes}).encode()),
                    1000,"low","fixture")
                self.assertEqual(result,expected)

    def test_staging_ignores_funded_settings_and_blocks_analysis(self):
        from server import configure

        with ThreadingHTTPServer(("127.0.0.1", 0), Handler) as server:
            with patch.dict(os.environ, {"NOVA_CLOUD_CREDIT_CYCLE": "funded",
                                         "NOVA_CLOUD_ANALYSIS_APPROVED": "true",
                                         "NOVA_CLOUD_TEACHER_MODEL": "gpt-5-mini",
                                         "OPENAI_API_KEY": "synthetic-key"}), \
                 patch("server.secret", return_value="t" * 32) as read_secret, \
                 patch("server.Budget") as budget, patch("server.analyze") as upstream:
                configure(server, staging=True)
                worker = Thread(target=server.serve_forever, daemon=True)
                worker.start()
                conn = HTTPConnection("127.0.0.1", server.server_port, timeout=3)
                try:
                    conn.request("GET", "/health")
                    response = conn.getresponse()
                    self.assertEqual(response.status, 200)
                    response.read()
                    conn.request("GET", "/guardian/status")
                    response = conn.getresponse()
                    self.assertEqual(response.status, 401)
                    response.read()
                    headers = {"Authorization": "Bearer " + "t" * 32}
                    conn.request("GET", "/guardian/status", headers=headers)
                    response = conn.getresponse()
                    self.assertEqual(response.status, 200)
                    status = json.loads(response.read())
                    self.assertFalse(status["analysis_enabled"])
                    self.assertEqual(status["model"], "staging")
                    self.assertIsNone(status["budget"])
                    conn.request("POST", "/guardian/analyze",
                                 json.dumps({"message": "synthetic", "consent": True}), headers)
                    response = conn.getresponse()
                    self.assertEqual(response.status, 503)
                    response.read()
                    read_secret.assert_called_once_with("NOVA_CLOUD_TEACHER_TOKEN")
                    budget.assert_not_called()
                    upstream.assert_not_called()
                finally:
                    conn.close()
                    server.shutdown()
                    worker.join()

    def test_limiter_reopens_at_window_boundary(self):
        time = [0]
        limiter = RequestLimiter(limit=1, window=60, clock=lambda: time[0])
        self.assertTrue(limiter.admit())
        time[0] = 59
        self.assertFalse(limiter.admit())
        time[0] = 60
        self.assertTrue(limiter.admit())
