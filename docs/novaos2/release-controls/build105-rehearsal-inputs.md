# Build 105 protected upgrade preparation

The owner-accepted NovaOS 2.4.0 Build 105 source was `1faeb829909ff4bf0b7f2efa913974633f9bc980` with tree `6bc4ac9111fe49b517516fcfab15896e77e0e22b`. Its focused Android check passed on [run 49366259809](https://github.com/traynor1987/Private-gallery-/actions/runs/49366259809). The foreground authentication repair passed two existing Android regressions on [run 49376005848](https://github.com/traynor1987/Private-gallery-/actions/runs/49376005848) at `b1201af03ecdaffc930a2cb7a565c4da5a03c4dc`. That run recorded a credential-after-cancellation timeout and retained evidence artifact `16801344424`. The staged candidate is `448ce1aa9e84b2e7e0991463cf2ea8c9511355be` with tree `3f4dbfb5e4244a50510deee9c436333f2b0f2c83`. The separate [credential-cancellation recheck 49381298449](https://github.com/traynor1987/Private-gallery-/actions/runs/49381298449) passed and retained the source-bound evidence as artifact `16804149591`. The Android package is `uk.co.traynor.privategallery`.

The published Build 104 baseline is `07caeb91a8dc8b4a62eef982e9a80d48b7a84450` with tree `0f26326ede58a0b27bf1475c6ffbd1c46d142833`. Its stable release is [NovaOS 2.3.0](https://github.com/traynor1987/Private-gallery-/releases/tag/v2.3.0), ID `481350269`.

| Input | Asset ID | Bytes | SHA-256 |
| --- | --- | ---: | --- |
| Build 104 production APK | 878777118 | 154351759 | `5866c2e30a0fa4e682a59585d40eef1c211f32be112497b3644c0e2f3623e5db` |
| Build 104 checksum | 878777526 | 94 | `7dd872a3337b9575ddf3322d96f9a7ad42886d2d954e152f4b29e670b823c498` |
| Build 104 updater metadata | 878777560 | 249 | `82c757428f4aa8310a9efc85a903f6a616562c0076983733894efc170ed07513` |

The original certificate SHA-256 is `94f2bfc6567f26d067d29077111cfd0ce86d38263c642ad115e43365f05b0d17`. The existing protected rehearsal environment is `novaos-build100-original-key-rehearsal`. Build 104's template is in the [protected staging controls](https://github.com/traynor1987/Private-gallery-/commit/41091a11ab820715d584229031d0e814221b2a1d).

The unsigned verification lane builds separate debug APKs from the pinned product commits and compiles instrumentation against Build 104. It verifies encrypted records, a populated launcher layout with dock and widget state, package replacement, process restart, and Android's downgrade rejection. It retains the exact installed APK evidence and enforces the debug signer. The protected rehearsal requires a receipt bound to the certified source, a reviewed control revision, the independent technical review, and authenticated authorization for use of the original key. The protected provision remains pending.
