import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.sudosoc.sudoplay"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.sudosoc.sudoplay"
        minSdk = 26
        targetSdk = 35
        versionCode = 29
        versionName = "0.23.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // The same key for every release, so an update installs over the old version. It comes from keystore.properties on a
    // developer machine or from environment variables in CI; it is never stored in the repository.
    val keyFile = rootProject.file("keystore.properties")
    val keyProps = Properties().apply { if (keyFile.exists()) keyFile.inputStream().use { load(it) } }
    fun secret(property: String, env: String): String? = keyProps.getProperty(property) ?: System.getenv(env)?.takeIf { it.isNotBlank() }
    val storePath = secret("storeFile", "SIGNING_STORE_FILE")

    signingConfigs {
        if (storePath != null) create("fixed") {
            storeFile = file(storePath)
            storePassword = secret("storePassword", "SIGNING_PASSWORD")
            keyAlias = secret("keyAlias", "SIGNING_KEY_ALIAS") ?: "sudoplay"
            keyPassword = secret("keyPassword", "SIGNING_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // without the fixed key (a pull request, a fresh clone) the debug key is used, and CI refuses to publish that
            signingConfig = signingConfigs.findByName("fixed") ?: signingConfigs.getByName("debug")
        }
    }
    lint {
        // Media3 marks most of its API "unstable"; the files that use it opt in for the Kotlin compiler, which lint does not read
        // (ProduceState… is a known false positive here: every flagged block does assign `value`)
        disable += listOf("UnsafeOptInUsageError", "ProduceStateDoesNotAssignValue")
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            // Robolectric reads Android from files Gradle already downloaded, instead of fetching them while the tests run
            all {
                // each test class in its own process: screen tests cannot inherit unfinished state from another class
                it.setForkEvery(1)
                it.dependsOn("robolectricJars")
                it.systemProperty("robolectric.offline", "true")
                it.systemProperty("robolectric.dependency.dir", layout.buildDirectory.dir("robolectric-jars").get().asFile.absolutePath)
            }
        }
    }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

// one configuration per Android version: in a shared one Gradle would keep only the newest
tasks.register<Sync>("robolectricJars") {
    listOf("14-robolectric-10818077-i7", "15-robolectric-12650502-i7").forEach { version ->
        from(configurations.detachedConfiguration(dependencies.create("org.robolectric:android-all-instrumented:$version")).apply { isTransitive = false })
    }
    into(layout.buildDirectory.dir("robolectric-jars"))
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
    implementation("com.google.guava:guava:33.3.1-android")
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.27.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // only for the permission to keep a backup in the user's Google Drive
    implementation("com.google.android.gms:play-services-auth:21.4.0")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.json:json:20240303")
    // screen tests on the computer (Robolectric) and the same start-up checks on a real Android (emulator in CI)
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.test:core:1.6.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:rules:1.6.1")
}
