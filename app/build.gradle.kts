plugins {
    id("com.android.application") version "8.13.1"
}

android {
    namespace = "io.github.internetbugs.bandglance"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.internetbugs.bandglance"
        minSdk = 34
        targetSdk = 36
        versionCode = 6
        versionName = "0.3.1"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("debug")
        }
    }
}

dependencies {
    compileOnly("io.github.libxposed:api:102.0.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
