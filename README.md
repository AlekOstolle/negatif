# Négatif

Appli Android (pensée pour Pixel 9a) qui affiche la caméra en négatif : un négatif photo apparaît en positif, en direct.
Profils couleur en un geste, déclenchement manuel, minuté, automatique ou à la voix, exposition bloquée, recadrage automatique, retouche après coup, séries rangées dans des dossiers séparés.

Interface en icônes, en anglais par défaut et en français si le téléphone est en français (`res/values` et `res/values-fr`). Sur Android 13+, la langue peut aussi se choisir pour Négatif seule : Paramètres > Système > Langues > Langues des applications.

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
- En haut : la série en cours (icône des séries, nom, nombre de vues ; un appui ouvre son menu), réglages.
- En bas : profils, état du déclenchement, vignette de la dernière photo, déclencheur, mode de déclenchement.
- Les messages s'affichent en haut de l'aperçu, jamais sur le déclencheur.
- Les boutons réagissent tout de suite ; seuls les profils se remplissent par le bas.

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
Le bouton à droite du déclencheur change de mode (appui long = réglages) : manuel, minuteur, stable (photo dès que le négatif ne bouge plus), voix.
Minuteur et stable : le déclencheur démarre et arrête (carré = en cours). Voix : le micro écoute dès que le mode est choisi, dire « top » prend la photo, le déclencheur aussi. Les boutons de volume prennent toujours une photo.

### Exposition
- Pro : Réglages > « Bloquer l'exposition » fige la luminosité actuelle (temps de pose et ISO) ; correction de -2 à +2 IL.
- Avec Pro, elle se bloque toute seule quand on mesure le support à la pipette. Chaque série garde la sienne.

### Réglages
Section « Déclencheur » : une tuile par mode, la phrase qui dit ce qu'il fait et son réglage. Puis :
- recadrage auto, avec le format du film (Auto, 24x36, 18x24, 6x4,5, 6x6, 6x7) et la marge ;
- garder le négatif, son du déclencheur (imposé dans les pays qui l'exigent) ;
- après la ligne, la section Pro : qualité JPEG (80 à 100 ; 95 sans Pro), RAW (DNG), bloquer l'exposition et sa correction, niveau à bulle, puis l'achat ;
- conseils de prise de vue (en anglais).

Un cadenas or marque ce qui est réservé à Pro.

### RAW (Pro)
- Chaque déclenchement enregistre aussi le négatif brut du capteur en DNG (`<nom>_001_raw.dng`) dans le dossier de la série, sans inversion, profil, recadrage ni rotation : à inverser dans Lightroom ou Negative Lab Pro.
- Fichiers lourds. Il faut un téléphone qui sait prendre RAW et JPEG ensemble : sinon l'option est grisée avec un message. Si le téléphone refuse le RAW avec l'analyse en direct, l'appli le dit et reste en JPEG.

### Niveau (Pro)
- Petit niveau en haut à droite de l'aperçu : la bulle part du côté trop haut et devient or sous 0,7°, avec une petite vibration.
- Par défaut il vise l'horizontale. Pour viser la table elle-même : poser le téléphone à plat sur la table lumineuse et rester appuyé sur le niveau.

### Séries
- Toucher le nom de la série : son nom, ses vues en bande juste dessous, les tuiles (partager, planche contact, importer, miroir), puis la liste des séries, chacune avec la même icône. Appui long sur une série : la retirer de la liste.
- Chaque série a son dossier : `Images/Negatif/<nom de la série>/`, avec `<nom>_001.jpg`, `<nom>_001_negatif.jpg`, `<nom>_planche.jpg`...
- Planche contact (Pro, tuile du menu de la série) : enregistrée directement dans le dossier de la série, en 9:16 (2160 x 3840), vues serrées, numéro juste sous chaque vue. Une nouvelle planche remplace l'ancienne.
- Sans série, les photos vont directement dans `Images/Negatif`.

### Retouche après coup
- Dans le menu de la série, toucher une vue ouvre la retouche plein écran (appui long : voir, pivoter, refaire).
- Cadre à la main, cadre auto, image entière, rétablir ; redressement de -10° à +10° ; changement de profil ; rotation de 90°.
- Les flèches, la coche et le bouton retour enregistrent ; le rendu se fait en fond.
- Avec le négatif enregistré, tout est refait à partir de lui. Sans négatif, seuls le cadrage et le redressement du positif sont possibles.

### Recadrage automatique
- La vue est cherchée entre les deux bandes de séparation (noires une fois inversées) et les bords du film, que la source lumineuse soit visible ou cachée par un porte-négatif.
- Si un noir de l'image touche un bord, la largeur de la bande d'en face sert de référence (les deux séparations d'une vue ont la même largeur).
- Avec un format choisi dans les réglages, les proportions de la vue sont imposées : plus fiable quand un noir se confond avec le support. Laisser « Auto » si les formats sont mélangés.
- Réglages : marge de -5 à +10 %.

### Rotation
- La photo suit l'écran. Après chaque photo, une flèche apparaît 6 secondes : un appui tourne la photo de 90° et la rotation est retenue pour la suite de la série.

### Version gratuite et Pro
- Pro (achat unique Google Play) : minuteur, stable, voix, profils perso illimités, planche contact, import, qualité JPEG, RAW (DNG), exposition bloquée et sa correction, niveau. Les fonctions Pro portent un cadenas or.
- Builds de test : Pro débloqué d'office ; Réglages > « Simuler la version gratuite ».
- Publication : voir le tuto « Négatif : build et publication Android ».

## Conseils
- Source de lumière blanche et homogène (IRC 95 ou plus), lumière parasite masquée.
- Film bien à plat dans un porte-négatif, poussière soufflée avant chaque bande.
- Téléphone parallèle au film. Bloquer l'exposition avant de lancer une pellicule.

## Technique
Kotlin, CameraX 1.5, Google Play Billing 9.2, AGP 9.5, compileSdk 36, minSdk 31.
- `ColorMath` : une seule matrice couleur, appliquée par le GPU à l'aperçu et à l'identique à la photo.
- `AutoCrop` (bandes de séparation et bords du film), `SharpDetector`, `VoiceTrigger` (langue de l'appli), `ProManager`.
- `Media`, `ContactSheet` : fichiers de la galerie, planche contact.
- `ExposureLock`, `ExposureMath` : exposition bloquée en mode manuel du capteur.
- `FrameEdit`, `CropMath`, `EditRender`, `CropEditView` : retouche d'une vue.
- `Skin`, `SkinDrawables`, `LevelView` : habillage noir et or, boutons immédiats, profils qui se remplissent par le bas, niveau à bulle.
- Polices (licence SIL OFL) dans `assets/fonts`, icônes Material Symbols (Google, licence Apache 2.0) dans `res/drawable/ic_*.xml`.
- `confidentialite.html` : politique de confidentialité à mettre en ligne pour Google Play (remplacer VOTRE_EMAIL).
