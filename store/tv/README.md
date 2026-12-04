# Version télé (Android TV / Google TV) : ce qu'il faut pour la publier

Même appli, même fiche, même identifiant (`com.rollandostudio.universaltvcast`) que la version téléphone : la Play
Console accepte un second paquet réservé aux télés (« Android TV », piste dédiée). Préparé le 2026-12-04, **rien
n'est publié** (accord de Guillaume avant tout envoi).

## Dans ce dossier

- `tv-banner-1280x720.png` : la bannière télé de la fiche (exigée pour les télés), mêmes couleurs et police que l'appli ;
  source : `banner.html` (rendu par Chrome sans fenêtre, 1280 × 720). La bannière de l'appli elle-même
  (`tv/src/main/res/drawable-xhdpi/tv_banner.png`, 640 × 360) a déjà le nom de l'appli écrit, comme Google le demande.
- `fr-FR/`, `en-US/` : 4 captures télé 1920 × 1080 chacune : accueil (bandeau cinéma), fiche d'un film, grille
  d'Ambiance, une ambiance sur la télé. Les autres langues reprennent `en-US`.
  Faites sur l'émulateur Google TV avec le faux NAS en mode films libres (`FAKE_STORE=1 tools/test-tele/fakenas.py`) :
  seulement des films de la Blender Foundation (CC BY), aucune marque ni œuvre protégée, comme les captures téléphone.

## Ce que Google vérifie pour une appli télé (vérifié sur l'APK de publication)

| Exigence | État |
|---|---|
| Lanceur des télés (`LEANBACK_LAUNCHER`), bannière avec le nom | fait |
| Pas d'écran tactile exigé, micro facultatif, **Wi-Fi facultatif** (télés en Ethernet) | fait (le Wi-Fi était exigé sans le vouloir, corrigé) |
| Tout se fait à la télécommande, Retour revient en arrière puis quitte | fait |
| Lecture/pause de la télécommande | fait (lecteur) |
| Format AAB, versionCode distinct du téléphone | `:tv:bundlePlayRelease`, versionCode 100001 |
| API cible 36 (Android 16) | fait |
| **Pages mémoire de 16 Ko** (obligatoire depuis novembre 2025) | **BLOQUANT** : `librtmp-jni.so` (lecture des flux RTMP, `media3-datasource-rtmp`, client antmedia 3.2.0, dernière version) n'est pas aligné. Touche aussi la version téléphone. À trancher : retirer la lecture RTMP (rare dans les listes de chaînes) ou recompiler la bibliothèque |
| Au moins une capture télé, bannière 1280 × 720 | dans ce dossier |
| Les 4 incontournables (partager, noter, signaler, signature) | Réglages › À propos (QR codes, la télé n'a ni mail ni partage) |

## Construire le paquet télé

```
source ~/Dev/Utils/keystore/universal-tv-cast-upload.env && ./gradlew :tv:bundlePlayRelease
```
→ `tv/build/outputs/bundle/playRelease/tv-play-release.aab` (signé par la même clé d'envoi que le téléphone).

## Dans la Play Console (à faire avec Guillaume, après la version téléphone)

1. « Paramètres avancés » › « Facteurs de forme » › ajouter **Android TV** (piste « Android TV uniquement »).
2. Fiche : bannière télé + captures télé (sections « Android TV » de la fiche, par langue).
3. Envoyer l'AAB télé sur cette piste (test fermé d'abord, comme le téléphone), puis la soumettre à l'**examen télé**
   (manuel, plusieurs jours ; refus fréquent pour un détail de navigation : réponse par mail à l'adresse du compte).
4. Rien de plus pour la sécurité des données : la version télé n'envoie rien de plus que le téléphone (annuaire TMDB et
   les mêmes services publics ; la recherche vocale passe par le service de Google de la télé).
