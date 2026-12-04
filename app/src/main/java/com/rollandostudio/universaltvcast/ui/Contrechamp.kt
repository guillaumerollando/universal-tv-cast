package com.rollandostudio.universaltvcast.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * La fiche d'un titre demandé par Contrechamp (lien « universaltvcast://title/… ») : la même que depuis l'accueil
 * ([detailOf]), par-dessus l'écran en cours. Une série d'un service ouvre ses épisodes comme sur l'accueil.
 */
@Composable
internal fun LinkedTitle() {
    val item by Nav.openTitle.collectAsState()
    var vodSeries by remember { mutableStateOf<VodItem?>(null) }
    val d = remember(item) { item?.let { detailOf(it) { v -> vodSeries = VodItem(v.account, null, v.series) } } }
    // Un autre lien pendant qu'une fiche est ouverte : une fiche neuve (son état ne passe pas de l'une à l'autre).
    d?.let { key(it) { DetailSheet(it) { Nav.openTitle.value = null } } }
    vodSeries?.series?.let { sr -> SeriesSheet(vodSeries!!.account, sr, onDismiss = { vodSeries = null }, onPlayed = { vodSeries = null }) }
}
