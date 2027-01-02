plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing is supplied through environment variables (locally or in GitHub
// Actions) so no keystore or password is ever committed.
val releaseKeystoreFile: String? = System.getenv("INKDARK_KEYSTORE_FILE")
val releaseKeystorePassword: String? = System.getenv("INKDARK_KEYSTORE_PASSWORD")
val releaseKeyAlias: String? = System.getenv("INKDARK_KEY_ALIAS")
val releaseKeyPassword: String? = System.getenv("INKDARK_KEY_PASSWORD")
val hasReleaseSigning = listOf(
    releaseKeystoreFile,
    releaseKeystorePassword,
    releaseKeyAlias,
    releaseKeyPassword,
).all { !it.isNullOrBlank() }

android {
    namespace = "app.inkdark.reader"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.inkdark.reader"
        minSdk = 26
        targetSdk = 35
        versionCode = 20
        versionName = "1.3.7"
        manifestPlaceholders["appLabel"] = "InkDark"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseKeystoreFile!!)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            manifestPlaceholders["appLabel"] = "InkDark debug"
        }
        release {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    // Keep this explicit: androidx.biometric:1.2.0-alpha05 transitively pulls in
    // androidx.fragment:1.2.5, whose FragmentActivity rejects request codes above 0xFFFF.
    // ActivityResultRegistry (activity 1.9.3) generates such codes for every
    // rememberLauncherForActivityResult launch, which made every file picker throw
    // "Can only use lower 16 bits for requestCode". Modern fragment (1.3+) removed the limit.
    implementation("androidx.fragment:fragment:1.8.5")
    implementation("androidx.biometric:biometric:1.2.0-alpha05")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Offline HTML extraction (reader mode). Pure JVM library, no network code used.
    implementation("org.jsoup:jsoup:1.18.3")

    // Offline archive extraction (BZ2/7Z/XZ). Pure-Java decompression, no network code used.
    implementation("org.apache.commons:commons-compress:1.21")
    implementation("org.tukaani:xz:1.9")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}
