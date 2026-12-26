import http.client
import unittest
from urllib.error import HTTPError, URLError
from novaos109_recovery_retry import retry_read

class ReadRetry(unittest.TestCase):
    def test_transient_disconnect_retries_complete_get(self):
        calls=[]; delays=[]
        def get():
            calls.append(1)
            if len(calls)==1: raise http.client.RemoteDisconnected("fixture")
            return b"exact"
        self.assertEqual(retry_read(get, sleep=delays.append),b"exact")
        self.assertEqual(len(calls),2)
        self.assertEqual(delays,[2])
    def test_bounded_retry_and_no_partial_result(self):
        calls=[]; delays=[]
        def get():
            calls.append(1)
            raise http.client.IncompleteRead(b"partial",10)
        with self.assertRaises(http.client.IncompleteRead):retry_read(get,sleep=delays.append)
        self.assertEqual(len(calls),4)
        self.assertEqual(delays,[2,4,8])
    def test_nontransient_failure_not_retried(self):
        for failure in [ValueError("digest mismatch"),HTTPError("https://example.invalid",302,"redirect",{},None),
                        HTTPError("https://example.invalid",403,"denied",{},None),
                        URLError("certificate failure")]:
            delays=[]
            def get():raise failure
            with self.subTest(failure=failure),self.assertRaises(type(failure)):
                retry_read(get,sleep=delays.append)
            self.assertEqual(delays,[])
    def test_http_503_and_wrapped_timeout_recover(self):
        values=iter([HTTPError("https://example.invalid",503,"unavailable",{},None),
                     URLError(TimeoutError("timeout")),b"exact"])
        def get():
            v=next(values)
            if isinstance(v,Exception):raise v
            return v
        delays=[]
        self.assertEqual(retry_read(get,sleep=delays.append),b"exact")
        self.assertEqual(delays,[2,4])

if __name__=="__main__":unittest.main()
