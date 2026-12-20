# V7 dependency-throttle correction — inactive review proposal

**No active workflow, retry, APK, admission or release is authorized by this branch.** Existing failed V7 and Build 106 remain unchanged.

## Exact failure and receipts

Run 50644041509, wrapper 458915fe8ff651ba5720489ae13b44b45c5b1bef, job 156270511749 failed in step 5 at the x86_64 native build. Ninja reached task 697/1063 linking libonnxruntime.so, then task 698/1063 generating onnxruntime.jar failed in the upstream Gradle 8.7 `clean jar -x test` invocation. The ONNX Runtime root build's Gradle plugin classpath failed resolving transitive Spotless/durian, JGit and Maven-settings dependencies: all reported HTTP 429 from Maven Central via plugins.gradle.org, not ConvInteger, source/linker mismatch or Android inference. Later tasks were skipped. Metadata-only artifact 17374850188, 33823 bytes, SHA-256 f5542808682c5998f0143b158954decde95cd41c28d268c044c5dd5839c71905; cleanup succeeded. No complete V7 canonical AAR or Android receipt exists. Prior V6 metadata and prior publisher-runtime model results remain valid in their original scope only.

## Suggested successor wrapper change (not active)

Review the included helper and tests independently. At the point inside each exact clean ABI build where V7 has already fetched pinned ORT/vcpkg source, set exact JDK/NDK and created the pinned Python environment, and unset build credentials, immediately before the original native build command:

```bash
(
  cd "$root/ort/java"
  python "$helper/retry-429-review/retry_ort_gradle_429.py" \
    --mode preflight --log-prefix "$merge/evidence/$TARGET_ABI-gradle-preflight" \
    -- ./gradlew --console=plain --no-daemon help
)
```

An exact dependency/configuration preflight using the upstream wrapper (no source modifications, no dependency version or repository substitution) resolves the failed classpath before expensive C++ compilation. New logs are per-attempt diagnostic text only. The helper permits at most two bounded 30s/60s transient retries and refuses unknown/mixed errors, non-Maven-Central URLs, other non-429 responses, source/task failures, missing shape or logs above 16 MiB. No new cache restoration/save, binary cache or source download path is introduced. The local upstream Gradle wrapper may populate its ordinary same-job dependency cache; it does not import native artifacts from another runner.

If independent review accepts the same-run recovery semantics, replace just the original invocation `python tools/ci_build/build.py "${args[@]}" 2>&1 | tee "$root/evidence/build-log.txt"` with:

```bash
python "$helper/retry-429-review/retry_ort_gradle_429.py" \
  --mode native --log-prefix "$merge/evidence/$TARGET_ABI-build-attempt" \
  -- python tools/ci_build/build.py "${args[@]}" 2>&1 | tee "$root/evidence/build-log.txt"
```

The exact original native configure/build arguments, source location, runner-local ABI scratch, linker-launcher, toolchain and evidence remain unchanged. Native-mode fallback is restricted to precisely the failing Ninja java/build/libs/onnxruntime.jar target and matching Gradle classpath 429; any other or additional Ninja target failure is rejected. It only retries the identical command in the same original runner/scratch, not using binaries from prior runs. Same-run Ninja may reuse already built objects under its identical original commands, as ordinary build continuation. If the independent lane requires a wholly new clean compile even after this classpath-only failure, do not activate native-mode fallback; use only early preflight and exact original build command. Never weaken original complete per-ABI source/link/tool equality, raw native/library and Java entry byte checks, canonical AAR identity, model byte checks, runtime tests, manifests, admission guard or cleanup. The successor must preserve one authorized first attempt, exact isolated source/diff and actor/ref/parent/tree guards; create a separate reviewed wrapper branch rather than rerunning failed V7.

## Local host regression evidence

13 unittest fixtures passed under ordinary Python and 13 under optimized Python (no external requests). Includes actual subprocess exit capture; exact matching dependency failure; all-429/mixed, 403, 404, SSL/offline, unrelated target/project and malformed log refusal; same-command retry bounded and persistent failure returned. The raw V7 failure log slice, after stripping GitHub timestamp/control formatting, was separately classified as retryable in native mode, without downloading any binary. Helper SHA-256 e4ff4e06ee0d117283d19e2a00104bd6b3ac93e75e64c8dfa46580d690e1e85e. Test SHA-256 58a6ff659d34f4e521f406bf866f897148e4c0316a1dff7893eb74eedbaa827c. This demonstrates classifier/retry control behavior, not Gradle resolution or Android build success.

No activation or trigger is included. Independent review plus new exact-wrapper authorization is still required for a successor diagnostic execution. No production admission, signing, publication or paid AI.
