plugins {
    id("com.android.library")
}

android {
    namespace = "app.eink.core"
    compileSdk = 34

    defaultConfig {
        minSdk = 26
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
