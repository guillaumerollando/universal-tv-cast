package com.rollandostudio.universaltvcast.tv

import android.app.Application
import com.rollandostudio.universaltvcast.cast.TvCast

/** Démarrage de l'appli télé : le moteur lit tout sur l'appareil lui-même (pas d'autre télé à chercher). */
class TvApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        TvCast.thisDevice = true
        TvCast.init(this)
    }
}
