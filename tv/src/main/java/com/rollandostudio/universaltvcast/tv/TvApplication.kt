package com.rollandostudio.universaltvcast.tv

import android.app.Application
import com.rollandostudio.universaltvcast.cast.TvCast
import com.rollandostudio.universaltvcast.link.Snapshot
import com.rollandostudio.universaltvcast.link.TvLink

/**
 * Démarrage de l'appli télé : d'abord les réglages reçus du téléphone relié (avant que le moteur ne les lise), puis
 * le moteur, qui lit tout sur l'appareil lui-même, et l'écoute du téléphone sur le Wi-Fi.
 */
class TvApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // La vidéothèque a lu ses dossiers avant nous (elle démarre avec le moteur) : on les lui fait relire, sinon un
        // dossier de NAS reçu du téléphone n'était lu qu'au lancement suivant.
        if (Snapshot.applyPending(this)) com.rollandostudio.universaltvcast.lan.Videotheque.init(this)
        TvCast.thisDevice = true
        TvCast.init(this)
        UiSounds.init(this)
        // Pack soutien : celui du téléphone relié (recopié), ou acheté sur la télé (Google Play).
        com.rollandostudio.universaltvcast.data.SupportStore.prepare(this)
        WatchNext.start(this)
        runCatching { TvLink.start(this) }
    }
}
