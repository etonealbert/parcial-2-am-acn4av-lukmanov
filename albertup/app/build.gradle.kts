plugins {
    alias(libs.plugins.android.application)
}

// The exam build uses the real Firebase client from the Firebase Console.
// A clean checkout or the committed example can build without an initialized Firebase app.
val googleServicesConfig = file("google-services.json")
if (googleServicesConfig.isFile && "REPLACE_WITH_" !in googleServicesConfig.readText()) {
    apply(plugin = "com.google.gms.google-services")
}

android {
    namespace = "com.example.albertup"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.albertup"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.activity)
    implementation(libs.constraintlayout)
    implementation(libs.recyclerview)
    implementation(libs.retrofit.core)
    implementation(libs.retrofit.gson)
    implementation(libs.glide)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    testImplementation(libs.junit)
}
