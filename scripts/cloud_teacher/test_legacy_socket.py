import json
import os
import pathlib
import stat
import socket
import tempfile
import threading
import unittest
from unittest.mock import patch

from server import Handler, UnixTeacherServer, configure
from legacy_socket_client import UnixConnection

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
