# Minimum candidate owned-runtime notice and recipient-source record

**Status: review-only, admission pending.** Native V6 exact source repeat and both model self-export diagnostics are green; neither run retained binary deliverables or gave redistribution permission.

## Candidate choice and scope

Select only the deterministic owned ORT AAR candidate with SHA-256 `8b33e6cf5cf80192121453faa766a19b60351a20e36e00a4d68033010d9b874e`, 41,165,668 bytes, if and when the guarded builder materializes it and verifies its actual native/payload inventory against the V6 merge report. The V6 report contains 17 merged entries, exact native payload hashes repeated from V5 and 59 normalized Java classes. Its hypothetical binary was not emitted. The separate dual-model run used the different publisher AAR SHA-256 `04a4617a9c797cf49225595e45b5546081cb34c86ac817581141577d3b7dbfe2`; do not assert owned-runtime inference on that basis. The two locally repeated raw single-ABI AAR containers do not match V5 raw ZIP bytes; the native entries and Java JAR do. No publisher equivalence is implied.

## Proposed notice files, pending independent obligation disposition

Retain the current 20 review notice files and their exact digests, with the following changes/additions for the **owned** rather than publisher runtime. Do not add this draft or hashes to a shipping allowlist without explicit review and test coverage.

- ORT MIT LICENSE and omnibus exact source copyright files: current bytes already equal V5 captured source files, independently rehashed. Maintain both.
- One additional conservative exact installed-target copyright supplement, `Owned-ORT-vcpkg-target-copyrights.txt` (SHA-256 `8b13977ec5e22b1fdafd317270a6d53b702dd990d92592614a0b67ef0c16eb10`); 23 target installed component copyright files identical across both ABIs, deduplicated into 18 exact-text sections. Includes coverage for headers and installed components as a conservative evidence set, not a claim all are shipped. Actual extraction confirms ORT, XNNPACK, Abseil, cpuinfo, ONNX, protobuf, pthreadpool, RE2 and NDK runtime archives; also KleidiAI on ARM64. The existing fp16/psimd/pthreadpool/Eigen specific references remain separate. Preserve exact adjacent pthreadpool historical license as already reviewed, not a false exact LICENSE at the selected commit.
- NDK r28 exact installed compiler and sysroot notice evidence from sibling review directory `../v5-source-diagnostic-review/`: LLVM prebuilt notice and sysroot notice, plus root/toolchain broad inventories as conservative coverage candidates; all exact bytes already captured. Review compiler-rt, libc++, libc++abi, libunwind and applicable legacy notices. Exact LLVM source: https://android.googlesource.com/toolchain/llvm-project/+/97a699bf4812a18fb657c2779f5296a4ab2694d2. Installed Python tool licenses not asserted as shipped. Prefer actual linked-scope coverage; broader SDK inventories can be retained as a conservative supplement if independent review accepts them.
- ARM64 KleidiAI exact Apache-2.0 text `KleidiAI-v1.4.0-Apache-2.0.txt`; include Arm Limited and/or affiliates copyright 2024–2025 from all ten extracted source files on source commit a2ad941a8e6fd362878071144bbe229e59e306d8. BSD template retained as evidence only, not independent attribution; reconcile actual source/header terms and apply the real attribution already in ORT source omnibus. Source: https://github.com/ARM-software/kleidiai/tree/a2ad941a8e6fd362878071144bbe229e59e306d8. Review final embedded header/generated code and modifications.
- Replace the old publisher-specific Eigen source-availability draft with a finalized owned-source notice after confirming recipient access. Exact corrected candidate is `../v5-source-diagnostic-review/Eigen-owned-source-availability-draft.txt`; see below.
- Model notice: existing exact Model-Provenance.txt reflects both graphs; add the independently observed model export tool attribution draft in this directory if independent review finds the graph constitutes relevant copied/generated implementation material. It supplies exact source paths/commits, not proof of tool wheel byte provenance. Final attribution should not claim that build-only tools ship. TinyCLIP/CLIP/Marqo original model and tokenizer notices remain required. Prior fine-tune checkpoint exact identity and training rights disposition are still open, as explicitly recorded in the established gate.

See `v6-independent-receipt.json` for exact notice hashes, complete report and artifact metadata. Supplemental V5 candidate file SHA-256s:
- NDK-r28-LLVM-prebuilt-NOTICE.txt: `f96f763beb66a7ba7a667647fc64c0226ace875e590c831fdd9579ec1c1d91e1`
- NDK-r28-sysroot-NOTICE.txt: `00342a7dc1370cd33e613f24e6367feb5c001c1858f8e14f73cc9b0ab106e6f5`
- NDK-r28-root-NOTICE.txt: `d8bfe075f09b1a64be034327085219f894133c5f13bf14fd026fb8eb60e44d32`
- NDK-r28-NOTICE.toolchain.txt: `69f10d9ba1dd4b21b886b680926056ba43fe37dbbb7e41edf548a39125a17f2a`
- KleidiAI-v1.4.0-Apache-2.0.txt: `074e6e32c86a4c0ef8b3ed25b721ca23aca83df277cd88106ef7177c354615ff`
- KleidiAI-v1.4.0-BSD-3-Clause-template.txt: `5a93d5831e1297ab10fe643e1a631e83be392896da14ee2951285a79012df69d`
- Eigen-owned-source-availability-draft.txt: `e148e2f072b03015304df8586e2e54d4d6d8c4661cf804e3d1b3b08089173b14`

## Recipient source route — concrete, not yet operational

For MPL-covered Eigen executable form, the source recipient must receive a timely, reasonable route to corresponding source including any applicable modifications. Official license: https://www.mozilla.org/MPL/2.0/ (section 3.2); FAQ https://www.mozilla.org/en-US/MPL/2.0/FAQ/. Obtain the exact upstream source archive using:
https://gitlab.com/libeigen/eigen/-/archive/1d8b82b0740839c0de7f1242a3585e3390ff5f33/eigen-1d8b82b0740839c0de7f1242a3585e3390ff5f33.tar.gz
- SHA-256 `c8adb6532fbfacd2ec1418c66404159b00c34d855bdc19cefa1f0db0e5e0aa5f`.
- Expected portfile SHA-512 `26a0d86ece9a28c93d64ee3e6ff96276b096a80e34fa2f3c474638824ffa2c56e582d9b2b9ffbb73b18a28b4828b827654b65a3471bc83505c48feab26fb836d`.
- Source tree mirror: https://github.com/eigenteam/eigen-git-mirror/tree/1d8b82b0740839c0de7f1242a3585e3390ff5f33 . This is an alternative immutable source locator; it is not a guaranteed continuing service.
- ORT vcpkg portfile: https://github.com/microsoft/onnxruntime/blob/f217402897f40ebba457e2421bc0a4702771968e/cmake/vcpkg-ports/eigen3/portfile.cmake . No PATCHES in reviewed portfile; only installed CMake configuration adjustment. Both V5 builds downloaded that exact archive and used EIGEN_MPL2_ONLY. Both V6 runs repeated matching source-manifest and downloaded archive digests. Verify final covered source is unmodified and preserve any covered changes before distribution.

Proposed **private owner delivery**: materialize the exact archive without executing it, rehash both algorithms, include the five existing COPYING files and applicable covered modifications (or explicit verified no-modification disposition) as an accompanying source bundle accessible to the same recipient, and include a durable recipient-access contact/equivalent location in the final in-app notice. Keep archive access functional for recipient. Owner to select/authorize the private delivery route; external publication is not requested or authorized. An upstream URL alone might be sufficient only if independent review establishes continued practical recipient availability; no such decision is asserted. V5/V6 intentionally discarded archives, so no durable source package is yet retained.

## Exact remaining decision items

1. Guarded materialization and x86_64 combined runtime test using the actual owned AAR plus final model pins; physical Fold runtime/accuracy and recipient test under the existing gates.
2. Independent disposition that notice set and recipient source route meet redistribution obligations for actual owned runtime and both model assets, including graph/tool attribution and earlier model lineage, not just checksum equality.
3. Owner choice of private source delivery route and any separate authorization for future production signing/publication. Final notice digests, owned AAR and all release gate inputs must match the exact independently reviewed artifact; no preemptive approval.
4. Preserve Build 106, verified security controls and all existing gates. No paid AI or production signing/publication was undertaken by this review.

This is an engineering evidence record, not legal advice or distribution clearance.
