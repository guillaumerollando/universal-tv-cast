// Identité visuelle commune au téléphone (:app) et à la télé (:tv) : couleurs, polices, thème, accent du pack soutien.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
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

// Classes du moteur déclarées stables pour Compose (immuables) : voir le fichier.
composeCompiler { stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("compose-stability.conf")) }

dependencies {
    api(project(":core"))
    val bom = platform(libs.compose.bom)
    api(bom)
    api(libs.compose.ui)
    api(libs.compose.material3)
    api(libs.compose.material.icons.extended)
    api(libs.lifecycle.runtime.compose)
}
