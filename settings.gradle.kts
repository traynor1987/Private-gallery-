pluginManagement {
  repositories {
    google()
    // Independent Maven Central mirror for pinned plugin artifacts; the
    // canonical repository remains available as fallback.
    maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
    mavenCentral()
    gradlePluginPortal()
  }
}
dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    // Independent Maven Central mirror for pinned application dependencies;
    // the canonical repository remains available as fallback.
    maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
    mavenCentral()
    maven {
      url = uri("https://jitpack.io")
      content { includeGroup("cz.adaptech.tesseract4android") }
    }
    maven {
      url = uri("https://raw.githubusercontent.com/guardianproject/gpmaven/5fdb8dbcfe98d1b7e027e2f99bc086709870b005")
      content { includeGroup("info.guardianproject") }
    }
  }
}
rootProject.name = "Private Gallery"
include(":app")
