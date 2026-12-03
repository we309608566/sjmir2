plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.dongyi.manhuang"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.dongyi.manhuang"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources {
            // Netty bundles this non-runtime index in many modules; keep one copy out of the APK.
            excludes += "/META-INF/INDEX.LIST"
            excludes += "/META-INF/io.netty.versions.properties"
        }
    }

    sourceSets {
        getByName("main") {
            // Compile the pinned upstream game-server sources as part of the Android app.
            java.srcDir("../../third_party/jootm2/src/main/java")
            // Bundle upstream HTML5 client and server game-data templates/configs as APK assets.
            assets.srcDir("../../third_party/jootm2/frontend")
            assets.srcDir("../../third_party/jootm2/gamedata")
        }
    }
}

dependencies {
    implementation("com.google.code.gson:gson:2.10.1")
    implementation("io.netty:netty-all:4.1.115.Final")
    // Compile/runtime JDBC API; Android native libraries are added in the next integration step.
    implementation("org.xerial:sqlite-jdbc:3.54.1.0:without-natives")
}
