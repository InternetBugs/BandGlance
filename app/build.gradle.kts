plugins {
    id("com.android.application") version "8.13.1"
}

android {
    namespace = "io.github.internetbugs.bandglance"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.internetbugs.bandglance"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0-dev"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    compileOnly("io.github.libxposed:api:101.0.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
