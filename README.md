# Négatif

Appli Android (pensée pour Pixel 9a) qui affiche la caméra en négatif : un négatif photo apparaît en positif, en direct.
Profils couleur en un geste, déclenchement manuel, minuté, automatique ou à la voix, exposition bloquée, recadrage automatique, retouche après coup, séries rangées dans des dossiers séparés.

Interface en icônes, en anglais par défaut, traduite en français, espagnol, allemand, japonais et chinois simplifié et traditionnel selon la langue du téléphone (`res/values`, `values-fr`, `values-es`, `values-de`, `values-ja`, `values-b+zh+Hans`, `values-b+zh+Hant`, générés par le même script). Commande vocale : « top » partout, « トップ » en japonais, « 拍照 » en chinois. Sur Android 13+, la langue peut aussi se choisir pour Négatif seule : Paramètres > Système > Langues > Langues des applications.

Écrans : Android 12 et plus, en portrait. Tout est en dp avec une zone d'aperçu qui prend la place restante, les profils défilent si la rangée dépasse, et l'appli évite la barre d'état, la barre de navigation et l'encoche. Sur tablette ou pliable ouvert (Android 16), la propriété `PROPERTY_COMPAT_ALLOW_RESTRICTED_RESIZABILITY` garde le portrait (valable tant que l'appli vise l'API 36).

## Installer ou mettre à jour

### Avec GitHub
1. Envoyer le contenu de ce dossier à la racine du dépôt (Add file > Upload files, glisser le contenu, Commit changes).
2. Onglet Actions : "Build APK" se lance tout seul. Télécharger l'artefact `Negatif-apk`.
3. Sur le Pixel : ouvrir le zip, appuyer sur `app-debug.apk`, Installer.

Vérifier la version : Réglages, tout en bas, « Négatif 1.0 · xxxxxx ». Les 6 caractères sont l'empreinte de `app/sources.sha256`, la liste des fichiers de la version ; le même code s'affiche sur la page du build GitHub. Si un fichier manque ou n'est pas à jour sur le dépôt, le build échoue et donne la liste des fichiers à renvoyer. Les anciens fichiers restés sur le dépôt sont retirés du build automatiquement.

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
- Ordre : `Normal`, `Inversé`, `C-41`, `ECN-2`, `N&B`, puis les profils custom, puis le bouton « Profil custom ».
- `Normal` (diapositive, objet) et `Inversé` (négatif brut) ne se modifient pas. Les deux sont disponibles en gratuit.
- `C-41` (couleur, masque orange), `ECN-2` (cinéma) et `N&B` : profils de départ, à affiner, modifiables aussi en gratuit. En gratuit, on ne peut pas les supprimer. « Réinitialiser » les ramène à leur réglage d'origine (la balance des blancs choisie reste). Ils restent des profils de départ même renommés (champ `origin` du profil).
- Toucher un profil modifiable déjà choisi (il porte un crayon) ouvre ses réglages. Appui long aussi.
  1. Pipette : le petit carré central sur le bord non exposé du film, puis appuyer.
  2. Cadrer une vue, `Auto` : cale les niveaux de chaque couleur.
  3. Exposition, contraste, saturation, rouge, vert, bleu. Toucher l'icône d'un curseur le remet à zéro.
  4. Inversion et balance des blancs en icônes.
- « Profil custom » crée un profil (Pro). En gratuit, il est grisé et explique ce que permettent les profils custom, avec l'offre Pro.

### Déclenchement
Le bouton à droite du déclencheur change de mode (appui long = réglages) : manuel, minuteur, stable (photo dès que le négatif ne bouge plus), voix.
Minuteur et stable : le déclencheur démarre et arrête (carré = en cours). Voix : le micro écoute dès que le mode est choisi, dire « top » prend la photo, le déclencheur aussi. Les boutons de volume prennent toujours une photo.

### Exposition
- Pro : Réglages > « Bloquer l'exposition » fige la luminosité actuelle (temps de pose et ISO) ; correction de -2 à +2 IL.
- Tant qu'elle est bloquée, une pastille « Expo bloquée » reste en haut à gauche de l'aperçu ; la toucher repasse en exposition automatique.
- Elle se bloque aussi : avec la pipette (la mesure du support n'est juste qu'à cette exposition), et pour une nouvelle série créée pendant qu'elle est bloquée (elle reprend l'exposition en cours). Chaque série garde son propre blocage.
- Photo prise avec l'exposition bloquée sur une image presque toute blanche ou toute noire au capteur (90 % des points) : un message le dit, une fois par blocage. Pas d'alerte en continu, car entre deux bandes la table lumineuse seule est blanche.
- Téléphone sans réglage manuel du capteur : l'exposition auto est figée 1,5 s après l'ouverture de la caméra, le temps qu'elle trouve la bonne valeur.

### Réglages
Section « Déclencheur » : une tuile par mode, la phrase qui dit ce qu'il fait et son réglage. Puis :
- recadrage auto et sa marge en mm sur le film (-1,5 à +3 mm) ;
- garder le négatif, son du déclencheur (imposé dans les pays qui l'exigent) ;
- après la ligne, la section Pro : qualité JPEG (80 à 100 ; 95 sans Pro), RAW (DNG), bloquer l'exposition et sa correction, niveau à bulle, puis l'achat. Sans Pro, tout ce bloc est grisé et un appui ouvre l'offre ;
- conseils de prise de vue (en anglais).

Ce qui est réservé à Pro est grisé (dans les réglages et le menu de la série). Toucher en dehors d'une fenêtre la ferme.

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
- Le niveau du support est cherché sur toute la plage de luminosité : ça marche même quand la table lumineuse occupe la moitié de l'image.
- Si un noir de l'image touche un bord, la largeur de la bande d'en face sert de référence (les deux séparations d'une vue ont la même largeur). À égalité, la vue la plus proche du centre l'emporte.
- L'aperçu analyse une image de 320 x 240 pour voir les bandes fines.
- Réglages : marge en mm sur le film, de -1,5 à +3 mm. L'échelle vient de la vue : 24 mm sur le petit côté (24x36), 56 mm pour les vues presque carrées (6x6, 6x7).

### Rotation
- La photo suit l'écran. Après chaque photo, une flèche apparaît 6 secondes : un appui tourne la photo de 90° et la rotation est retenue pour la suite de la série.

### Version gratuite et Pro
- Pro (achat unique Google Play) : minuteur, stable, voix, profils custom, planche contact, import, qualité JPEG, RAW (DNG), exposition bloquée et sa correction, niveau. Ce qui est Pro est grisé.
- Builds de test : Pro débloqué d'office ; Réglages > « Simuler la version gratuite ».
- Publication : voir le tuto « Négatif : build et publication Android ».

## Conseils
- Source de lumière blanche et homogène (IRC 95 ou plus), lumière parasite masquée.
- Film bien à plat dans un porte-négatif, poussière soufflée avant chaque bande.
- Téléphone parallèle au film. Bloquer l'exposition avant de lancer une pellicule.

## Publier sur Google Play

Version 1.0. Tout est dans `store/` :
- `fiche-google-play.md` : textes de la fiche en français, anglais, espagnol, allemand, japonais et chinois (limites vérifiées), réglages « Contenu de l'appli », produit Pro `negatif_pro`, captures à faire, étapes de publication ;
- `icone-512.png` et `banniere-1024x500-fr.png` / `-en.png`.

Le workflow « Build Play Store » (secrets `UPLOAD_KEYSTORE_BASE64` et `UPLOAD_PASSWORD`) donne deux artefacts : `Negatif-play` (le fichier `.aab` à envoyer dans la Play Console) et `Negatif-final-apk` (la même appli en APK, pour l'essayer sur le téléphone ; désinstaller d'abord l'APK de test, la signature est différente). Avant de publier `confidentialite.html` et `cgu.html` (conditions d'utilisation, obligatoires pour un vendeur), remplacer `VOTRE_EMAIL`, et `MEDIATEUR` dans `cgu.html`.

L'appli cible Android 16 (API 36), ce que Google Play exige des nouvelles applis depuis le 31 août 2026. En version publiée, Pro s'obtient seulement par l'achat ; le Pro d'office et « Simuler la version gratuite » n'existent que dans l'APK de test.

## Tests

- `app/src/test` : tests de logique, sans téléphone. Recadrage auto sur ta vraie capture (3 tailles, 6 variantes de lumière) et sur 18 bandes simulées ; exposition bloquée ; déclenchement stable ; noms des fichiers de série (copies « (1) » comprises) ; matrice de couleurs ; profils et séries (enregistrement, anciennes versions) ; cadre de la retouche ; planche contact (1 à 120 vues) ; mot « top » ; niveau à bulle.
- Sur GitHub, le job « tests » lance `./gradlew testDebugUnitTest lintDebug` à chaque envoi, à côté du build de l'APK (un test raté n'empêche pas l'APK). Rapports dans l'artefact `Negatif-tests`.
- Ce qui demande le téléphone (caméra, RAW, achat, micro, capteurs) se teste à la main.

## Technique
Kotlin, CameraX 1.5, Google Play Billing 9.2, AGP 9.5, compileSdk 36, minSdk 31.
- `ColorMath` : une seule matrice couleur, appliquée par le GPU à l'aperçu et à l'identique à la photo.
- `AutoCrop` (bandes de séparation et bords du film), `SharpDetector`, `VoiceTrigger` (langue de l'appli), `ProManager`.
- `Media`, `ContactSheet` : fichiers de la galerie, planche contact.
- `ExposureLock`, `ExposureMath` : exposition bloquée en mode manuel du capteur.
- `FrameEdit`, `CropMath`, `EditRender`, `CropEditView` : retouche d'une vue.
- `Skin`, `SkinDrawables`, `LevelView` : habillage noir et or, boutons immédiats, profils qui se remplissent par le bas, niveau à bulle.
- Polices (licence SIL OFL) dans `assets/fonts`, icônes Material Symbols (Google, licence Apache 2.0) dans `res/drawable/ic_*.xml`.
- Icône de l'appli : icône adaptative plein cadre (`mipmap-anydpi-v26/ic_launcher.xml`), que le téléphone découpe à sa forme (rond sur Pixel, carré arrondi sur Samsung). Avant-plan `mipmap-*/ic_launcher_fg.png` : la vue Série 3_008 en négatif, la photo révélée nette dans des coins de visée or, les bords du film en positif (liseré rouge en haut, perforations éclairées en bas). Version monochrome `drawable/ic_launcher_mono.xml` pour les icônes à thème. Pour Google Play : `store/icone-512.png`.
- `confidentialite.html` : politique de confidentialité à mettre en ligne pour Google Play (remplacer VOTRE_EMAIL).
