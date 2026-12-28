import java.util.Properties

plugins {
    id("com.android.application")
}

@Suppress("UNCHECKED_CAST")
val keystoreProps = rootProject.extra["keystoreProps"] as Properties

android {
    namespace = "app.eink.weather"
    compileSdk = 34

    defaultConfig {
        applicationId = "app.eink.weather"
        minSdk = 26
        targetSdk = 34
        versionCode = 4
        versionName = "1.1"
    }

    signingConfigs {
        if (keystoreProps.containsKey("storeFile")) {
            create("release") {
                storeFile = File(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }
}

dependencies {
    implementation(project(":core"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")   // Android's own JSON classes are empty shells in local tests
}
