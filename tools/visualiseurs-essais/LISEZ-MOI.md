# Essais de visualiseurs (prototypes)

Prototypes en Python (Pillow) des styles proposés pour le mode Ambiance, rendus en vidéo pour choisir avant de
les écrire dans l'appli (`cast/Visualizer.kt`). Même analyse du son que l'appli (`render.py` : FFT 2048, 48 bandes,
gain automatique ; mêmes lissages de basses, battement et teinte que `Visualizer.draw`).

- `render.py` : analyse d'un extrait `music.wav` (mono 44,1 kHz, non fourni : enregistrer 36 s d'une radio avec
  `ffmpeg -i <flux> -t 36 -ac 1 -ar 44100 music.wav`) et premiers essais.
- `styles/base.py` (ici `base.py`) : états image par image et encodage ; un fichier par style, lancé depuis le
  dossier parent du script (`python3 synthwave.py` écrit `styles/out/synthwave.mp4`).
- Styles : synthwave, pixel (ville 8 bits), disco, memphis, neons, vagues (mer japonaise), matisse (papiers
  découpés), vitrail, kaleido, hifi, aurore, lava (lampe à lave), lucioles, meduses ; nuages, pompons, feu (`camp` ou `wall`), slimes (`bounce` ou `drip`). Planches : `docs/visualiseurs/propositions.png` et `propositions-2.png`.
