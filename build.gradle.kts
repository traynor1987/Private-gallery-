buildscript {
  repositories {
    google()
    // Independent Maven Central mirror for pinned buildscript artifacts; the
    // canonical repository remains available as fallback.
    maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
    mavenCentral()
    gradlePluginPortal()
  }
  dependencies {
    classpath("com.android.tools.build:gradle:9.3.3")
    classpath("org.jetbrains.kotlin:compose-compiler-gradle-plugin:2.3.10")
  }
}
