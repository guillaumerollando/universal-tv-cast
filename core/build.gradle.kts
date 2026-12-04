// Le moteur de l'appli, sans aucun écran : sources, réseau (NAS, DLNA), envoi vers la télé, flux, sous-titres,
// Ambiance. Partagé par l'appli du téléphone (:app) et, plus tard, celle de la télé (:tv). Voir docs/appli-tele.md.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.rollandostudio.universaltvcast.core"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
        // Achat d'essai du pack soutien : seulement pour une version construite avec -PtestUnlock (voir :app).
        buildConfigField("boolean", "TEST_UNLOCK", (project.findProperty("testUnlock") == "true").toString())
        // Clé TMDB (affiches, titres et résumés dans la langue du téléphone) : celle de gradle.properties (« tmdbKey »,
        // publique), sauf si local.properties (« tmdb.key ») ou la variable TMDB_API_KEY en donne une autre.
        // Sans clé : annuaire Cinemeta + Wikidata/Wikipédia.
        val tmdbKey = rootProject.file("local.properties").takeIf { it.exists() }?.readLines()
            ?.firstOrNull { it.startsWith("tmdb.key=") }?.substringAfter("=")?.trim()
            ?: System.getenv("TMDB_API_KEY")?.takeIf { it.isNotBlank() }
            ?: project.findProperty("tmdbKey")?.toString().orEmpty()
        buildConfigField("String", "TMDB_KEY", "\"$tmdbKey\"")
    }
    buildFeatures { buildConfig = true }
    // Mêmes versions que l'appli : « play » (Google Cast, achat du pack) et « libre » (sans rien de non libre).
    flavorDimensions += "store"
    productFlavors {
        create("play") { dimension = "store" }
        create("libre") { dimension = "store" }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}

kotlin { jvmToolchain(17) }

dependencies {
    api(libs.androidx.core.ktx)
    api(libs.kotlinx.coroutines.android)
    api(libs.androidx.annotation)
    // Lecture (aperçu des radios, analyse du son, lecteur) : le lecteur standard d'Android.
    implementation(libs.androidx.webkit)
    api(libs.media3.exoplayer)
    api(libs.media3.exoplayer.hls)
    api(libs.media3.exoplayer.dash)
    api(libs.media3.exoplayer.rtsp)
    // Dossiers partagés du réseau (Windows, Mac, NAS : SMB 1 à 3).
    api(libs.jcifs.ng)
    // Google Cast et pack soutien : version Play seulement.
    "playApi"(libs.play.cast.framework)
    "playApi"(libs.androidx.mediarouter)
    "playApi"(libs.play.billing.ktx)
    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}
