pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositories {
        google()
        // Googles Spiegel von Maven Central, nur für die Testlaufzeit: das Original drosselt die großen Dateien
        maven("https://maven-central.storage-download.googleapis.com/maven2") { content { includeGroup("org.robolectric") } }
        mavenCentral()
    }
}
rootProject.name = "Notes"
include(":app")
