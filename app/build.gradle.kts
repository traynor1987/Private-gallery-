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
// Separate disposable debug identity for the encrypted reminder fixture; never a release input.
val companionReminderDiagnostic = providers.gradleProperty("novaosCompanionReminderDiagnostic").orNull == "true"
if (companionReminderDiagnostic) {
  val excludedProperties = listOf("novaosBuild102Preview", "novaosTestEditionJourney", "novaosJourneyVariant",
      "novaPhotoModelDiagnostic", "novaPhotoModelDiagnosticAssets", "novaPhotoModelApprovedAssets",
      "novaGuardianProbe", "novaos106OwnerInterfaceReview", "PRIVATE_GALLERY_ACCEPTANCE_DIAGNOSTICS",
      "PRIVATE_GALLERY_STORE_FILE", "PRIVATE_GALLERY_STORE_PASSWORD", "PRIVATE_GALLERY_KEY_ALIAS", "PRIVATE_GALLERY_KEY_PASSWORD")
  check(excludedProperties.none { providers.gradleProperty(it).isPresent }) {
    "Companion diagnostic must use only the isolated debug identity and no release credentials"
  }
}
val novaosVersionCode = 106
val novaosVersionName = "2.5.0"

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
  val noticeNames = setOf("TinyCLIP-MIT.txt", "CLIP-tokenizer-MIT.txt", "Marqo-Apache-2.0.txt",
      "Model-Provenance.txt", "ONNXRuntime-LICENSE.txt", "ONNXRuntime-ThirdPartyNotices.txt")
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
  verify(models.resolve("semantic-uint8.onnx"),24281512,24281512,"10921310ddef06557ec1598d1260470a0a4db53f70ffe0deb60b946dcad6d27a")
  verify(models.resolve("sensitive.onnx"),6661897,6661897,"20cc99a8986320972273253325975203f2a647ca0010a1ac9c869a0dbb9eb77d")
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
      applicationIdSuffix = when {
        companionReminderDiagnostic -> ".companionreminderdiagnostic"
        guardianProbe -> ".capture77.guardianprobe"
        else -> ".hiddenprototype"
      }
      versionNameSuffix = "-TEST-ONLY"
      resValue("string", "app_name", when {
        companionReminderDiagnostic -> "NovaOS Companion Reminder Diagnostic"
        guardianProbe -> "NovaOS Capture Recovery TEST ONLY"
        else -> "NovaOS TEST ONLY"
      })
      // Exercise the exact existing Test Edition guard: no actual Android reminder alarms.
      if (companionReminderDiagnostic) buildConfigField("boolean", "NOVAOS_TEST_EDITION", "true")
      buildConfigField("boolean", "HIDDEN_PROTOTYPE", "true")
      buildConfigField("boolean", "ACCEPTANCE_BROWSER_DIAGNOSTICS", "false")
    }
  }
  tasks.configureEach {
    if (companionReminderDiagnostic &&
        (name.contains("release", ignoreCase = true) || name.contains("rehearsalEdition", ignoreCase = true) ||
            name.startsWith("publish", ignoreCase = true) || name == "verifyReleasePhotoModelAdmission")) {
      doFirst { error("Companion reminder diagnostic must not execute release or rehearsal tasks") }
    }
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
        if (companionReminderDiagnostic) "$novaosVersionName-COMPANION-REMINDER-DIAGNOSTIC"
        else if (it) "$novaosVersionName-TEST-ONLY" else "1.7.38.7-TEST-ONLY"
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
