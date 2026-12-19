# Wave E — vault photo read-only foundation

Not a completed product route. This separate development candidate adds bounded
foreground-worker adapters for authenticated Hidden and independently authenticated
Primary Vault photos. Existing source APIs authenticate original length/digest at
EOF before returning decoded bytes to inference. Hidden legacy originals are
bounded before decryption. Primary streams stay bound to live Hidden and Primary
authority. Rows carry exact source/id/digest/length revisions, with current identity
rechecks at scan, preview and publication boundaries.

The adapter retains no plaintext file, shared cache, thumbnail cache, or persisted
scores. Its owned compressed bytes, bitmaps and pixel arrays are cleared on exit.
Decoded previews are caller-owned and must be wiped on lock/navigation/panic.
Image cap: 16 MiB compressed and 1,024 pixels on longest edge, 10,000 eligible
rows; unsupported and truncated counts need to be shown to users. Query and results
exist only during one consented session. Exact session/epoch authority closures,
off-main-thread execution, secure rendering, and lifecycle closure must be
supplied by the future foreground host. Hidden source review cannot authorize
transfer; existing Device review/transfer remains independent.

Local pure JVM evidence: 11 new read-only policy assertions, 25 existing review
policy assertions and 21 lifecycle assertions passed. Android compilation,
encrypted source/decoder instrumentation, host wiring and real-device memory/
panic/relock tests remain outstanding. Model asset admission is still pending.
