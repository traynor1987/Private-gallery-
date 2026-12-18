import json
import io
from contextlib import redirect_stdout
import os
import pathlib
import stat
import socket
import tempfile
import threading
import unittest
from unittest.mock import patch

from server import Handler, UnixTeacherServer, configure
from legacy_socket_client import UnixConnection, verify, CYCLE

class LocalDiagnosticTest(unittest.TestCase):
    def test_paid_failure_only_prints_allowlisted_stage_and_numeric_status(self):
        budget = {"cycle": CYCLE, "expires_at":1797897600, "expired":False,
                  "paid_requests_halted":False,"funded_allowance_micro_usd":5000000,
                  "configured_spending_limit_micro_usd":5000000,"monthly_spending_limit_micro_usd":5000000,
                  "approved_request_limit":1,"request_reservation_micro_usd":102000,
                  "approved_requests_remaining":1,"remaining_micro_usd":5000000,
                  "reserved_upper_bound_micro_usd":0,"monthly_exposure_micro_usd":0}
        ready = {"analysis_enabled":True,"assistant_available":True,"model":"gpt-5-mini",
                 "cloud_teacher":{"manual_only":True,"automatic_uploads":False},"budget":budget}
        for diagnostics, expected in [
            ({"diagnostic_stage":"provider_http","provider_http_status":404},"provider_http"),
            ({"diagnostic_stage":"private-text","provider_http_status":"private-text"},None),
        ]:
            with self.subTest(diagnostics=diagnostics), patch("legacy_socket_client.Path.read_text",return_value="secret"), \
                 patch("legacy_socket_client.request",side_effect=[(401,{}),(200,ready),(502,diagnostics)]) as req, \
                 redirect_stdout(io.StringIO()) as output:
                with self.assertRaises(ValueError):
                    verify(True)
                self.assertEqual(req.call_count,3)
                self.assertNotIn("private-text",output.getvalue())
                self.assertNotIn("secret",output.getvalue())
                if expected:
                    self.assertIn(expected,output.getvalue())
                    self.assertIn("404",output.getvalue())

class LunaMigrationTest(unittest.TestCase):
    def test_disabled_migration_checks_consumed_ledger_without_post(self):
        from legacy_socket_client import verify_preserved
        import sqlite3
        with tempfile.TemporaryDirectory() as directory:
            db = str(pathlib.Path(directory)/"budget.db")
            with sqlite3.connect(db) as conn:
                conn.execute("CREATE TABLE request_reservations(id,cycle,state,bound,actual)")
                from legacy_socket_client import REQUEST_ID,CYCLE
                conn.execute("INSERT INTO request_reservations VALUES(?,?,?,?,?)",
                             (REQUEST_ID,CYCLE,"uncertain",102000,None))
            budget = {"cycle":CYCLE,"expires_at":1797897600,
                      "funded_allowance_micro_usd":5000000,"configured_spending_limit_micro_usd":5000000,
                      "monthly_spending_limit_micro_usd":5000000,"approved_request_limit":1,
                      "approved_requests_remaining":0,"reserved_upper_bound_micro_usd":102000,
                      "monthly_exposure_micro_usd":102000,"request_reservation_micro_usd":211000}
            ready = {"model":"gpt-6-luna","analysis_enabled":False,"assistant_available":True,
                     "cloud_teacher":{"manual_only":True,"automatic_uploads":False,"automatic_analysis_enabled":False},
                     "budget":budget}
            for approval in (0,1):
                budget["approved_requests_remaining"] = approval
                with patch("legacy_socket_client.Path.read_text",return_value="secret"), \
                     patch("legacy_socket_client.request",side_effect=[(401,{}),(200,ready)]) as req:
                    if approval == 0:
                        verify_preserved("gpt-6-luna", db)
                    else:
                        with self.assertRaises(ValueError): verify_preserved("gpt-6-luna",db)
                    self.assertEqual([c.args[0] for c in req.call_args_list], ["GET","GET"])
            with sqlite3.connect(db) as conn:
                self.assertEqual(conn.execute("SELECT state,bound,actual FROM request_reservations").fetchall(),
                                 [("uncertain",102000,None)])

class SocketTest(unittest.TestCase):
    def setUp(self):
        try:
            with socket.socket(socket.AF_UNIX, socket.SOCK_STREAM):
                pass
        except PermissionError:
            self.skipTest("Execution environment prohibits AF_UNIX; requires VPS test")

    def test_actual_http_auth_and_stale_socket(self):
        with tempfile.TemporaryDirectory() as directory:
            path = str(pathlib.Path(directory) / "brain.sock")
            token = "a" * 64
            with patch.dict(os.environ, {"NOVA_CLOUD_TEACHER_TOKEN": token}, clear=True):
                with UnixTeacherServer(path, Handler) as server:
                    configure(server, staging=True)
                    thread = threading.Thread(target=server.serve_forever, daemon=True)
                    thread.start()
                    try:
                        self.assertEqual(stat.S_IMODE(os.stat(path).st_mode), 0o660)
                        for endpoint, auth, expected in (
                            ("/health", None, 200), ("/assistant/ask", None, 401),
                            ("/assistant/ask", token, 200),
                        ):
                            connection = UnixConnection(path)
                            connection.request("GET", endpoint, headers={"Authorization": "Bearer "+auth} if auth else {})
                            response = connection.getresponse()
                            self.assertEqual(response.status, expected)
                            data = json.loads(response.read())
                            if auth:
                                self.assertFalse(data["analysis_enabled"])
                            connection.close()
                        with self.assertRaises(ValueError):
                            UnixTeacherServer(path, Handler)
                    finally:
                        server.shutdown()
                        thread.join()
                with UnixTeacherServer(path, Handler):
                    pass
    def test_refuses_non_socket(self):
        with tempfile.TemporaryDirectory() as directory:
            path = pathlib.Path(directory) / "brain.sock"
            path.write_text("not a socket")
            with self.assertRaises(ValueError):
                UnixTeacherServer(str(path), Handler)
            self.assertEqual(path.read_text(), "not a socket")

if __name__ == "__main__":
    unittest.main()
