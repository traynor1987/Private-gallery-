# Build 107 offline photo model: native and checkpoint review

Status: **PENDING — review evidence only. No model or native binary redistribution
approved.** This supplements the existing six candidate notices without replacing
their exact upstream bytes. No release admission or build configuration is changed.

## Model checkpoint evidence

The exact artifact SHA-256 values already qualified for offline inference are in
`photo-model-release-admission.json`. Public repository pointer metadata supplies
further evidence below; these upstream weight bytes were neither fetched nor
executed during this review.

| Item | Exact observed revision and pointer SHA-256 | What this establishes |
| --- | --- | --- |
| TinyCLIP export UINT8 | onnx-community/… at `9463a9c508a344c837ffefe9d724f3827bf2dc79`; `10921310ddef06557ec1598d1260470a0a4db53f70ffe0deb60b946dcad6d27a` | Public Xet pointer agrees with locally qualified export digest. |
| TinyCLIP upstream original PyTorch | wkcn/… at `74d7c575bc5e76cc4c4830bf461518c5c130f474`; `45d832b8c61a631df7b739fecd3fe895a92e57e3a3f318ede459ee0ca6e9c565` | Observed historical pointer; do not deserialize untrusted pickle. |
| TinyCLIP upstream safetensors | converter PR `78ba87575a35049b13759cca5756ca2c7683daa9`; `9339ee3d736344d0ddcaa6c03edc9f89688f08caaea5401220885233da726fcc` (93,812,468 bytes) | Safe serialization candidate added to upstream by verified merge `a2a8c6eaa2549ad66eb7c31b85022bf58273a26c`. PR describes equivalent tensors; we have not verified tensor equivalence ourselves. |
| Marqo upstream exact declared source | `0c26ec22111b83f106d72a55f611ec35962bcb65`; `6bf2e0f64a1d20169736c2836e3a787b12379fdc08ba87f7d94a7a3d58eeefce` (22,404,720 bytes) | Immutable upload changed source pointer from `97e913495d9ee41d6fe302e97ebdb16ea323d02287f87c97fcfc58f5f1a7b767`. Exact ONNX exporter card cites the new source revision; do not substitute older equal-length weights. |
| Earlier ViT base, observed | timm/… at `04f38f7a725adc1d53a71a943395bd47041f66ce`; `71e1fde304f87907d1956f576b6400c182581a7fb76d0ec9349115672212e49b` (23,175,188 bytes) | Immutable commit introduces safetensors and Apache-2.0 card declaration. Not proof of the exact base revision used during fine tuning. |

Primary public metadata links:

- https://huggingface.co/onnx-community/TinyCLIP-ViT-8M-16-Text-3M-YFCC15M-ONNX/blob/9463a9c508a344c837ffefe9d724f3827bf2dc79/onnx/model_uint8.onnx
- https://huggingface.co/wkcn/TinyCLIP-ViT-8M-16-Text-3M-YFCC15M/blob/74d7c575bc5e76cc4c4830bf461518c5c130f474/pytorch_model.bin
- https://huggingface.co/wkcn/TinyCLIP-ViT-8M-16-Text-3M-YFCC15M/blame/78ba87575a35049b13759cca5756ca2c7683daa9/model.safetensors
- https://huggingface.co/wkcn/TinyCLIP-ViT-8M-16-Text-3M-YFCC15M/commit/a2a8c6eaa2549ad66eb7c31b85022bf58273a26c
- https://huggingface.co/wkcn/TinyCLIP-ViT-8M-16-Text-3M-YFCC15M/discussions/1
- https://huggingface.co/Marqo/nsfw-image-detection-384/commit/0c26ec22111b83f106d72a55f611ec35962bcb65
- https://huggingface.co/timm/vit_tiny_patch16_384.augreg_in21k_ft_in1k/commit/04f38f7a725adc1d53a71a943395bd47041f66ce

TinyCLIP upstream observed history shows the safetensors merge in May 2024; the
verified metadata artifact records the ONNX upload in January 2026 (chronology
supports, but does not establish, checkpoint lineage). The auto-export card
identifies the upstream repository and conversion service, not its exact source
checkpoint, converter environment, or transformation receipt. Exact BPE table
equivalence already verified is not tensor equivalence. Obtain an immutable
conversion/weight attestation from the exporter, or produce a new reproducible
export from a pinned safe checkpoint with separate authorization, fresh model pins
and full CPU/Android/physical ARM64 and accuracy qualification. Do not assume the
current graph derives from the observed pointer merely because it is plausible.

Marqo's card describes privately assembled training data, and TinyCLIP identifies
the YFCC-derived training model. The release package would contain weights and
tokenizer, not training datasets; model cards and license labels are evidence,
not a complete representation that every downstream distribution right has
been reviewed. No training images were inspected or copied.

## Native runtime source and actual binary boundary

Exact ORT release source commit `f217402897f40ebba457e2421bc0a4702771968e`
describes the Android full AAR build, including Java/native shared libraries,
LTO, NNAPI, XNNPACK and the vcpkg-based dependency resolver. The source Azure
pipeline selects the full Android settings. The build script uses vcpkg and an
internal cache; `cmake/deps.txt` alone is not an exact package component list.

The accompanying `native-source-inventory.json` records exact Git blob
identities for candidate source manifests, overlays, portfiles, and the Android
pipeline. It intentionally distinguishes the baseline, overlay, override and
source-only dependency declarations from **attested linkage**. No publisher
per-ABI SBOM/link map was available in the retained evidence. Do not claim every
dependency in this build manifest is compiled into the APK.

Receipt `50541321911` independently verified: AAR SHA-256
`04a4617a9c797cf49225595e45b5546081cb34c86ac817581141577d3b7dbfe2`.
The four ARM64/x86_64 ORT/JNI library SHA-256 values exactly match between
the resolved AAR and the test APK; static ELF and 16 KiB package alignment
passed. The successful x86_64 synthetic MediaStore/model check ran eight JVM
methods and one Android method, all passing with no skips. No physical runtime
ARM64 result. Receipt artifact 17330674984, SHA-256
`59feee4582324136e9ccdc98348b9dea0c3a0f0da961a38c0f415f2619691c0f`.
The AAR has no standalone license or notice entries.

Upstream ORT full third-party notice has identifiable Eigen, XNNPACK, cpuinfo,
Abseil, protobuf, ONNX and other sections. The component names fxdiv, utf8-range,
optional-lite, cxxopts, GSL, fp16, psimd, and pthreadpool were not individually
identifiable by those names in a case-insensitive text audit. This is not proof
that no related license is already stated under another name; the additional
candidate notices preserve source text for independent review. Source-only and
conditional/transitive dependencies are deliberately not labelled as linked.

The exact selected pthreadpool overlay pins `4e80ca24521aa0fb3a746f9ea9c3eaa20e9afbb0`;
its portfile comments out installing copyright, and its source header references
a BSD-style license and names Google, Facebook, and Georgia Institute of
Technology. The exact historical LICENSE could not be retrieved. A later
immutable source LICENSE with matching named copyrights is retained, clearly
labelled provisional, not exact historical evidence.

Eigen's overlay pins upstream `1d8b82b0740839c0de7f1242a3585e3390ff5f33`, with
MPL-2.0 in source manifest. Before distributing a binary including corresponding
MPL-covered code, verify recipient access to that exact source and any applicable
modifications, plus appropriate source-availability notice. Mozilla's official
FAQ Q7–Q10 and MPL §3.2 explain why an upstream notice alone may be insufficient:
https://www.mozilla.org/en-US/MPL/2.0/FAQ/
https://www.mozilla.org/en-US/MPL/2.0/
The source archive and recorded upstream archive pins are in the JSON; we have
not retrieved the archive or proved the complete executable source obligation.

## Distribution gate

1. Obtain publisher SBOM/build evidence or independent equivalent verification
   mapping exact AAR/ABI bytes to linked components and applicable source.
2. Confirm all license/notice/source obligations, including exact pthreadpool
   historical license, Eigen source availability and any linked dependencies
   not individually covered by the current six notices.
3. Resolve or expressly disposition TinyCLIP exact original checkpoint lineage;
   review the model/weights redistribution chain and owner requirements.
4. If supplemental notices are required, explicitly expand both Python staging
   and Gradle release admission's exact allowed notice set, with positive and
   negative tests; do not relabel review docs as approved assets.
5. Perform physical Fold and product accuracy testing, exact packaged-byte
   verification and separate owner approval. No production signing or release.

All previous required-notice digests, pending status and approval fields remain
unchanged. These are internal review artifacts, not legal advice or permission to
distribute.

## Independent continuation evidence, 20 December 2026
Reviewed source e3df5deb5944a1255fc5b2fd7fe659bc5ff72e7a. Independent read-only agent recomputed the six candidate and eight supplemental notice SHA-256 values: 14/14 equal to retained pins. The primary review confirmed the following exact public Git data:

- pthreadpool removal commit d5b1640bcb22da95bbb7c21b13e18dfe83e40055 removed LICENSE blob 27aa856e421b97959e3454523ce7108601f31677; restoration commit b4fb4eb1668c7d976cdaa941b135a02462adb460 explicitly restored the same blob. The selected pin 4e80ca24521aa0fb3a746f9ea9c3eaa20e9afbb0 is between them; it contains no LICENSE. Retained adjacent text matches digest 57814a606b4d0fb087d9a534919084b6c11b58a4174cb5a4aef200187780dc3a. This is historical continuity evidence, not an invented file at the selected commit or legal approval.
- Eigen exact mirror source tree https://github.com/eigenteam/eigen-git-mirror/tree/1d8b82b0740839c0de7f1242a3585e3390ff5f33 is available. COPYING.MPL2 blob ee6256cdb62a765749a71aae3abea32884301cd1; COPYING.README 11af93ca790a55f1a2acdc71bb36acd80874d378; COPYING.BSD 8964ddfdd0effc65e8dd90ea1d8c411efb30e5fd; COPYING.APACHE 61e948d2aaa3f7cd1db246b874d3b8ad1e8204fb; COPYING.MINPACK 132cc3f33fa7fd4169a92b05241db59c8428a7ab. Exact ORT portfile fetch confirmed source pin, archive SHA512, header-only setup, BLAS/LAPACK disabled, no PATCHES argument, installed CMake config adjustment. This supports source accessibility but does not attest actual AAR linkage or fulfill every source obligation.
- TinyCLIP exporter history and quantization config narrow the possible conversion stack but do not attest the deployed exporter or checkpoint. Candidate FP32-to-safetensors and UINT8 initializer parity probe would require pinned bytes and strict coverage; do not use unsafe pickle or remote model code. ORT publisher receipt or verifiable exact-binary SBOM still needed. Investigate official Microsoft.ML.OnnxRuntime 1.22.0 NuGet package metadata privately for matching Android AAR and SBOM, never assume equivalence.
- Admission remains pending; no approval fields or packaging guard changed. Even a model-free owner APK includes the ORT AAR unless a separately reviewed variant completely excludes it. Do not deliver model-free Build 107 by keeping version 106 or disabling its admission checks.

## Exact model/native metadata receipts recovered
Run 50614221406 succeeded; artifact 17361506189 ZIP rehashed to dd4213dff8a14fab076f6f4eda55591069b3e99034a7055d36a8f7ea58e21f84. Follow-up run 50614461134 succeeded; artifact 17360309962 independently rehashed to 73ed2fb423735b14058c45f9ac5796e26a67b420eb4c514a8d11c5b0f425d5ab. Pinned safe checkpoint, FP32 and UINT8 bytes were verified, not uploaded. 221/224 source tensors, 23,395,661/23,446,291 elements, matched exact bytes or 2D transpose; two further transforms matched exactly (scalar logit_scale exp, 50,432-element position embedding reshape). Only 197 sequential position IDs, a deterministic integer index buffer, had no exact graph initializer/constant match. All 84 checked float matrices mapped exactly to unchanged or same-name UINT8 quantized values. This materially strengthens provenance, not full graph equivalence or an attestation of the actual converter deployment. Separate sensitive model source weights remain unverified.

Microsoft.ML.OnnxRuntime 1.22.0 signed NuGet package SHA256 d571e63a2329baacb713f441e65ad75284de354db6e1ac435fe4bebbb417986a; dotnet nuget verify --all exit 0, author Microsoft and NuGet repository signatures. Its Android AAR entry size 28,515,295 and digest 04a4617a9c797cf49225595e45b5546081cb34c86ac817581141577d3b7dbfe2 exactly equal Maven candidate. Publisher LICENSE 1094 bytes c250d6278f0b47a6439fb7592b08b58a55eb9f535aa49a1db63211c3f982b674; ThirdPartyNotices.txt 333022 bytes e00f828e0a33de591a355ae6606d2625f5758da7d2c844db7821c9dd3e3647b6. They differ from upstream repository notice bytes; retain the actual signed-package notices for exact review. Text audit finds Eigen and GSL but not individual pthreadpool, fxdiv, utf8-range, optional-lite, cxxopts, fp16 or psimd names. No SBOM entry in reviewed package. This evidence narrows the notice origin, but supplemental coverage, exact linked component/source obligations and independent final disposition remain unresolved. No approval or model/native redistribution.

Independent normalized comparison: publisher LICENSE 1094 -> 1073 bytes and omnibus notices 333022 -> 326866 bytes after CRLF-to-LF only. Both normalized digests exactly match the existing retained files. The candidate exact allowed notice set is now conservatively expanded to 20 (six original, eight supplemental, five exact Eigen COPYING texts and a draft source availability note); both staging and Gradle must require all 20 if and only if final admission is approved. Every required digest remains null and approval remains null; expanded set is stricter preparation, not a legal disposition or admission. The source-availability statement itself requires final independent review.

## Independent admission reconciliation — 20 December 2026
Exact source 0d932283379f3743cc73218df8b84d08916092bd. All twenty candidate notice file bytes independently fetched and rehashed: 20/20 matched. The four key run successes and artifact hashes were independently checked against GitHub metadata, including 50614785999 (Marqo 152/152 tensors, 5,597,762 elements). These checks establish evidence integrity, not legal coverage. The v1.22.0 ORT GitHub release lists 13 assets and no Android-specific per-ABI SBOM; the earlier signed NuGet inspection likewise found none. V18 run 50614359367 passed the model-equipped synthetic Hidden review and transfer. No additional runtime repetition is required solely for the recorded evidence.

**Open evidence requests (not sent):**
- ORT release engineering: for exact Maven AAR SHA256 `04a4617a9c797cf49225595e45b5546081cb34c86ac817581141577d3b7dbfe2` and matching signed NuGet AAR, supply per-ABI resolved vcpkg manifest/triplet, compiler/NDK and cache identity, linker command/map and build identifiers tied to the shipped binary digests; specifically confirm the selected FlatBuffers override rather than the baseline, actual linked components and any corresponding source/modifications. Alternatively, separately review a reproducibly built replacement with pinned sources, documented actual dependency inventory and new native/runtime qualification.
- TinyCLIP exporter: exact upstream safe checkpoint hash/revision, converter code revision/environment/opset/flags, graph constant and transformation receipt for the pinned UINT8 export. Existing exact learned tensor and uint8 matrix parity substantially supports source lineage, but is not an exporter attestation. Alternatively, separately review a reproducible export from the pinned safe checkpoint and qualify the new asset pins. No unsafe pickle deserialization.
- Independent distribution review: disposition the exact 20 notices, source-availability obligations and attribution chain against the actual evidence. Preserve all unresolved fields; do not reinterpret the review as a license clearance.

The final gate remains pending, approval remains null, and no required-notice digest is promoted. The new exact post-package verifier is preparation only; it cannot run on a pending admission.

### Source export experiment completed
Run 50620445017 SUCCESS; exact metadata artifact 17364220591 downloaded and rehashed to 7d9db58bf492012a4d7c5a91b51363001cdb47f1774f8f7e7ab7cbec158429eb. All 222 learned parameters (23,446,017 elements) loaded with exact source values; no missing, mismatched or unexpected keys. Two in-process exports each produced identical FP32 and UINT8 SHA-256 respectively. Across three synthetic CPU inputs all four experimental FP32 outputs equalled the pinned FP32 reference exactly. Experimental UINT8 compared to the old UINT8 reference had minimum cosine 0.9886757838 and maximum absolute difference 0.4448099136; the new model is 62,929,593 bytes and is not the original graph or a qualified mobile replacement. V2 diagnostic wrapper e0a7690e27e1fc820ede8d907f33dd3a72787d1f checks an independent-run FP32 byte match and Gather quantization to reduce mobile size. No weights/assets retained, no actual deployed exporter attestation or native per-ABI linkage evidence. All admission requirements remain open.

V2 initial wrapper had a duplicated branch prefix, so no run was triggered. Corrected separately without force push: 04a4decf34746a475bdadbc314aa575cb09a15f5, run 50620809259. No asset/pin changes.

### Mobile-sized source export experiment succeeded
Run 50620809259 SUCCESS, exact metadata artifact 17363762260 downloaded and rehashed to 7bbc98eb4c1a5d86fb6282d34c5974a9dfcf72464da0e544d4ea70009dc30ef3. Independent runner rebuilt the exact V1 FP32 SHA-256 and all four outputs matched the pinned public FP32 graph on the same three synthetic inputs. With Gather quantization added, repeated same-run UINT8 export digest 6a95ce9f2dbbe621b68820d56625a811624d075f4553ef0b115abc9ecb8a11d9, 24,775,439 bytes (about 60.6% smaller than V1 experimental UINT8). Existing pin 24,281,512 bytes remains unchanged. The new graph has MatMulInteger but no ConvInteger in top-level operator inventory; CPU synthetic reference comparison min cosine 0.9917368728, max absolute 0.2920942307. These measurements do not establish model accuracy, Android compatibility, native linkage, full graph equivalence, or approval. No model bytes retained or distributed. Prepare independent Android/runtime and accuracy qualification before any candidate pin change.
