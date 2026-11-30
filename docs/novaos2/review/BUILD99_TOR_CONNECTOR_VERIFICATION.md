# Build 99 Tor connector verification

**Decision requested on 30 November 2026.** The isolated x86_64 dependency passed the refusal regression, both live Tor cases in one Android 17 run, and the API 37 feature suite. The owner can now decide whether to integrate this exact source patch for production. The Fold uses arm64. Its library in the review AAR is the original publisher binary.

[Exact native patch](https://github.com/traynor1987/Private-gallery-/blob/b2b27bb98b9400f977aa71afbfb3d6ce6e3412ad/docs/novaos2/review/tor-control-connect-deadline.patch) · [Machine-readable receipts, including original JUnit XML and origin records](tor-connector-receipts.json) · [Wave A PR #87](https://github.com/traynor1987/Private-gallery-/pull/87)

## What ran

| Verification | Source | Result |
| --- | --- | --- |
| [Independent native builds and comparison](https://github.com/traynor1987/Private-gallery-/actions/runs/46459904555) | `b2b27bb98b9400f977aa71afbfb3d6ce6e3412ad` | Two clean x86_64 builds matched. The downloaded AAR and its embedded library independently matched both builders’ receipts. |
| [Isolated API 37 verification, attempt 2](https://github.com/traynor1987/Private-gallery-/actions/runs/46460447157/attempts/2) | `eb957bc208c5fa9cef9b007317561c956c7a58be` | 795 JVM tests, 33 device tests, launcher process restart and both Guardian checkpoints passed. |
| [Both live cases and refusal regressions, attempt 1](https://github.com/traynor1987/Private-gallery-/actions/runs/46470343399/job/142030176499) | PR `395d0927c2b8b3b2bb48048d1917683358e1bada`, harness `88480466fbcf68f21f97db7358d4f7d4871598e2` | Four named Android cases each ran once, with zero failures, errors or skips. The debug APK contained the independently rebuilt library. |
| [Wave A API 37 verification](https://github.com/traynor1987/Private-gallery-/actions/runs/46470342995) | Same PR commit, tree `d1c6f1c92e164772ac9c82d515718be76b3ab746` | 795 JVM tests, 33 device tests, launcher process restart and both Guardian checkpoints passed on the ordinary Wave A configuration. |

### Live receipts

| Case | Time | Device and origin evidence |
| --- | ---: | --- |
| Packaged JNI connector | 0.117 s | A persistent refusal returned in 105 ms. The test observed the native retry waiting, enabled listening on that same inode, and exchanged a byte through the returned blocking descriptor. |
| Refused readable control socket | 0.064 s | The bound socket refused until it listened. The test checked its inode and the connected peer’s PID and UID. |
| VPN → Tor → VPN | 69.105 s | The device rendered the Tor page. The origin received one GET for `/script-probe` and completed one 86-byte HTTP 200 response. The test also verified child and token retirement, sink release and absence of the old session cookie in the new VPN session. |
| Private Tor app | 163.429 s | The origin received seven GETs for `/interactive` and completed seven 1,005-byte HTTP 200 responses. The test exercised the separate authenticated child, catalogue operations and revocation. Three readiness GETs for `/` were counted separately. |

Every target GET matched a completed write by server process and request ID. The payload hashes matched the fixture source. The mode-switch trace recorded the descriptor arriving, stream 60 succeeding, and that stream closing with remote reason `DONE`. A further stream was pending when the page assertion completed. The app logged a SOCKS EOF during the return transition. The EOF line carries no stream ID. It followed the successful target response and the device’s render assertion. [Original live evidence archive](https://github.com/traynor1987/Private-gallery-/actions/runs/46470343399/artifacts/15404910610)

## What caused the earlier failures

The original mode switch reached an authenticated Tor session with WireGuard disconnected. While the test waited for the Tor page, the client logged an I/O error during the SOCKS CONNECT reply and the page assertion expired. That archive lacks a per-request origin ledger and client circuit trace. It cannot tie the original I/O line to a particular HTTP request, directory or relay. A later run of the deadline candidate completed the switch and served the target HTTP 200. In that same run, the private-app client timed out reading the SOCKS reply before issuing its HTTP readiness request. Its target ledger recorded zero GETs for `/interactive`. [Original failure](https://github.com/traynor1987/Private-gallery-/actions/runs/46454385150) · [First deadline-candidate origin records](https://github.com/traynor1987/Private-gallery-/actions/runs/46460664592/artifacts/15399948047)

The original fixture admitted its first directory acknowledgement while other uploads could still be pending. In the instrumented comparison, 15 of 16 uploads were outstanding at the first acknowledgement. All 16 had completed by 110.055 s. On that run the lifecycle case stopped at the initial VPN address field, before switching to Tor. The private-app case reached the readiness origin and then stopped at address entry. Neither sent its target GET. The candidate test harness now locates the editable ancestor of the browser’s Go control in the app window, verifies focus and reads the complete address back before submission. The workflow records foreground ownership. The test opens a separate authenticated control connection to the same Tor instance solely to subscribe to events. The passing run confirmed all 16 directory uploads and real delivery to both target paths. These observations establish the early publication and UI selection problems. The historical relay-level cause remains unverified. [Comparison evidence](https://github.com/traynor1987/Private-gallery-/actions/runs/46464591482/artifacts/15401368108)

## Patch identity and security scope

| Item | SHA-256 |
| --- | --- |
| Reviewed native patch | `178478c153d63ff084d22ffe2dd7e23d2a7e8b610dc0530ff8732b254e247f5b` |
| Upstream JNI source | `56b2ada79bc967114b4d4867153b42d742ee480bc9a771de277480a156bbeab0` |
| JNI source after exact patch application | `6b082dbad4a46b5b7efb85db0147c09825d8414a635ccbab19b5920d7fb72050` |
| Original publisher AAR | `28ff2bb6d4d42eabe57183dedd7a97fce77e8ce4b6f5af6fa03993b3ca054edd` |
| Isolated emulator AAR | `ee8892ba8950c295a4e2bf4416ecdbdbc08716ec2a5fc76b7c027df9d58bde8b` |
| Rebuilt x86_64 libtor.so | `6a31759d6ee8f8a1d727bd943ba4322d2bbd4cf31cf53eac0ed873e575d252bd` |
| Live-test debug APK | `56e5054be8c691d2c19ae1c7108c08daf3e2de1e2eb06c6ef21c779ce5adbc38` |
| Protected HiddenTorService.kt on main, Wave A and the harness | `dcf18efe3cdb4707e2aae2331e17e371d67b283d94172d13178b6294107a1dee` |

The build pins tor-android commit `0340ba1609cb73e663e202a316d083803e399db4`, its Tor source at `4a522a3ca491c6c04d4a44cb006b92101c42efc1`, and Android NDK `30.0.16248370`. Only the upstream JNI local control connector changes. It uses a nonblocking Unix-domain socket and one monotonic 150 ms deadline across connect attempts and waits. Only connection refusal is retried, up to ten retries at 10 ms intervals. Late success is rejected and the descriptor is closed. An on-time descriptor regains blocking mode and retains close-on-exec before Tor authenticates it. Both builders tested a deadline crossed during a wait, a late successful connect and an on-time success. The production Tor service, control authentication, VPN process isolation and network-sink configuration retain their reviewed state. The dependency substitution applied to debug builds in disposable runners. [Pinned build recipe](https://github.com/traynor1987/Private-gallery-/blob/b2b27bb98b9400f977aa71afbfb3d6ce6e3412ad/scripts/tests/build-tor-candidate.sh)

## Production gate

Production main is `b19610a7efb3df53edcec2610402c69ea8e1199c`. The published release is NovaOS 1.7.51, Build 97. Approval requested here covers integrating the reviewed source patch for the supported release ABIs. Build 99 still needs evidence for those binaries, the full mandatory Android 17 suite at the frozen release source, and the protected populated upgrade rehearsal. The full workflow on this verification commit was skipped. Signing, publication through the existing updater and physical Galaxy Z Fold acceptance follow the repository’s release process. [Full workflow on this head](https://github.com/traynor1987/Private-gallery-/actions/runs/46470343420) · [Last executed full gate](https://github.com/traynor1987/Private-gallery-/actions/runs/46351278971) · [Release controls](https://github.com/traynor1987/Private-gallery-/blob/395d0927c2b8b3b2bb48048d1917683358e1bada/docs/novaos2/BUILD99_RELEASE.md)
