plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.rollandostudio.universaltvcast"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.rollandostudio.universaltvcast"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        // Version de test (-PtestUnlock) : l'heure de construction en plus, visible dans les réglages (« À propos »),
        // pour savoir sur le téléphone quelle version on essaie.
        versionName = "1.0.0" + if (project.findProperty("testUnlock") == "true")
            "-test-" + String.format("%1\$td.%1\$tm-%1\$tHh%1\$tM", System.currentTimeMillis()) else ""
        // Achat d'essai du pack soutien (un clic, sans boutique) : seulement pour une version construite avec
        // -PtestUnlock (téléphone de test de Guillaume). Jamais dans une version publiée.
        buildConfigField("boolean", "TEST_UNLOCK", (project.findProperty("testUnlock") == "true").toString())
    }

    packaging {
        resources {
            // Fichiers de BouncyCastle (venu avec la bibliothèque SMB) dont l'appli ne se sert pas : chiffrement
            // post-quantique et messages de vérification de certificats. Le code, lui, reste (R8 garde l'utile).
            excludes += listOf("org/bouncycastle/pqc/**", "org/bouncycastle/x509/*.properties", "org/bouncycastle/i18n/**")
        }
    }

    androidResources {
        // Choix de la langue de l'appli dans les réglages d'Android (13 et plus).
        generateLocaleConfig = true
        // Langues de l'appli (les traductions des bibliothèques dans d'autres langues sont écartées : APK plus léger).
        localeFilters += listOf(
            "en", "fr", "es", "de", "it", "nl", "pt-rBR",
            "ja", "ko", "zh-rCN", "zh-rTW", "ru", "uk", "pl", "cs", "ar", "tr", "hi", "in", "sv", "ro", "vi", "th",
        )
    }

    // Clé d'envoi Google Play (hors du dépôt : ~/Dev/Utils/keystore/universal-tv-cast-upload.{jks,env}) : prise si
    // l'environnement la donne (`source …/universal-tv-cast-upload.env`), sauf pour les versions de test du téléphone
    // de Guillaume (-PtestUnlock), qui restent sur la clé de debug pour s'installer par-dessus les précédentes.
    val upload = System.getenv("UTC_UPLOAD_STORE_FILE")?.takeIf { project.findProperty("testUnlock") != "true" }
    signingConfigs {
        if (upload != null) create("upload") {
            storeFile = file(upload)
            storePassword = System.getenv("UTC_UPLOAD_STORE_PASSWORD")
            keyAlias = System.getenv("UTC_UPLOAD_KEY_ALIAS")
            keyPassword = System.getenv("UTC_UPLOAD_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (upload != null) "upload" else "debug")
        }
    }
    // Deux versions tirées du même code :
    //  - « play » : la version publiée, avec Google Cast (bibliothèque de Google, non libre) en plus du DLNA ;
    //  - « libre » : sans aucune bibliothèque non libre (pour F-Droid) ; DLNA seul, Google Cast absent.
    flavorDimensions += "store"
    productFlavors {
        // Lien envoyé par « Partager l'appli » : la fiche du store d'où vient cette version.
        create("play") {
            dimension = "store"
            buildConfigField("String", "SHARE_URL", "\"https://play.google.com/store/apps/details?id=com.rollandostudio.universaltvcast\"")
        }
        create("libre") {
            dimension = "store"
            versionNameSuffix = "-libre"
            buildConfigField("String", "SHARE_URL", "\"https://github.com/guillaumerollando/universal-tv-cast\"")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests.isReturnDefaultValues = true }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin { jvmToolchain(17) }

dependencies {
    val bom = platform("androidx.compose:compose-bom:2025.05.00")
    implementation(bom)
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("dev.chrisbanes.haze:haze:1.6.4") // flou derrière la barre d’onglets
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.webkit:webkit:1.13.0")
    // Google Cast : version Play seulement.
    "playImplementation"("com.google.android.gms:play-services-cast-framework:22.1.0")
    "playImplementation"("androidx.mediarouter:mediarouter:1.7.0")
    // Avis sur le Play Store, sans quitter l'appli (version Play).
    "playImplementation"("com.google.android.play:review-ktx:2.0.2")
    // Pack soutien (achat unique, Google Play Billing ; même version que les jeux du studio).
    "playImplementation"("com.android.billingclient:billing-ktx:9.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.6")
    // Lecture sur le téléphone (vidéos du web, HLS, sous-titres) : le lecteur standard d'Android.
    implementation("androidx.media3:media3-exoplayer:1.6.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.6.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.6.1")
    // RTSP et RTMP (listes de chaînes) : lus par le lecteur du téléphone.
    implementation("androidx.media3:media3-exoplayer-rtsp:1.6.1")
    implementation("androidx.media3:media3-datasource-rtmp:1.6.1")
    implementation("androidx.media3:media3-ui:1.6.1")
    // Dossiers partagés du réseau (Windows, Mac, NAS : SMB 1 à 3).
    implementation("eu.agno3.jcifs:jcifs-ng:2.1.10")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
