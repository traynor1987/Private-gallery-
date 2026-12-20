#!/usr/bin/env python3
"""Review-only retry helper for ONNX Runtime Gradle classpath HTTP 429.

Do not activate until separately reviewed. Never changes the caller's command,
cwd, env, dependency versions, source, Gradle repository or evidence pins.
"""
import argparse
import pathlib
import re
import subprocess
import sys
import time

FAILURE = "FAILURE: Build failed with an exception."
ROOT = "A problem occurred configuring root project 'onnxruntime'."
CLASSPATH = "> Could not resolve all artifacts for configuration ':classpath'."
COORD = re.compile(r"> Could not resolve [A-Za-z0-9_.-]+:[A-Za-z0-9_.-]+:[A-Za-z0-9_.+-]+\.")
RESOURCE = re.compile(r"> Could not get resource 'https://plugins\.gradle\.org/m2/([A-Za-z0-9_./+-]+)'\.")
GET = re.compile(r"> Could not GET 'https://repo\.maven\.apache\.org/maven2/([A-Za-z0-9_./+-]+)'\. Received status code 429 from server: Too Many Requests")
REQUIRED = re.compile(r"project : > [A-Za-z0-9_.:+ >-]+")
JAR_TARGET = re.compile(r"FAILED: (?:/[A-Za-z0-9_.+-]+)+/java/build/libs/onnxruntime\.jar")
BACKOFF_SECONDS = (30, 60)
MAX_LOG_BYTES = 16 * 1024 * 1024


def retryable(log: str, mode: str) -> bool:
    """Fail closed on mixed/unknown failures; only this captured Gradle shape."""
    if log.count(FAILURE) != 1:
        return False
    ninja_failures = [line.strip() for line in log.splitlines()
                      if line.strip().startswith("FAILED:")]
    if mode == "native":
        if len(ninja_failures) != 1 or JAR_TARGET.fullmatch(ninja_failures[0]) is None:
            return False
        if "ninja: build stopped: subcommand failed." not in log:
            return False
    elif mode == "preflight":
        if ninja_failures:
            return False
    else:
        return False
    try:
        block = log.split(FAILURE, 1)[1].split("* What went wrong:", 1)[1].split("* Try:", 1)[0]
    except IndexError:
        return False
    if "* Try:" not in log:
        return False
    lines = [line.strip() for line in block.splitlines() if line.strip()]
    if lines[:2] != [ROOT, CLASSPATH]:
        return False
    # Each error must follow the known nested Gradle dependency resolution
    # structure; any unrelated/ambiguous leaf (offline, SSL, 403, 404, compile
    # failure, unknown transitive failure) ends the lane, without a retry.
    i = 2
    groups = 0
    while i < len(lines):
        if i + 5 >= len(lines) or COORD.fullmatch(lines[i]) is None:
            return False
        coord = lines[i]
        if lines[i + 1] != "Required by:":
            return False
        j = i + 2
        if REQUIRED.fullmatch(lines[j]) is None:
            return False
        while j < len(lines) and REQUIRED.fullmatch(lines[j]) is not None:
            j += 1
        if j + 2 >= len(lines) or lines[j] != coord:
            return False
        resource = RESOURCE.fullmatch(lines[j + 1])
        get = GET.fullmatch(lines[j + 2])
        if resource is None or get is None or resource.group(1) != get.group(1):
            return False
        groups += 1
        i = j + 3
    return groups > 0


def capture(command: list[str], log_path: pathlib.Path) -> int:
    # Fresh per-attempt text logs. No secret/env printing, no mutation of
    # command or environment, no cache import and no shell interpolation.
    with log_path.open("xb") as out:
        with subprocess.Popen(command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT) as process:
            if process.stdout is None:
                raise RuntimeError('Missing subprocess output pipe')
            while chunk := process.stdout.read1(65536):
                out.write(chunk)
                sys.stdout.buffer.write(chunk)
                sys.stdout.buffer.flush()
            return process.wait()


def run(command: list[str], mode: str, log_prefix: pathlib.Path,
        *, pause=time.sleep, execute=capture) -> int:
    if not command or mode not in ("preflight", "native"):
        raise ValueError("Missing immutable caller command or mode")
    for attempt in range(len(BACKOFF_SECONDS) + 1):
        path = log_prefix.with_name(f"{log_prefix.name}.attempt-{attempt+1}.txt")
        code = execute(command, path)
        if code == 0:
            return 0
        if (attempt >= len(BACKOFF_SECONDS)
                or not path.is_file() or path.stat().st_size > MAX_LOG_BYTES):
            return code
        try:
            log = path.read_text(encoding="utf-8", errors="strict")
        except (UnicodeError, OSError):
            return code
        if not retryable(log, mode):
            return code
        delay = BACKOFF_SECONDS[attempt]
        print(f"Exact Gradle classpath HTTP 429 only; bounded retry {attempt+1}, waiting {delay}s.",
              file=sys.stderr, flush=True)
        pause(delay)
    raise RuntimeError("Unreachable retry state")


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--mode", choices=("preflight", "native"), required=True)
    parser.add_argument("--log-prefix", type=pathlib.Path, required=True)
    parser.add_argument("command", nargs=argparse.REMAINDER)
    args = parser.parse_args()
    command = args.command[1:] if args.command[:1] == ["--"] else args.command
    return run(command, args.mode, args.log_prefix)

if __name__ == "__main__":
    sys.exit(main())
