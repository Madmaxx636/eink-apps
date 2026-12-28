plugins {
    id("com.android.library")
}

android {
    namespace = "app.eink.updater"
    compileSdk = 34

    defaultConfig {
        minSdk = 26
    }
}

dependencies {
    implementation(project(":core"))
    testImplementation("junit:junit:4.13.2")
}
