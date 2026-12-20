# Inactive integration compile-only recipe

Exact source 619f84369095a6abce5e1f0526d03fa974363d0e, tree 0daad809db87eed863bc4b81831c24e62bcc2bc2, single parent 1aaaa73309bc4c3a074420d845c94bc04c8b136e. All 24 changed leaf entries with modes and pre/post blob hashes were independently compared to the exact parent tree. Six changed JVM test classes contain 34 explicit test identities. The two changed Android instrumentation sources will be compiled, not executed. No model admission, device inference, APK assembly, signing, publication, paid AI or certification is claimed.

V22 run 50627121306 provided the compile-toolchain precedent; this recipe uses the pinned checkout, Java, cache-restore and SDK/Compose preparation helpers from that workflow. The new compile-only task names and execution have not yet been exercised in CI. Host syntax, embedded Python compilation, YAML structure, delta and exact 34-case inventory checks passed. This template retains a literal false job guard, and is deliberately outside .github/workflows.

Future one-shot activation only after separate exact wrapper review: create diagnostic/novaos107-feature-compile-once at 619f84369095a6abce5e1f0526d03fa974363d0e WITHOUT wrapper files first. Then construct a single-parent child of that exact source with only:
- copy helper.sh to .github/scripts/novaos107_feature_compile.sh;
- copy inventory.json to .github/scripts/novaos107_feature_compile_inventory.json;
- copy workflow.template.yml to .github/workflows/novaos107-feature-compile.yml, removing ONLY the literal false && condition after review.
Verify exact child identity and 3 paths; authorized GitHub owner push from exact source to exact reviewed child, not branch creation, rerun, merge, or force push. Source, tree, parent, 24-entry delta, sender, attempt, branch, pending guards remain mandatory. Do not use these diagnostics as release or eight-shard evidence.

Host preflight source file SHA256: helper 7e773e013826fbc220ca08708317a9c6032b7679a14d754f5fc8dbda13374d73; workflow bf8990b1e87cfd72897f6a621ed36676261f94bf4accb1b7c433e27ac9fcf995; inventory 64ede1e0696a9c8f9db9678394ad77b7e131bbe48bed899b68e91c1eae5d5adf.
