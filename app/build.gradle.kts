plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
}

// The Google services plugin runs only when a real Firebase config is present, so the
// project still builds and installs before the Firebase project exists. Drop
// app/google-services.json in and the next build picks it up with no other change.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

/**
 * The Firebase project id, from the config file the build already needs.
 *
 * Empty when the file is absent: the project still builds and installs, the email card says
 * Firebase is not set up, and no manifest placeholder is left unresolved.
 */
fun firebaseProjectId(): String {
    val config = file("google-services.json")
    if (!config.exists()) return ""
    return runCatching {
        @Suppress("UNCHECKED_CAST")
        val json = groovy.json.JsonSlurper().parse(config) as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        ((json["project_info"] as? Map<String, Any?>)?.get("project_id") as? String).orEmpty()
    }.getOrDefault("")
}

android {
    namespace = "com.tarek.tekanet"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.tarek.tekanet"
        minSdk = 26
        targetSdk = 34
        versionCode = 964
        versionName = "0.9.64"

        // The email-link mails come back into the app on the project's own hosting domain,
        // which is only known once the Firebase config exists. Read from
        // google-services.json when it is there, so nothing has to be typed twice, and a
        // harmless placeholder keeps the manifest valid in a build without it.
        manifestPlaceholders["emailLinkHost"] = firebaseProjectId().ifBlank { "email-link.invalid" }

        // One ABI, not four: each extra ABI is another copy of the native libraries inside
        // the same file, and nothing on his phones loads anything but 64-bit ARM.
        ndk {
            abiFilters += "arm64-v8a"
        }

    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            // The shrink is this cut's only change, so anything wrong on his phone is
            // the shrinker's and nothing else. Both settings only remove what nothing
            // reaches; proguard-rules.pro keeps the parts that are built by name.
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

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    debugImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.2")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.navigation:navigation-compose:2.7.7")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.work:work-runtime-ktx:2.9.0")

    implementation("com.google.dagger:hilt-android:2.51.1")
    ksp("com.google.dagger:hilt-android-compiler:2.51.1")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation(platform("com.google.firebase:firebase-bom:33.1.2"))
    implementation("com.google.firebase:firebase-auth-ktx")
    implementation("com.google.firebase:firebase-firestore-ktx")
    implementation("com.google.firebase:firebase-messaging-ktx")
    implementation("com.google.firebase:firebase-storage-ktx")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")

    implementation("com.google.zxing:core:3.5.3")

    testImplementation("junit:junit:4.13.2")
}
