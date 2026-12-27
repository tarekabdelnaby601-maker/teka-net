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

/**
 * A release built without the Firebase config is an app that cannot pair, sign in or sync,
 * and it looks installed and healthy until someone tries. That happened: a build reached a
 * phone with no backend and every screen that needed one said "not configured on the
 * server". The release build now refuses to run without the file.
 */
val verifyFirebaseConfig by tasks.registering {
    doFirst {
        if (!file("google-services.json").exists()) {
            throw GradleException(
                "app/google-services.json is missing. A release built without it cannot pair, " +
                    "sign in or sync. Put the Firebase project's file in app/ and build again.",
            )
        }
    }
}

tasks.matching { it.name == "assembleRelease" || it.name == "bundleRelease" }.configureEach {
    dependsOn(verifyFirebaseConfig)
}

android {
    namespace = "com.tarek.tekanet"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.tarek.tekanet"
        minSdk = 26
        targetSdk = 34
        versionCode = 1070
        versionName = "0.9.170"

        // The email-link mails come back into the app on the project's own hosting domain,
        // which is only known once the Firebase config exists. Read from
        // google-services.json when it is there, so nothing has to be typed twice, and a
        // harmless placeholder keeps the manifest valid in a build without it.
        // The mails land on <project>.firebaseapp.com, not on the bare project id: the
        // filter matched "teka-net" while the link is "teka-net.firebaseapp.com", so
        // opening the mail went to the browser and never to the app.
        manifestPlaceholders["emailLinkHost"] = firebaseProjectId().let { project ->
            if (project.isBlank()) "email-link.invalid" else "$project.firebaseapp.com"
        }
        manifestPlaceholders["appLabel"] = "Teka net"

    }

    // Two installable apps, one project.
    //
    // The parent's phone and the child's phone are the same code, but a family that wants to
    // try both sides on one handset needs two packages, because Android keys an install by
    // package name. The child package has its own Firebase client id in the same project, so
    // the two never share a token or a device document.
    flavorDimensions += "app"
    productFlavors {
        create("parent") {
            dimension = "app"
            applicationId = "com.tarek.tekanet"
            manifestPlaceholders["appLabel"] = "Teka net"
            // The other app in this family, which the parent's phone also publishes: the
            // update document is keyed by package, and the publisher has to know which
            // package an APK it picked is allowed to be.
            buildConfigField("String", "SIBLING_PACKAGE", "\"com.tarek.tekanet.child\"")
        }
        create("child") {
            dimension = "app"
            applicationId = "com.tarek.tekanet.child"
            manifestPlaceholders["appLabel"] = "Teka net - الابن"
            buildConfigField("String", "SIBLING_PACKAGE", "\"com.tarek.tekanet\"")
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            // No shrink in this build, on purpose: the account removal and the new email
            // card go to his phone on their own, so anything wrong is theirs and not the
            // shrinker's. The smaller build is the next cut, one change at a time.
            isMinifyEnabled = false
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
    testImplementation("junit:junit:4.13.2")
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
}
