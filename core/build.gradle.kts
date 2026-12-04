// Le moteur de l'appli, sans aucun écran : sources, réseau (NAS, DLNA), envoi vers la télé, flux, sous-titres,
// Ambiance. Partagé par l'appli du téléphone (:app) et, plus tard, celle de la télé (:tv). Voir docs/appli-tele.md.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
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
    api("androidx.core:core-ktx:1.16.0")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    api("androidx.annotation:annotation:1.9.1")
    // Lecture (aperçu des radios, analyse du son, lecteur) : le lecteur standard d'Android.
    implementation("androidx.webkit:webkit:1.13.0")
    api("androidx.media3:media3-exoplayer:1.6.1")
    api("androidx.media3:media3-exoplayer-hls:1.6.1")
    api("androidx.media3:media3-exoplayer-dash:1.6.1")
    api("androidx.media3:media3-exoplayer-rtsp:1.6.1")
    api("androidx.media3:media3-datasource-rtmp:1.6.1")
    // Dossiers partagés du réseau (Windows, Mac, NAS : SMB 1 à 3).
    api("eu.agno3.jcifs:jcifs-ng:2.1.10")
    // Google Cast et pack soutien : version Play seulement.
    "playApi"("com.google.android.gms:play-services-cast-framework:22.1.0")
    "playApi"("androidx.mediarouter:mediarouter:1.7.0")
    "playApi"("com.android.billingclient:billing-ktx:9.1.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
