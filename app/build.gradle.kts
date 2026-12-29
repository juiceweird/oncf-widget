import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Release credentials live outside the repository or are supplied by CI.
val keystoreProps = Properties().apply {
    val f = file("${System.getProperty("user.home")}/.oncf-widget-signing/signing.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun signingValue(environment: String, property: String): String? =
    System.getenv(environment)?.takeIf { it.isNotBlank() } ?: keystoreProps.getProperty(property)

val releaseStore = signingValue("ONCF_KEYSTORE_PATH", "storeFile")
val releaseStorePassword = signingValue("ONCF_KEYSTORE_PASSWORD", "storePassword")
val releaseAlias = signingValue("ONCF_KEY_ALIAS", "keyAlias")
val releaseKeyPassword = signingValue("ONCF_KEY_PASSWORD", "keyPassword") ?: releaseStorePassword

android {
    namespace = "io.github.juiceweird.oncfwidget"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.juiceweird.oncfwidget"
        minSdk = 33
        targetSdk = 35
        versionCode = 11
        versionName = "1.8.2"
    }

    signingConfigs {
        create("release") {
            storeFile = releaseStore?.let { file(it) }
            storePassword = releaseStorePassword
            keyAlias = releaseAlias
            keyPassword = releaseKeyPassword
        }
    }

    buildTypes {
        release {
            // R8 shrinks code and resources (about two thirds of the APK was unused library code).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:okhttp-dnsoverhttps:4.12.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
