# Inactive integration compile-only recipe

Exact source 619f84369095a6abce5e1f0526d03fa974363d0e, tree 0daad809db87eed863bc4b81831c24e62bcc2bc2, single parent 1aaaa73309bc4c3a074420d845c94bc04c8b136e. All 24 changed leaf entries with modes and pre/post blob hashes were independently compared to the exact parent tree. Six changed JVM test classes contain 34 explicit test identities. The two changed Android instrumentation sources will be compiled, not executed. Restricted effective manifest verification only: the exact source's main Java uses ai.onnxruntime, and Gradle intentionally provides the publisher AAR to debug only when the owned runtime is absent. No restricted Kotlin or Java compile is attempted until genuine exact owned runtime admission. No model admission, device inference, APK assembly, signing, publication, paid AI or certification is claimed.

V22 run 50627121306 provided the compile-toolchain precedent; this recipe uses the pinned checkout, Java, cache-restore and SDK/Compose preparation helpers from that workflow. The new debug compile-only task names and execution have not yet been exercised in CI. Restricted manifest verification reuses the exact previously successful task; no compile fallback is added. Host syntax, embedded Python compilation, YAML structure, delta and exact 34-case inventory checks passed. This template retains a literal false job guard, and is deliberately outside .github/workflows.

Future one-shot activation only after separate exact wrapper review: create diagnostic/novaos107-feature-compile-once at 619f84369095a6abce5e1f0526d03fa974363d0e WITHOUT wrapper files first. Then construct a single-parent child of that exact source with only:
- copy helper.sh to .github/scripts/novaos107_feature_compile.sh;
- copy inventory.json to .github/scripts/novaos107_feature_compile_inventory.json;
- copy workflow.template.yml to .github/workflows/novaos107-feature-compile.yml, removing ONLY the literal false && condition after review.
Verify exact child identity and 3 paths; authorized GitHub owner push from exact source to exact reviewed child, not branch creation, rerun, merge, or force push. Source, tree, parent, 24-entry delta, sender, attempt, branch, pending guards remain mandatory. Do not use these diagnostics as release or eight-shard evidence.

Host preflight source file SHA256: helper 6e85d98bf6e7e10a47bd63d9d02f7ead8431692ea8d70ab8c92af9dd458a799c; workflow 34ab5ccf82f0aec6b1bc49d9be338eaba773689363f9695ef5ea588fc2d7e250; inventory 64ede1e0696a9c8f9db9678394ad77b7e131bbe48bed899b68e91c1eae5d5adf.
