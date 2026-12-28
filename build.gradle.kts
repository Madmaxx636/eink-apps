import java.util.Properties

plugins {
    id("com.android.application") version "9.2.1" apply false
    id("com.android.library") version "9.2.1" apply false
}

// The release key lives outside the project (default ~/.minimal-launcher-keystore/keystore.properties, or the file named by
// MINIMAL_KEYSTORE_PROPERTIES) and is never committed. The suite apps read it from here; without it a release build is unsigned.
extra["keystoreProps"] = Properties().apply {
    val file = System.getenv("MINIMAL_KEYSTORE_PROPERTIES")?.let { File(it) }
        ?: File(System.getProperty("user.home"), ".minimal-launcher-keystore/keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

// Every app is built twice. "auto" can update itself from the GitHub releases; "manual" has no update code at all and
// no extra permissions. Both have the same application id and key, so either can be installed over the other.
subprojects {
    pluginManager.withPlugin("com.android.application") {
        extensions.configure<com.android.build.api.dsl.ApplicationExtension> {
            flavorDimensions += "updates"
            productFlavors {
                create("manual") { dimension = "updates" }
                create("auto") { dimension = "updates" }
            }
        }
        dependencies.add("autoImplementation", project(":updater"))
    }
}
