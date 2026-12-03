// Identité visuelle commune au téléphone (:app) et à la télé (:tv) : couleurs, polices, thème, accent du pack soutien.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.rollandostudio.universaltvcast.uicommon"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    flavorDimensions += "store"
    productFlavors {
        create("play") { dimension = "store" }
        create("libre") { dimension = "store" }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

kotlin { jvmToolchain(17) }

dependencies {
    api(project(":core"))
    val bom = platform("androidx.compose:compose-bom:2025.05.00")
    api(bom)
    api("androidx.compose.ui:ui")
    api("androidx.compose.material3:material3")
    api("androidx.compose.material:material-icons-extended")
    api("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
}
