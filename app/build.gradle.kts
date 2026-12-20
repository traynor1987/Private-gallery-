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
val novaosVersionCode = 107
val novaosVersionName = "2.6.0"

// Build-supplied, independently admitted assets only. Never fetch model bytes in
// Gradle or on a device, and never allow the debug-only diagnostic route into a
// release asset source set.
val approvedPhotoAssets = providers.gradleProperty("novaPhotoModelApprovedAssets").orNull?.let { file(it) }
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
      "Eigen-COPYING.APACHE.txt",
      "Eigen-COPYING.BSD.txt",
      "Eigen-COPYING.MINPACK.txt",
      "Eigen-COPYING.MPL2.txt",
      "Eigen-COPYING.README.txt",
      "Eigen-Source-Availability.txt",
      "Marqo-Apache-2.0.txt",
      "Model-Provenance.txt",
      "ONNXRuntime-LICENSE.txt",
      "ONNXRuntime-ThirdPartyNotices.txt",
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
    // Bind the actual runtime dependency to the exact AAR examined by the
    // passing Android ABI and 16KB alignment diagnostic.
    for (configurationName in listOf("releaseRuntimeClasspath","rehearsalEditionRuntimeClasspath")) {
      val archive = configurations.getByName(configurationName).resolvedConfiguration.resolvedArtifacts.single {
        val id = it.moduleVersion.id
        id.group == "com.microsoft.onnxruntime" && id.name == "onnxruntime-android" &&
          id.version == "1.22.0" && it.extension == "aar"
      }.file
      val digest = MessageDigest.getInstance("SHA-256")
      archive.inputStream().use { input ->
        val buffer = ByteArray(65536)
        var n=input.read(buffer)
        while(n>=0) { digest.update(buffer,0,n); n=input.read(buffer) }
      }
      check(HexFormat.of().formatHex(digest.digest()) ==
        "04a4617a9c797cf49225595e45b5546081cb34c86ac817581141577d3b7dbfe2") {
          "Resolved ONNX Runtime AAR differs from Android diagnostic"
      }
    }
  }
}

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
    getByName("debug") {
      val guardianProbe = providers.gradleProperty("novaGuardianProbe").orNull == "true"
      applicationIdSuffix = if (guardianProbe) ".capture77.guardianprobe" else ".hiddenprototype"
      versionNameSuffix = "-TEST-ONLY"
      resValue("string", "app_name", if (guardianProbe) "NovaOS Capture Recovery TEST ONLY" else "NovaOS TEST ONLY")
      buildConfigField("boolean", "HIDDEN_PROTOTYPE", "true")
      buildConfigField("boolean", "ACCEPTANCE_BROWSER_DIAGNOSTICS", "false")
    }
  }
  tasks.configureEach {
    if (novaosVersionCode >= 107 && name in setOf(
        "mergeReleaseAssets","packageRelease","assembleRelease","bundleRelease","packageReleaseBundle","signReleaseBundle",
        "mergeRehearsalEditionAssets","packageRehearsalEdition","assembleRehearsalEdition","bundleRehearsalEdition",
        "packageRehearsalEditionBundle","signRehearsalEditionBundle")) {
      dependsOn(verifyReleasePhotoModelAdmission)
      doFirst { verifyApprovedPhotoAssets() }
    }
    if (name.contains("release", ignoreCase = true)) {
      doFirst {
        check(releaseSigningConfigured) {
          "Release builds require the permanent Private Gallery signing credentials. Refusing a debug-signed release."
        }
      }
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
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
  // Candidate Android runtime, distinct from Python CPU smoke 1.22.1; verify ABI before admission.
  implementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")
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
