import java.util.Properties

plugins {
    id("com.android.application")
}

@Suppress("UNCHECKED_CAST")
val keystoreProps = rootProject.extra["keystoreProps"] as Properties

android {
    namespace = "app.eink.files"
    compileSdk = 34

    defaultConfig {
        applicationId = "app.eink.files"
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

    packaging {
        resources {
            // Libraries' own metadata, and parts of Bouncy Castle that SMB does not use.
            excludes += listOf("META-INF/versions/**", "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*",
                    "org/bouncycastle/pqc/**", "org/bouncycastle/x509/**")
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
    testImplementation("junit:junit:4.13.2")

    implementation(project(":core"))
    // SMB (Windows and Samba shares) is the one protocol not written here; this brings in Bouncy Castle for its encryption.
    implementation("com.hierynomus:smbj:0.15.0")
}
