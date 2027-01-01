import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.HexFormat
import groovy.json.JsonSlurper

plugins {
  id("com.android.application")
  id("org.jetbrains.kotlin.plugin.compose")
}

val novaosBuild102Preview = providers.gradleProperty("novaosBuild102Preview").map(String::toBoolean).orElse(false)
val novaosVersionCode = 113
val novaosVersionName = "2.6.10"

// Inactive exact-parent candidate derivative; never a normal release task.
val unsignedCandidate = providers.gradleProperty("novaosUnsignedProductionCandidate").orNull == "true"
val unsignedType = "unsignedProductionCandidate"
val unsignedTask = "UnsignedProductionCandidate"
val permanentKeys = listOf("PRIVATE_GALLERY_STORE_FILE", "PRIVATE_GALLERY_STORE_PASSWORD",
  "PRIVATE_GALLERY_KEY_ALIAS", "PRIVATE_GALLERY_KEY_PASSWORD")
if (unsignedCandidate) {
  val approvedDerivative = System.getenv("NOVAOS_UNSIGNED_CANDIDATE_APPROVED")
  val checkedOutDerivative = providers.exec {
    workingDir(rootProject.projectDir)
    commandLine("git", "rev-parse", "HEAD")
  }.standardOutput.asText.get().trim()
  check(approvedDerivative != null && approvedDerivative.matches(Regex("[0-9a-f]{40}")) &&
    approvedDerivative == checkedOutDerivative) { "Exact reviewed candidate derivative must be explicitly activated" }
  check(permanentKeys.none { providers.gradleProperty(it).isPresent || System.getenv(it) != null ||
    System.getenv("ORG_GRADLE_PROJECT_$it") != null }) { "Permanent signing material must be entirely absent" }
  check(!novaosBuild102Preview.get() && listOf("novaPhotoModelDiagnostic", "novaPhotoModelDiagnosticAssets",
    "novaosTestEditionJourney", "novaosJourneyVariant", "novaos106OwnerInterfaceReview", "novaGuardianProbe",
    "PRIVATE_GALLERY_ACCEPTANCE_DIAGNOSTICS").none { providers.gradleProperty(it).isPresent }) { "Variant overrides forbidden" }
}

// Build-supplied, independently admitted assets only. Never fetch model bytes in
// Gradle or on a device, and never allow the debug-only diagnostic route into a
// release asset source set.
val approvedPhotoAssets = providers.gradleProperty("novaPhotoModelApprovedAssets").orNull?.let { file(it) }
// Exact V6 owned AAR, never the historical publisher AAR, for any admitted
// Build 107 release or isolated Test Edition. Debug diagnostics may retain
// the publisher dependency only when no owned candidate is supplied.
val ownedPhotoRuntime = providers.gradleProperty("novaPhotoOwnedRuntimeAar").orNull?.let { file(it) }
val ownedRuntimeSha256 = "8b33e6cf5cf80192121453faa766a19b60351a20e36e00a4d68033010d9b874e"
val ownedRuntimeSize = 41165668L
fun sha256(file: File): String {
  val digest = MessageDigest.getInstance("SHA-256")
  file.inputStream().use { input ->
    val buffer = ByteArray(65536)
    var n = input.read(buffer)
    while (n >= 0) { digest.update(buffer, 0, n); n = input.read(buffer) }
  }
  return HexFormat.of().formatHex(digest.digest())
}
fun verifyOwnedRuntimeArchive(): File {
  val archive = checkNotNull(ownedPhotoRuntime) { "Build 107 packaging requires the exact owned runtime AAR" }
  check(archive.isFile && !Files.isSymbolicLink(archive.toPath()) &&
    archive.length() == ownedRuntimeSize && sha256(archive) == ownedRuntimeSha256) {
    "Runtime AAR bytes differ from exact V6 canonical candidate"
  }
  return archive
}
if (ownedPhotoRuntime != null) verifyOwnedRuntimeArchive()
if (unsignedCandidate) check(ownedPhotoRuntime != null && approvedPhotoAssets != null) { "Exact admitted assets and runtime are required" }

fun verifyOwnedRuntimeReview(admission: Map<*, *>) {
  val runtime = admission["runtime"] as? Map<*, *> ?: error("Missing admitted runtime")
  val selection = runtime["owned_source"] as? Map<*, *> ?: error("Owned-runtime review is still pending")
  val receipt = rootProject.file("docs/novaos107/owned-runtime-production-pins.json")
  check(selection["kind"] == "novaos-owned-two-abi-v6-reviewed" && runtime["aar_sha256"] == ownedRuntimeSha256)
  check(receipt.isFile && !Files.isSymbolicLink(receipt.toPath()) && receipt.length() in 1L..100000L &&
    selection["review_record_sha256"] == sha256(receipt))
  val pins = JsonSlurper().parse(receipt) as Map<*, *>
  check(pins["schema"] == 1 && pins["status"] == "reviewed" && pins["aar_sha256"] == ownedRuntimeSha256 &&
    (pins["aar_size"] as? Number)?.toLong() == ownedRuntimeSize)
  check((pins["v6_run"] as? Number)?.toLong() == 50632685075L &&
    pins["v6_wrapper"] == "7ea4864ed5cdaaf1b037298b4a04607ff30b1cc2" &&
    (pins["v6_artifact_id"] as? Number)?.toLong() == 17372871454L &&
    pins["v6_artifact_sha256"] == "078d822397ffae955639f52e82386f688873cc4f8233366137f7d1f85e09811c" &&
    pins["v6_merge_report_sha256"] == "e26bad4878b5146e8efee3ebadea05e74c2540efa78c779b987ab79cd805a629")
  check(pins["v6_workflow_sha256"] == "95ab45fd4dafd122a51785575dc3910601c519a584378a5ed717cf7fca30e191" &&
    pins["recipe_sha256"] == "d3d2b77f99e2b966673e2cc1ab921fd4abd295df7c6b3e45f16789bf0d380966" &&
    pins["merge_helper_sha256"] == "ff1c77c950e1bce83915d0e611aea5834af3d4fa18753f4157b55cc1e4934193" &&
    pins["prefab_allowlist"] == emptyList<Any>())
  val classes = pins["canonical_classes_jar"] as? Map<*, *> ?: error("Missing canonical Java pin")
  check(classes["sha256"] == "933c0be53d56cd88948f6b47e52f5686e30f3044c099827df65f2c855daad134" &&
    (classes["size"] as? Number)?.toLong() == 235402L)
  val previous = pins["v5_artifacts"] as? Map<*, *> ?: error("Missing V5 provenance")
  check(previous.keys == setOf("arm64-v8a","x86_64"))
  fun verifyV5(abi: String, id: Long, expected: String) {
    val entry = previous[abi] as? Map<*, *> ?: error("Missing V5 ABI provenance")
    check((entry["id"] as? Number)?.toLong() == id && entry["sha256"] == expected)
  }
  verifyV5("arm64-v8a",17367879241L,"10d6ab92d4f6614e4b9cc3c9d5c5f374debc1802f2d4c351d48a5b1ff50f03ce")
  verifyV5("x86_64",17368430888L,"4495ddbfd3c8f9167916770afc82efa6d925cf73acbe2be178548e733a94b722")
  check(pins["native_sha256"] == mapOf(
    "arm64-v8a/libonnxruntime.so" to "51e1f8b84883a44a49f8e1df06b9b0056fbcfad724b6a6b8013d855774026cab",
    "arm64-v8a/libonnxruntime4j_jni.so" to "d6fbd689a40b315c6748b6e7e2b359479df08fefc0be2530a36145b6c52cd7a2",
    "x86_64/libonnxruntime.so" to "53086f5b2bc50838cebe064af8a7ce826b7d579bcf1f18c942dba99ce2723501",
    "x86_64/libonnxruntime4j_jni.so" to "0f56c31438a06aa16450667ddf4a883032fd1a7e0d9e440c60c232a6dfc9f708"))
  verifyOwnedRuntimeArchive()
}

fun verifyApprovedPhotoAssets() {
  val root = checkNotNull(approvedPhotoAssets) { "Build 107 requires approved offline photo assets" }
  check(!Files.isSymbolicLink(root.toPath()) && root.isDirectory)
  check(root.list()?.toSet() == setOf("photointelligence"))
  val models = root.resolve("photointelligence")
  val licenses = models.resolve("licenses")
  check(!Files.isSymbolicLink(models.toPath()) && models.isDirectory)
  check(!Files.isSymbolicLink(licenses.toPath()) && licenses.isDirectory)
  val admission = JsonSlurper().parse(rootProject.file("docs/novaos107/photo-model-release-admission.json")) as Map<*, *>
  check(admission["schema"] == 1 && admission["status"] == "approved") { "Model redistribution review is still pending" }
  verifyOwnedRuntimeReview(admission)
  val approval = admission["approval"] as? Map<*, *> ?: error("Missing distribution review receipt")
  check(listOf("reviewer", "review_receipt", "source_commit").all { (approval[it] as? String)?.isNotBlank() == true })
  check((approval["source_commit"] as String).matches(Regex("[0-9a-f]{40}")))
  // Exact self-export identity; model byte pins and approval still apply.
  val semanticSource = (admission["model_sources"] as? Map<*, *>)?.get("semantic") as? Map<*, *>
    ?: error("Missing exact self-export source identity")
  check(semanticSource["revision"] == "a2a8c6eaa2549ad66eb7c31b85022bf58273a26c")
  check(semanticSource["license"] == "MIT")
  check(semanticSource["export"] == "NovaOS reproducible source export v2")
  check(semanticSource["source_checkpoint_sha256"] == "9339ee3d736344d0ddcaa6c03edc9f89688f08caaea5401220885233da726fcc")
  check(semanticSource["source_config_sha256"] == "c586d856dbd5589b67525db9e791ee0917402405672c7773aead373efb7d7bca")
  check(semanticSource["export_recipe_commit"] == "380d0f6263940f1d00e42f401ef714fb71b46ad0")
  check(semanticSource["export_recipe_path"] == ".github/scripts/novaos107_tinyclip_source_export_v2.py")
  check((semanticSource["size_bytes"] as? Number)?.toLong() == 24775439L)
  check(semanticSource["sha256"] == "6a95ce9f2dbbe621b68820d56625a811624d075f4553ef0b115abc9ecb8a11d9")
  val sensitiveSource = (admission["model_sources"] as? Map<*, *>)?.get("sensitive") as? Map<*, *>
    ?: error("Missing exact sensitive self-export source identity")
  check(sensitiveSource["revision"] == "0c26ec22111b83f106d72a55f611ec35962bcb65")
  check(sensitiveSource["upstream_revision"] == "0c26ec22111b83f106d72a55f611ec35962bcb65")
  check(sensitiveSource["license"] == "Apache-2.0")
  check(sensitiveSource["export"] == "NovaOS reproducible sensitive source export v1")
  check(sensitiveSource["source_checkpoint_sha256"] == "6bf2e0f64a1d20169736c2836e3a787b12379fdc08ba87f7d94a7a3d58eeefce")
  check(sensitiveSource["source_config_sha256"] == "ae848d1dca0aeccd38f2ebb4b1bb47219cdc7f34e3ddc50c8d6430abe74d79b4")
  check(sensitiveSource["export_recipe_commit"] == "566c30d28cbc60806fbbafe78fc6c1eb6d0e490d")
  check(sensitiveSource["export_recipe_path"] == ".github/scripts/novaos107_sensitive_source_export.py")
  check((sensitiveSource["size_bytes"] as? Number)?.toLong() == 6637319L)
  check(sensitiveSource["sha256"] == "8b0c0b894c7ca9bc895f7e20f519099abd129740b562222d2575ca6f9ef2b507")
  val noticeNames = setOf(
      "CLIP-tokenizer-MIT.txt",
      "CoFiPruning-MIT-observed.txt",
      "Eigen-COPYING.APACHE.txt",
      "Eigen-COPYING.BSD.txt",
      "Eigen-COPYING.MINPACK.txt",
      "Eigen-COPYING.MPL2.txt",
      "Eigen-COPYING.README.txt",
      "Eigen-Source-Availability.txt",
      "KleidiAI-ARM64-attribution.txt",
      "KleidiAI-v1.4.0-Apache-2.0.txt",
      "Marqo-Apache-2.0.txt",
      "Model-Provenance.txt",
      "Model-export-tool-attribution.txt",
      "NDK-r28-LLVM-prebuilt-NOTICE.txt",
      "NDK-r28-NOTICE.toolchain.txt",
      "NDK-r28-root-NOTICE.txt",
      "NDK-r28-sysroot-NOTICE.txt",
      "ONNXRuntime-LICENSE.txt",
      "ONNXRuntime-ThirdPartyNotices.txt",
      "OpenCLIP-MIT-observed.txt",
      "Owned-ORT-vcpkg-target-copyrights.txt",
      "TinyCLIP-MIT.txt",
      "cxxopts-LICENSE.txt",
      "fp16-LICENSE.txt",
      "fxdiv-LICENSE.txt",
      "ms-gsl-LICENSE.txt",
      "optional-lite-LICENSE.txt",
      "psimd-LICENSE.txt",
      "pthreadpool-observed-later-LICENSE.txt",
      "utf8-range-LICENSE.txt")
  val notices = admission["required_notices"] as? Map<*, *> ?: error("Missing exact notice digests")
  check(notices.keys == noticeNames && licenses.list()?.toSet() == noticeNames)
  check(models.list()?.toSet() == setOf("semantic-uint8.onnx","sensitive.onnx","tokenizer.json","licenses"))
  fun verify(file: File, minimum: Long, maximum: Long, expected: String) {
    check(expected.matches(Regex("[0-9a-f]{64}")) && file.isFile && !Files.isSymbolicLink(file.toPath()))
    check(file.length() in minimum..maximum)
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
      val buffer = ByteArray(65536)
      var n = input.read(buffer)
      while (n >= 0) {
        digest.update(buffer, 0, n)
        n = input.read(buffer)
      }
    }
    check(HexFormat.of().formatHex(digest.digest()) == expected) { "Photo asset digest mismatch" }
  }
  verify(models.resolve("semantic-uint8.onnx"),24775439,24775439,"6a95ce9f2dbbe621b68820d56625a811624d075f4553ef0b115abc9ecb8a11d9")
  verify(models.resolve("sensitive.onnx"),6637319,6637319,"8b0c0b894c7ca9bc895f7e20f519099abd129740b562222d2575ca6f9ef2b507")
  verify(models.resolve("tokenizer.json"),3642073,3642073,"6d9109cc838977f3ca94a379eec36aecc7c807e1785cd729660ca2fc0171fb35")
  for (name in noticeNames) verify(licenses.resolve(name),1,5000000,notices[name] as? String ?: error("Unapproved notice"))
}
if (approvedPhotoAssets != null) {
  check(providers.gradleProperty("novaPhotoModelDiagnostic").orNull != "true")
  verifyApprovedPhotoAssets()
}
// No outputs: the admission verifier must run even if all packaging tasks are
// up-to-date or restored from a Gradle build cache.
val verifyReleasePhotoModelAdmission = tasks.register("verifyReleasePhotoModelAdmission") {
  group = "verification"
  description = "Require the exact approved offline photo model and notice bytes before Build 107 packaging"
  outputs.upToDateWhen { false }
  doLast {
    verifyApprovedPhotoAssets()
    // Resolve both production-facing classpaths; reject all publisher fallback.
    val archive = verifyOwnedRuntimeArchive()
    for (configurationName in listOf("releaseRuntimeClasspath","rehearsalEditionRuntimeClasspath")) {
      val configuration = configurations.getByName(configurationName)
      check(configuration.files.any { it.canonicalFile == archive.canonicalFile })
      check(configuration.incoming.resolutionResult.allComponents.none {
        it.moduleVersion?.group == "com.microsoft.onnxruntime"
      }) { "Publisher ONNX Runtime must never be packaged in an admitted edition" }
    }
  }
}

val verifyUnsignedCandidateAdmission = if (unsignedCandidate) tasks.register("verifyUnsignedProductionCandidateAdmission") {
  dependsOn(verifyReleasePhotoModelAdmission)
  outputs.upToDateWhen { false }
  doLast {
    verifyApprovedPhotoAssets()
    val owned = verifyOwnedRuntimeArchive().canonicalFile
    fun resolved(name: String): Pair<Set<String>, List<Pair<String, String>>> {
      val configuration = configurations.getByName(name)
      check(configuration.incoming.resolutionResult.allComponents.none {
        it.moduleVersion?.group == "com.microsoft.onnxruntime"
      }) { "Publisher runtime forbidden" }
      val components = configuration.incoming.resolutionResult.allComponents.map { it.id.displayName }.toSet()
      val files = configuration.files
      check(files.any { it.canonicalFile == owned }) { "Owned runtime missing from $name" }
      check(files.all { it.isFile && !Files.isSymbolicLink(it.toPath()) }) { "Ambiguous classpath entry" }
      // Preserve resolved order as well as identities: AAR manifest priority matters.
      return components to files.map { it.name to sha256(it) }
    }
    for (suffix in listOf("RuntimeClasspath", "CompileClasspath")) {
      check(resolved("release$suffix") == resolved("$unsignedType$suffix")) { "Candidate $suffix differs from Release" }
    }
  }
} else null

android {
  namespace = "uk.co.traynor.privategallery"
  compileSdk { version = release(37) { minorApiLevel = 1 } }
  defaultConfig {
    applicationId = "uk.co.traynor.privategallery"
    minSdk = 37
    targetSdk = 37
    versionCode = novaosVersionCode
    versionName = novaosVersionName
    resValue("string", "app_name", "NovaOS")
    // Source version, distinct from the historical unsigned debug upgrade fixture identity.
    buildConfigField("int", "NOVAOS_SOURCE_BUILD", novaosVersionCode.toString())
    buildConfigField("boolean", "HIDDEN_PROTOTYPE", "false")
    buildConfigField("boolean", "HIDDEN_ENABLED", "true")
    buildConfigField("boolean", "NOVAOS_TEST_EDITION", "false")
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }
  buildFeatures { compose = true; buildConfig = true; resValues = true }
  approvedPhotoAssets?.let { approvedRoot -> sourceSets.named("main") { assets.srcDir(approvedRoot) } }
  // Opt-in debug-only photo model smoke assets; never fetched by the app or release.
  if (providers.gradleProperty("novaPhotoModelDiagnostic").orNull == "true") {
    check(!providers.gradleProperty("novaosTestEditionJourney").isPresent)
    val diagnosticAssets = providers.gradleProperty("novaPhotoModelDiagnosticAssets").orNull
      ?: error("Provide independently verified photo diagnostic assets")
    sourceSets.named("debug") { assets.srcDir(file(diagnosticAssets)) }
    sourceSets.named("androidTest") { java.srcDir("src/photoModelDiagnosticAndroidTest/java") }
  }
  if (providers.gradleProperty("novaosTestEditionJourney").orNull == "true") {
    testBuildType = providers.gradleProperty("novaosJourneyVariant").orElse("rehearsalEdition").get()
    check(testBuildType in setOf("rehearsalEdition", "release"))
    sourceSets.named("androidTest") {
      setRoot("src/rehearsalJourney")
      assets.srcDir("src/androidTest/assets/browser-media")
    }
  }
  if (providers.gradleProperty("novaos106OwnerInterfaceReview").orNull == "true") {
    sourceSets.named("androidTest") {
      kotlin.directories += "src/ownerReviewAndroidTest/java"
    }
  }
  if (novaosBuild102Preview.get()) {
    sourceSets.named("androidTest") {
      kotlin.directories += "src/build102PreviewAndroidTest/java"
    }
  }
  val acceptanceDiagnostics = providers.gradleProperty("PRIVATE_GALLERY_ACCEPTANCE_DIAGNOSTICS").orNull == "true"
  val releaseStoreFile = providers.gradleProperty("PRIVATE_GALLERY_STORE_FILE").orNull
  val releaseStorePassword = providers.gradleProperty("PRIVATE_GALLERY_STORE_PASSWORD").orNull
  val releaseKeyAlias = providers.gradleProperty("PRIVATE_GALLERY_KEY_ALIAS").orNull
  val releaseKeyPassword = providers.gradleProperty("PRIVATE_GALLERY_KEY_PASSWORD").orNull
  val releaseSigningConfigured = listOf(releaseStoreFile, releaseStorePassword, releaseKeyAlias, releaseKeyPassword).all { it != null }
  if (releaseSigningConfigured) {
    signingConfigs.create("release") {
      storeFile = file(releaseStoreFile!!)
      storePassword = releaseStorePassword
      keyAlias = releaseKeyAlias
      keyPassword = releaseKeyPassword
    }
  }
  buildTypes {
    create("rehearsalEdition") {
      applicationIdSuffix = ".testedition"
      versionNameSuffix = "-Test-Edition"
      resValue("string", "app_name", "NovaOS Test Edition")
      buildConfigField("boolean", "NOVAOS_TEST_EDITION", "true")
      buildConfigField("boolean", "ACCEPTANCE_BROWSER_DIAGNOSTICS", "false")
      isDebuggable = false
      // CI signs this unsigned build with a separate, replaceable test key.
      signingConfig = null
      matchingFallbacks += listOf("release")
    }
    getByName("release") {
      buildConfigField("boolean", "ACCEPTANCE_BROWSER_DIAGNOSTICS", acceptanceDiagnostics.toString())
      signingConfigs.findByName("release")?.let { signingConfig = it }
    }
    if (unsignedCandidate) {
      val releaseType = getByName("release")
      check(!releaseType.isDebuggable && releaseType.signingConfig == null &&
        releaseType.applicationIdSuffix.isNullOrEmpty() && releaseType.versionNameSuffix.isNullOrEmpty() && !acceptanceDiagnostics)
      create(unsignedType) {
        initWith(releaseType)
        signingConfig = null
        matchingFallbacks += listOf("release")
      }
    }
    getByName("debug") {
      val guardianProbe = providers.gradleProperty("novaGuardianProbe").orNull == "true"
      applicationIdSuffix = if (guardianProbe) ".capture77.guardianprobe" else ".hiddenprototype"
      versionNameSuffix = "-TEST-ONLY"
      resValue("string", "app_name", if (guardianProbe) "NovaOS Capture Recovery TEST ONLY" else "NovaOS TEST ONLY")
      buildConfigField("boolean", "HIDDEN_PROTOTYPE", "true")
      buildConfigField("boolean", "ACCEPTANCE_BROWSER_DIAGNOSTICS", "false")
    }
  }
  // Native-message reminders belong only to the standard variants. The restricted
  // Test Edition compiles its own inert implementation without notification APIs.
  sourceSets.named("debug") { kotlin.directories += "src/nativeMessaging/java" }
  sourceSets.named("release") { kotlin.directories += "src/nativeMessaging/java" }
  if (unsignedCandidate) {
    // Release has one source overlay in this reviewed product. A new file requires fresh review.
    val releaseRoot = file("src/release")
    check(releaseRoot.walkTopDown().filter { it.isFile }.map { it.relativeTo(releaseRoot).invariantSeparatorsPath }.toSet() ==
      setOf("AndroidManifest.xml")) { "Unexpected Release source overlay; review required" }
    check(!file("src/$unsignedType").exists()) { "Candidate must not have a separate source overlay" }
    sourceSets.named(unsignedType) {
      manifest.srcFile("src/release/AndroidManifest.xml")
      kotlin.directories += "src/nativeMessaging/java"
    }
  }
  tasks.configureEach {
    if (unsignedCandidate && name.contains(unsignedTask) && name != "verifyUnsignedProductionCandidateAdmission") {
      dependsOn(checkNotNull(verifyUnsignedCandidateAdmission))
      if (name.startsWith("package") || name.startsWith("merge") || name.startsWith("assemble")) {
        doFirst { verifyApprovedPhotoAssets() }
      }
    }
    if (novaosVersionCode >= 107 && name in setOf(
        "mergeReleaseAssets","packageRelease","assembleRelease","bundleRelease","packageReleaseBundle","signReleaseBundle",
        "mergeRehearsalEditionAssets","packageRehearsalEdition","assembleRehearsalEdition","bundleRehearsalEdition",
        "packageRehearsalEditionBundle","signRehearsalEditionBundle")) {
      dependsOn(verifyReleasePhotoModelAdmission)
      doFirst { verifyApprovedPhotoAssets() }
    }
    // Rehearsal packaging deliberately depends on this non-signing admission
    // verifier. Exempt that exact task only, not any release task family:
    // all actual Release tasks continue to require permanent credentials.
    if (name.contains("release", ignoreCase = true) && name != "verifyReleasePhotoModelAdmission") {
      doFirst {
        check(releaseSigningConfigured) {
          "Release builds require the permanent Private Gallery signing credentials. Refusing a debug-signed release."
        }
      }
    }
  }
  // Preserve exactly the admitted source-built JNI bytes; package verification
  // rejects any stripping or extra ABI.
  packaging { jniLibs.keepDebugSymbols += setOf("**/libonnxruntime.so", "**/libonnxruntime4j_jni.so") }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
}

if (unsignedCandidate) {
  // Keep Release/rehearsal configurations resolvable for comparison, but forbid their tasks.
  gradle.taskGraph.whenReady {
    for (task in allTasks) {
      if (task.name == "verifyReleasePhotoModelAdmission" && task.path == ":app:verifyReleasePhotoModelAdmission") continue
      // AGP emits signing-version metadata even for an unsigned APK. Admit only
      // the exact pinned AGP task type/path with a null candidate signing config.
      // Actual signing, key validation, Release tasks and publication remain forbidden.
      val unsignedSigningMetadata = task.path == ":app:writeUnsignedProductionCandidateSigningConfigVersions"
      if (unsignedSigningMetadata) {
        check(task.javaClass.name == "com.android.build.gradle.internal.tasks.SigningConfigVersionsWriterTask_Decorated" &&
          android.buildTypes.getByName(unsignedType).signingConfig == null &&
          android.buildTypes.getByName("release").signingConfig == null &&
          permanentKeys.none { providers.gradleProperty(it).isPresent || System.getenv(it) != null ||
            System.getenv("ORG_GRADLE_PROJECT_$it") != null }) {
          "Unexpected candidate signing-version metadata task/type or signing configuration: ${task.javaClass.name}"
        }
        println("Allowed unsigned-only signing-version metadata writer: ${task.path} ${task.javaClass.name}")
      }
      val candidate = task.name.contains(unsignedTask)
      val remainder = task.name.replace(unsignedTask, "")
      check((unsignedSigningMetadata || !remainder.contains("sign", ignoreCase = true)) && !remainder.contains("install", ignoreCase = true) &&
        !remainder.contains("publish", ignoreCase = true) && !remainder.contains("upload", ignoreCase = true) &&
        !remainder.contains("bundle", ignoreCase = true)) { "Forbidden candidate task: ${task.path}" }
      check(candidate || !remainder.contains("release", ignoreCase = true) &&
        !remainder.contains("debug", ignoreCase = true) && !remainder.contains("rehearsal", ignoreCase = true) &&
        !remainder.contains("assemble", ignoreCase = true) && !remainder.contains("package", ignoreCase = true) &&
        !remainder.contains("lint", ignoreCase = true)) { "Noncandidate task: ${task.path}" }
    }
  }
}

// The Build 102 preview has its own opt-in identity. Historical upgrade fixtures still use debug build 71.
androidComponents {
  onVariants(selector().withBuildType("debug")) { variant ->
    variant.outputs.forEach { output ->
      output.versionCode.set(novaosBuild102Preview.map { if (it) novaosVersionCode else 71 })
      output.versionName.set(novaosBuild102Preview.map {
        if (it) "$novaosVersionName-TEST-ONLY" else "1.7.38.7-TEST-ONLY"
      })
    }
  }
}

dependencies {
  if (ownedPhotoRuntime != null) {
    implementation(files(ownedPhotoRuntime))
  } else {
    // Preserve existing debug diagnostics; never resolve the publisher AAR
    // in production or rehearsal. Those editions require owned bytes.
    debugImplementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")
  }
  implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")
  implementation("androidx.camera:camera-camera2:1.5.3")
  implementation("androidx.camera:camera-lifecycle:1.5.3")
  implementation("androidx.camera:camera-view:1.5.3")
  implementation("androidx.camera:camera-video:1.5.3")
  implementation("com.squareup.okhttp3:okhttp:4.12.0")
  implementation(files("libs/tor-android-0.4.9.14-nova99.aar"))
  implementation("androidx.localbroadcastmanager:localbroadcastmanager:1.1.0")
  implementation("info.guardianproject:jtorctl:0.4.5.7")
  implementation(libs.androidx.core)
  implementation(libs.activity.compose)
  implementation(platform(libs.compose.bom))
  implementation(libs.compose.ui)
  implementation(libs.compose.material3)
  implementation("androidx.compose.material:material-icons-extended")
  implementation(libs.lifecycle.runtime)
  implementation(libs.lifecycle.viewmodel)
  implementation(libs.androidx.biometric)
  implementation(libs.androidx.fragment)
  implementation("androidx.webkit:webkit:1.13.0")
  implementation(libs.media3.exoplayer)
  implementation(libs.media3.ui)
  implementation("androidx.media3:media3-exoplayer-hls:1.5.1")
  implementation("androidx.media3:media3-exoplayer-dash:1.5.1")
  implementation("androidx.media3:media3-transformer:1.5.1")
  implementation(libs.paging.runtime)
  implementation(libs.paging.compose)
  implementation(libs.wireguard.tunnel)
  implementation("org.bouncycastle:bcprov-jdk18on:1.79")
  implementation("org.json:json:20240303")
  debugImplementation(libs.compose.tooling)
  debugImplementation("androidx.compose.ui:ui-test-manifest")
  testImplementation(libs.junit)
  androidTestImplementation(platform(libs.compose.bom))
  androidTestImplementation("androidx.compose.ui:ui-test-junit4")
  androidTestImplementation("androidx.test.ext:junit:1.3.0")
  androidTestImplementation("androidx.test:runner:1.7.0")
  androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
}

// Pinned public OCR model, prepared only at build time and always bundled for offline use.
abstract class PrepareEvidence179ModelTask : Exec() {
  @get:org.gradle.api.tasks.OutputDirectory
  abstract val assetsDirectory: org.gradle.api.file.DirectoryProperty
}
val prepareEvidence179Model by tasks.registering(PrepareEvidence179ModelTask::class) {
  assetsDirectory.set(layout.buildDirectory.dir("generated/evidence179Assets"))
  val model = assetsDirectory.file("tessdata/eng.traineddata")
  inputs.file(rootProject.file("scripts/prepare_evidence179_model.sh"))
  inputs.file(project.file("src/main/assets/evidence179/model-manifest.json"))
  // Validate even a previously prepared file; corrupt caches must fail closed.
  outputs.upToDateWhen { false }
  commandLine("bash", rootProject.file("scripts/prepare_evidence179_model.sh"), model.get().asFile)
}
androidComponents.onVariants { variant ->
  variant.sources.assets?.addGeneratedSourceDirectory(
    prepareEvidence179Model, PrepareEvidence179ModelTask::assetsDirectory
  )
}
tasks.named("preBuild").configure { dependsOn(prepareEvidence179Model) }

