# Négatif

Appli Android (pensée pour Pixel 9a) qui affiche la caméra en négatif : un négatif photo apparaît en positif, en direct.
Profils couleur en un geste, déclenchement manuel, minuté, automatique ou à la voix, exposition bloquée, recadrage automatique, retouche après coup, séries rangées dans des dossiers séparés.

Interface en icônes, en anglais par défaut et en français si le téléphone est en français (`res/values` et `res/values-fr`).

## Installer ou mettre à jour

### Avec GitHub
1. Envoyer le contenu de ce dossier à la racine du dépôt (Add file > Upload files, glisser le contenu, Commit changes).
2. Onglet Actions : "Build APK" se lance tout seul. Télécharger l'artefact `Negatif-apk`.
3. Sur le Pixel : ouvrir le zip, appuyer sur `app-debug.apk`, Installer.

La clé de signature est incluse (`app/debug.keystore`) : les mises à jour s'installent par-dessus et gardent profils et séries.

### Avec Android Studio
Open > ce dossier, brancher le Pixel (débogage USB activé), Run ▶.

## Utilisation

### L'écran
- En haut : pochette de la série (miniature, ou icône pour la photographier), nom de la série et nombre de vues, exposition (A = auto, cadenas = bloquée), réglages.
- En bas : bague d'objectif (on la tourne du doigt pour changer de profil), profils, état du déclenchement, vignette de la dernière photo, déclencheur, mode de déclenchement.
- Les messages s'affichent en haut de l'aperçu, jamais sur le déclencheur.

### Profils
- `Normal` (diapositive, objet) et `Inversé` (négatif brut) sont fixes.
- Trois profils perso de départ, un par type de négatif : `C-41` (couleur, masque orange), `N&B`, `ECN-2` (cinéma). Points de départ à affiner.
- Toucher un profil perso déjà choisi (il porte un crayon) ouvre ses réglages. Appui long aussi.
  1. Pipette : le petit carré central sur le bord non exposé du film, puis appuyer.
  2. Cadrer une vue, `Auto` : cale les niveaux de chaque couleur.
  3. Exposition, contraste, saturation, rouge, vert, bleu. Toucher l'icône d'un curseur le remet à zéro.
  4. Inversion et balance des blancs en icônes.
- `+` crée un profil (3 perso en gratuit, illimités en Pro).

### Déclenchement
Le bouton à droite du déclencheur change de mode (appui long = réglages) : manuel, minuteur, image nette, voix (« top »).
En mode automatique, le déclencheur démarre et arrête (carré = en cours). Les boutons de volume prennent toujours une photo.

### Exposition
- Un appui sur l'icône d'exposition bloque la luminosité actuelle (temps de pose et ISO), un autre la rend automatique.
- Elle se bloque toute seule quand on mesure le support à la pipette. Chaque série garde la sienne. La pochette reste en automatique.
- Réglages : correction de -2 à +2 IL.

### Réglages
Une icône par mode de déclenchement (et son réglage), recadrage auto et sa marge, garder le négatif, bloquer l'exposition et sa correction, Pro, conseils de prise de vue (en anglais).

### Séries
- Toucher le nom de la série : tuiles d'actions (vues, partager, retraiter avec le profil choisi, planche contact, couleurs de pellicule, importer, miroir) puis la liste des séries. Appui long sur une série : la retirer de la liste.
- La pochette se photographie avec le bouton en haut à gauche (normalement, sans inversion ni recadrage).
- Chaque série a son dossier : `Images/Negatif/<nom de la série>/`, avec `<nom>_pochette.jpg`, `<nom>_001.jpg`, `<nom>_001_negatif.jpg`...
- Planche contact (Pro) : image 9:16 (2160 x 3840), vues serrées, numéro juste sous chaque vue.
- Sans série, les photos vont directement dans `Images/Negatif`.

### Retouche après coup
- Vues de la série : toucher une vue ouvre la retouche plein écran (appui long : voir, pivoter, refaire).
- Cadre à la main, cadre auto, image entière, rétablir ; redressement de -10° à +10° ; changement de profil ; rotation de 90°.
- Les flèches, la coche et le bouton retour enregistrent ; le rendu se fait en fond.
- Avec le négatif enregistré, tout est refait à partir de lui. Sans négatif, seuls le cadrage et le redressement du positif sont possibles.

### Rotation
- La photo suit l'écran. Après chaque photo, une flèche apparaît 6 secondes : un appui tourne la photo de 90° et la rotation est retenue pour la suite de la série.

### Version gratuite et Pro
- Pro (achat unique Google Play) : minuteur, image nette, voix, profils perso illimités, planche contact, couleurs calées sur la pellicule, import. Les fonctions Pro portent un cadenas.
- Builds de test : Pro débloqué d'office ; Réglages > « Simuler la version gratuite ».
- Publication : voir le tuto « Négatif : build et publication Android ».

## Conseils
- Source de lumière blanche et homogène (IRC 95 ou plus), lumière parasite masquée.
- Film bien à plat dans un porte-négatif, poussière soufflée avant chaque bande.
- Téléphone parallèle au film. Bloquer l'exposition avant de lancer une pellicule.

## Technique
Kotlin, CameraX 1.5, Google Play Billing 9.2, AGP 9.5, compileSdk 36, minSdk 31.
- `ColorMath` : une seule matrice couleur, appliquée par le GPU à l'aperçu et à l'identique à la photo.
- `AutoCrop`, `SharpDetector`, `VoiceTrigger` (langue du téléphone), `ProManager`.
- `Media`, `ContactSheet`, `RollLevels` : fichiers de la galerie, planche contact, couleurs de pellicule.
- `ExposureLock`, `ExposureMath` : exposition bloquée en mode manuel du capteur.
- `FrameEdit`, `CropMath`, `EditRender`, `CropEditView` : retouche d'une vue.
- `Skin`, `SkinDrawables`, `LensRingView` : habillage noir et or, boutons qui se remplissent par le bas, bague d'objectif.
- Polices (licence SIL OFL) dans `assets/fonts`, icônes Material Symbols (Google, licence Apache 2.0) dans `res/drawable/ic_*.xml`.
- `confidentialite.html` : politique de confidentialité à mettre en ligne pour Google Play (remplacer VOTRE_EMAIL).
