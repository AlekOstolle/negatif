# Négatif

Appli Android (testée pour Pixel 9a) qui affiche la caméra en négatif : un négatif photo apparaît en positif, en direct.
Profils couleur en bas de l'écran, un clic pour changer. Le déclencheur enregistre directement la photo inversée et filtrée.

## Installer sur le Pixel

### Option A : Android Studio (le plus simple)
1. Sur le Pixel : Paramètres > À propos du téléphone > appuyer 7 fois sur "Numéro de build", puis Paramètres > Système > Options pour les développeurs > activer "Débogage USB".
2. Android Studio (version récente) > Open > choisir ce dossier `Negatif`. Laisser la synchro Gradle finir (il télécharge ce qu'il faut).
3. Brancher le Pixel en USB, accepter l'autorisation sur le téléphone, choisir le Pixel en haut puis Run ▶.

### Option B : GitHub, sans Android Studio
1. Pousser ce dossier dans un dépôt GitHub.
2. Onglet Actions > "Build APK" se lance tout seul (ou "Run workflow").
3. Télécharger l'artefact `Negatif-apk`, le dézipper, copier `app-debug.apk` sur le téléphone et l'ouvrir (autoriser l'installation d'applis inconnues pour ton gestionnaire de fichiers).

## Utilisation

- **Profils (en bas)** : un appui = profil actif.
  - `Normal` : caméra sans traitement (pour cadrer, ou pour des diapos).
  - `Inversé` : inversion simple.
  - `N&B` : négatif noir et blanc.
  - `Couleur` : négatif couleur avec compensation d'un masque orange "moyen".
  - `Perso 1, 2, 3` : tes profils réglables. `+` en crée un nouveau à partir du profil actif.
- **Régler un profil** : appui long sur un profil perso (appui long sur un profil fixe = en faire une copie perso).
  1. `Pipette support` : place le petit carré central sur une zone non exposée du film (le bord orange entre deux vues) et appuie. Le support devient noir pur.
  2. Cadre une vue et appuie sur `Auto` : chaque couleur est étirée de son noir à son blanc. C'est ce qui enlève la dominante orange.
  3. Affine avec Exposition, Contraste, Saturation, Rouge, Vert, Bleu. Toucher le nom d'un curseur le remet à zéro.
  4. `Balance des blancs` : garde une valeur fixe (Lumière du jour par défaut) pour que les couleurs restent identiques d'une vue à l'autre. À choisir selon ta source de lumière.
  5. `Enregistrer`. Un réglage par type de pellicule (Portra, Gold, Ektar, N&B...) et ensuite c'est un clic.
- **Déclencheur** : bouton rond ou boutons de volume. Les photos vont dans `Images/Negatif` (visibles dans Google Photos).
- **+ négatif brut** (à droite) : enregistre aussi l'image non traitée à côté (utile pour retraiter plus tard).
- **Aperçu** : toucher = mise au point et mesure verrouillées à cet endroit, appui long = retour en mise au point auto, pincer = zoom.
- La miniature à gauche ouvre la dernière photo.

## Conseils de prise de vue

- Source de lumière blanche et homogène derrière le négatif (table lumineuse, tablette ou écran affichant du blanc).
- Masquer la lumière autour du négatif : la lumière parasite fausse l'Auto (l'Auto ignore déjà 10 % de bord et ce qui est plus clair que le support).
- Téléphone bien parallèle au film, zoom 2x environ pour éviter la déformation et rester net.

## Technique

Kotlin, CameraX 1.5, AGP 9.5, compileSdk 36, minSdk 31.
Le traitement est une seule matrice couleur (inversion normalisée par la couleur du support, niveaux par canal, balance, exposition, contraste, saturation), appliquée par le GPU sur l'aperçu et à l'identique sur la photo pleine résolution (`Profile.kt`, `ColorMath`).
