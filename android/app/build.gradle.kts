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
        versionCode = 24
        versionName = "0.3.12"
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
            excludes += "/META-INF/INDEX.LIST"
            excludes += "/META-INF/io.netty.versions.properties"
        }
    }

    sourceSets {
        getByName("main") {
            java.srcDir("../../third_party/jootm2/src/main/java")
            assets.srcDir("../../third_party/jootm2/frontend")
            assets.srcDir("../../third_party/jootm2/gamedata")
        }
    }
}

dependencies {
    implementation("com.google.code.gson:gson:2.10.1")
    implementation("io.netty:netty-all:4.1.115.Final")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.xerial:sqlite-jdbc:3.54.1.0:without-natives")
}
