"""Materialize only pinned public Maven dependencies for isolated diagnostic tests.
No protected certification context, fixture, credentials or evidence admission is invoked.
"""
import os
from novaos_security_shard_runtime import prepare_compose

if __name__ == "__main__":
    if not (
        os.environ.get("GITHUB_ACTIONS") == "true"
        and os.environ.get("GITHUB_REPOSITORY") == "traynor1987/Private-gallery-"
        and os.environ.get("GITHUB_REF") == "refs/heads/diagnostic/build106-certification-50165599095"
    ):
        raise SystemExit("Diagnostic dependency preparation requires its disposable runner")
    prepare_compose()
