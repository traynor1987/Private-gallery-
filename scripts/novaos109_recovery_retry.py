"""Bounded retry for recovery-only read-only exact evidence transport."""
import http.client
import socket
import time
from urllib.error import HTTPError, URLError

TRANSIENT = (http.client.RemoteDisconnected, http.client.IncompleteRead,
             ConnectionResetError, ConnectionAbortedError, TimeoutError)
DELAYS = (2, 4, 8)


def is_transient(error):
    if isinstance(error, HTTPError):
        return error.code in (408, 500, 502, 503, 504)
    if isinstance(error, URLError):
        error = error.reason
    if isinstance(error, socket.gaierror):
        return error.errno == socket.EAI_AGAIN
    return isinstance(error, TRANSIENT)


def retry_read(operation, *, sleep=time.sleep):
    """Return a complete successful GET or propagate the original failure."""
    for attempt in range(len(DELAYS)+1):
        try:
            return operation()
        except (HTTPError, URLError, *TRANSIENT, socket.gaierror) as error:
            if attempt == len(DELAYS) or not is_transient(error):
                raise
            if isinstance(error, HTTPError):
                error.close()
            print(f"Transient read-only evidence transport failure ({type(error).__name__}); retry {attempt+1}/{len(DELAYS)}",flush=True)
            sleep(DELAYS[attempt])
