"""HTTPS integration against the real existing backend handler; isolated owner token only."""
import json
import os
from http.server import ThreadingHTTPServer
from pathlib import Path
import ssl
import subprocess
import tempfile
from threading import Thread
import unittest
from unittest.mock import patch
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen

from budget import Budget
from server import Handler, RequestLimiter, configure


class GatewayReadinessHandler(Handler):
    def do_GET(self):
        if self.headers.get("Authorization"):
            self.server.authenticated_gets += 1
        if self.path == "/health" and self.server.independent_gateway:
            self.send_json({"status": "ok", "service": "nova-openai-gateway"})
        else:
            super().do_GET()


class Connection86Test(unittest.TestCase):
    def test_gateway_readiness_checks_its_manual_ledger_without_spending(self):
        with (
            tempfile.TemporaryDirectory(prefix="nova105-gateway-") as tmp,
            ThreadingHTTPServer(("127.0.0.1", 0), GatewayReadinessHandler) as server,
        ):
            server.independent_gateway = False
            server.authenticated_gets = 0
            server.owner_token = "gateway-test-token-" * 3
            server.model = "gpt-5-mini"
            server.analysis_enabled = True
            server.automatic_analysis_enabled = False
            server.limiter = RequestLimiter()
            server.budget = Budget(Path(tmp) / "budget.db", "synthetic-gateway", 100, 250_000,
                                   102_000, clock=lambda: 99, request_limit=2)
            token_file = Path(tmp) / "owner-token"
            token_file.write_text(server.owner_token)
            command = ["python3", str(Path(__file__).with_name("verify-assistant.py")),
                       f"http://127.0.0.1:{server.server_port}", "--require-gateway", "--token-file", str(token_file)]
            worker = Thread(target=server.serve_forever, daemon=True)
            worker.start()
            try:
                with patch("server.answer_question") as answer:
                    preflight = [arg if arg != "--require-gateway" else "--gateway-preflight" for arg in command]
                    probe = subprocess.run(preflight, capture_output=True, text=True, timeout=15)
                    self.assertEqual(1, probe.returncode)
                    self.assertIn("unexpected service", probe.stderr)
                    self.assertEqual(0, server.authenticated_gets)
                    probe = subprocess.run(command, capture_output=True, text=True, timeout=15)
                    self.assertEqual(1, probe.returncode)
                    self.assertIn("unexpected service", probe.stderr)
                    server.independent_gateway = True
                    probe = subprocess.run(preflight, capture_output=True, text=True, timeout=15)
                    self.assertEqual(1, probe.returncode)
                    self.assertIn("Disable paid analysis", probe.stderr)
                    server.analysis_enabled = False
                    probe = subprocess.run(preflight, check=True, capture_output=True, text=True, timeout=15)
                    self.assertFalse(json.loads(probe.stdout)["analysis_enabled"])
                    self.assertTrue(json.loads(probe.stdout)["manual_only"])
                    server.analysis_enabled = True
                    probe = subprocess.run(command, check=True, capture_output=True, text=True, timeout=15)
                    self.assertIsNone(json.loads(probe.stdout)["approved_requests_remaining"])
                    self.assertTrue(json.loads(probe.stdout)["assistant_budget_only"])
                    self.assertEqual(250_000, json.loads(probe.stdout)["remaining_micro_usd"])
                    self.assertEqual(2, server.budget.status()["approved_requests_remaining"])
                    server.automatic_analysis_enabled = True
                    probe = subprocess.run(command, capture_output=True, text=True, timeout=15)
                    self.assertEqual(1, probe.returncode)
                    self.assertIn("automatic uploads disabled", probe.stderr)
                    answer.assert_not_called()
            finally:
                server.shutdown()
                worker.join()

    def test_validated_tls_authenticated_status_and_staging_never_invoke_analysis(self):
        with tempfile.TemporaryDirectory(prefix='nova86-tls-') as tmp:
            root = Path(tmp)
            cert, key = root / 'cert.pem', root / 'key.pem'
            subprocess.run(['openssl', 'req', '-x509', '-newkey', 'rsa:2048', '-nodes',
                            '-keyout', str(key), '-out', str(cert), '-days', '1',
                            '-subj', '/CN=localhost', '-addext', 'subjectAltName=DNS:localhost'],
                           check=True, capture_output=True)
            with ThreadingHTTPServer(('127.0.0.1', 0), Handler) as server:
                token = 'synthetic-owner-token-' * 3
                token_file = root / 'owner-token'
                token_file.write_text(token)
                with patch('server.secret', return_value=token), patch('server.analyze') as analysis, \
                     patch('server.answer_question') as answer:
                    configure(server, staging=True)
                    tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
                    tls.load_cert_chain(cert, key)
                    server.socket = tls.wrap_socket(server.socket, server_side=True)
                    worker = Thread(target=server.serve_forever, daemon=True)
                    worker.start()
                    origin = f'https://localhost:{server.server_port}'
                    # Only this isolated test trusts its synthetic CA, with normal hostname verification.
                    trust = ssl.create_default_context(cafile=str(cert))
                    try:
                        with urlopen(origin + '/health', context=trust, timeout=3) as response:
                            self.assertEqual({'status': 'ok'}, json.load(response))
                        with self.assertRaises(URLError):
                            urlopen(origin + '/health', timeout=3)  # System trust rejects self-signed certificate.
                        with self.assertRaises(HTTPError) as rejected:
                            urlopen(origin + '/guardian/status', context=trust, timeout=3)
                        self.assertEqual(401, rejected.exception.code)
                        request = Request(origin + '/guardian/status', headers={'Authorization': 'Bearer ' + 'synthetic-owner-token-' * 3})
                        with urlopen(request, context=trust, timeout=3) as response:
                            status = json.load(response)
                            self.assertEqual('authenticated', status['status'])
                            self.assertEqual('staging', status['model'])
                            self.assertFalse(status['analysis_enabled'])
                            self.assertIsNone(status['budget'])
                        verification = subprocess.run(
                            ['python3', str(Path(__file__).with_name('verify-assistant.py')), origin,
                             '--token-file', str(token_file)],
                            env={**os.environ, 'SSL_CERT_FILE': str(cert), 'PYTHONDONTWRITEBYTECODE': '1'},
                            check=True, capture_output=True, text=True, timeout=15,
                        )
                        self.assertEqual({'authenticated': True, 'assistant_available': True, 'staging': True,
                                          'analysis_enabled': False, 'budget_reported': False, 'consent_denied': True},
                                         json.loads(verification.stdout))
                        question = Request(origin + '/assistant/ask',
                                           data=b'{"message":"Synthetic question","consent":true,"request_id":"8a7f1c99-5aaa-41a0-ae1f-cb092c39e2ca","protocol_version":2}',
                                           headers={'Authorization': 'Bearer ' + token, 'Content-Type': 'application/json'})
                        with self.assertRaises(HTTPError) as denied:
                            urlopen(question, context=trust, timeout=3)
                        self.assertEqual(503, denied.exception.code)
                        self.assertEqual('analysis_disabled', json.load(denied.exception)['error'])
                        analysis.assert_not_called()
                        answer.assert_not_called()
                    finally:
                        server.shutdown()
                        worker.join()


if __name__ == '__main__':
    unittest.main()
