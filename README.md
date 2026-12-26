# Négatif

Appli Android (pensée pour Pixel 9a) qui affiche la caméra en négatif : un négatif photo apparaît en positif, en direct.
Profils couleur en un clic, déclenchement manuel, minuté, automatique ou à la voix, exposition bloquée, recadrage automatique, retouche après coup, séries rangées dans des dossiers séparés.

## Installer ou mettre à jour

### Avec GitHub
1. Envoyer le contenu de ce dossier dans le dépôt (pour une mise à jour : ouvrir le dossier `Negatif` du dépôt, Add file > Upload files, glisser le contenu, Commit).
2. Onglet Actions : "Build APK" se lance tout seul. Télécharger l'artefact `Negatif-apk`.
3. Sur le Pixel : ouvrir le zip, appuyer sur `app-debug.apk`, Installer.

Depuis la version 1.1, la clé de signature est incluse (`app/debug.keystore`) : les mises à jour s'installent par-dessus et gardent profils et séries.
En passant de la 1.0 à la 1.1, il faut désinstaller la 1.0 une fois avant d'installer.

### Avec Android Studio
Open > ce dossier, brancher le Pixel (débogage USB activé), Run ▶.

## Utilisation

### Profils (en bas)
- Un appui = profil actif. `Normal`, `Inversé`, puis tes profils perso (3 en version gratuite, illimités en Pro). `+` en crée un nouveau.
- Appui long sur un profil perso pour le régler (appui long sur un profil fixe = en faire une copie perso) :
  1. `Pipette support` : le petit carré central sur le bord non exposé du film, puis appuyer.
  2. Cadrer une vue, `Auto` : cale les niveaux de chaque couleur (enlève la dominante orange).
  3. Affiner Exposition, Contraste, Saturation, Rouge, Vert, Bleu. Toucher le nom d'un curseur le remet à zéro.
  4. `Balance des blancs` fixe pour des couleurs identiques d'une vue à l'autre.

### Déclenchement
Le bouton à droite du déclencheur change de mode en un appui (appui long = Réglages) :
- `Manuel` : le déclencheur prend la photo.
- `Minuteur` : une photo toutes les X secondes.
- `Auto net` : après chaque photo, l'appli attend que l'image change (vue suivante), qu'elle reste immobile, fait la mise au point et déclenche.
- `Voix` : une photo à chaque « top ».

En mode automatique, le déclencheur démarre et arrête (carré rouge = en cours). Les boutons de volume prennent toujours une photo à la main.

### Version gratuite et Pro
- Gratuit : tout, sauf ce qui suit (exposition bloquée, retouche et retraitement de série compris).
- Pro (achat unique Google Play) : déclenchements `Minuteur`, `Auto net` et `Voix`, profils perso illimités, planche contact, couleurs calées sur la pellicule, import de négatifs. Les fonctions Pro portent un cadenas 🔒.
- Builds de test (APK de GitHub, Android Studio en debug) : Pro débloqué d'office. Réglages > « Simuler la version gratuite » pour voir l'appli comme un utilisateur gratuit.
- Pour publier : voir le tuto « Négatif : build et publication Android » (workflow `release.yml`, clé d'envoi dans les secrets GitHub, produit intégré `negatif_pro`).

### Direction artistique (à l'essai)
Réglages > Direction artistique, l'écran se redessine aussitôt :
- `Actuelle` : aucun changement.
- `Reichenbach` : noir et or (#E1A25B), Castoro pour les titres et les profils, Inter pour le reste, boutons carrés qui se remplissent par le bas, bague d'objectif sous les profils (on la tourne du doigt pour changer de profil), déclencheur en bague moletée, titres qui font leur mise au point.
- `Portfolio` : fond brun-noir, bande de cellules séparées par des filets, JetBrains Mono en capitales, titres en Plus Jakarta Sans gras puis Instrument Serif italique, pavés rouges pour ce qui est actif.
- `Juice` : simple et franc, gros boutons à tranche qui s'enfoncent, rebonds, vibrations, petits sons, miniature qui vole jusqu'à la vignette.
Polices embarquées dans `assets/fonts` (licence SIL OFL, voir `LICENSES.txt`), sons dans `assets/sounds`.

### Exposition
- Bouton `Expo auto` / `Expo fixe` en haut : un appui bloque la luminosité actuelle (temps de pose et ISO), un autre la rend automatique. Appui long = Réglages.
- Bloquée, l'exposition ne bouge plus d'une vue à l'autre : le support du film garde la même valeur et les couleurs restent identiques sur toute la pellicule.
- Elle se bloque toute seule quand on mesure le support à la pipette. Chaque série garde la sienne (une nouvelle série reprend celle en cours). La pochette reste en automatique.
- Réglages > Exposition : correction de -2 à +2 IL, appliquée à la prise de vue elle-même.

### Réglages
- Mode de déclenchement, intervalle, temps d'immobilité.
- Enregistrer le négatif + le positif, ou le positif seul. Le négatif est gardé en entier (sans recadrage) : c'est lui qui permet de refaire cadrage, redressement et couleurs.
- Recadrage automatique sur la vue, avec une marge réglable. Le cadre en pointillés sur l'aperçu montre le recadrage prévu.
- Exposition (voir plus haut) et quelques conseils de prise de vue (en anglais).

### Séries
- Touche la barre du haut : créer une série (nom + pochette ou non), passer d'une série à l'autre, refaire la pochette.
- Chaque série a son dossier : `Images/Negatif/<nom de la série>/`, avec `<nom>_pochette.jpg`, `<nom>_001.jpg`, `<nom>_001_negatif.jpg`...
- La pochette est photographiée normalement (sans inversion ni recadrage).
- Chaque série retient son profil, sa rotation et son miroir.
- Menu Séries : revoir les vues, retraiter toute la série avec le profil choisi, partager la série (menu de partage Android : Drive, Photos, mail...), pochette, miroir.
- Revoir les vues : toucher une vue ouvre la retouche plein écran (appui long : voir, pivoter, refaire la vue sans casser la numérotation).
- Pro : planche contact (`<nom>_planche.jpg`), couleurs calées sur toute la pellicule (et retraitement des vues déjà prises à partir de leurs négatifs), import de négatifs déjà photographiés.
- Sans série, les photos vont directement dans `Images/Negatif`.

### Retouche après coup
- Cadre : faire glisser les coins, les bords ou le centre. `Auto` relance la détection de la vue, `Entier` garde tout, `Rétablir` annule les changements de la vue.
- `Redresser` : de -10° à +10°, avec une grille pendant le réglage.
- Profil : choisir un autre profil pour cette vue (aperçu immédiat).
- `↻ 90°`, `Voir`, `Refaire la vue`. `‹ Préc.` / `Suiv. ›` passent d'une vue à l'autre.
- Les flèches, `Terminé` et le bouton retour enregistrent ; le rendu se fait en fond, on peut enchaîner les vues sans attendre.
- Avec le négatif enregistré, tout est refait à partir de lui (sans perte d'une retouche à l'autre). Sans négatif, seuls le cadrage et le redressement du positif sont possibles.

### Rotation
- La photo suit l'écran (le capteur d'orientation n'est plus utilisé : à plat au-dessus d'une table lumineuse, il se trompait).
- Après chaque photo, une flèche ↻ apparaît 6 secondes en bas à droite : un appui tourne la photo de 90° et réécrit le fichier. La rotation est retenue pour les vues suivantes de la série.

### Aperçu
Toucher = mise au point (et mesure de lumière si l'exposition est automatique) verrouillées à cet endroit, appui long = retour en mise au point auto, pincer = zoom. La miniature ouvre la dernière photo.

## Conseils
- Source de lumière blanche et homogène derrière le négatif (bon rendu des couleurs, IRC 95 ou plus), lumière parasite masquée autour.
- Film bien à plat dans un porte-négatif, poussière soufflée avant chaque bande.
- Téléphone parallèle au film. Bloquer l'exposition avant de lancer une pellicule.
- Le recadrage automatique est droit : garder la bande alignée avec l'écran, ou redresser ensuite dans la retouche.

## Technique
Kotlin, CameraX 1.5, Google Play Billing 9.2, AGP 9.5, compileSdk 36, minSdk 31.
- `ColorMath` : une seule matrice couleur (inversion normalisée par le support, niveaux, balance, exposition, contraste, saturation), appliquée par le GPU à l'aperçu et à l'identique à la photo.
- `AutoCrop` : détection de la vue sur la luminance du négatif (source lumineuse, support, image).
- `SharpDetector` : changement, immobilité et contraste sur une image 160x120 analysée en continu.
- `VoiceTrigger` : reconnaissance vocale continue (sur l'appareil si le français est installé).
- `ProManager` : achat unique de la version Pro (Google Play Billing).
- `Media`, `ContactSheet`, `RollLevels` : fichiers de la galerie, planche contact, couleurs de pellicule.
- `ExposureLock`, `ExposureMath` : exposition bloquée en mode manuel du capteur (temps de pose + ISO), correction en tiers d'IL ; repli sur le blocage simple de la caméra si le capteur n'a pas de mode manuel.
- `FrameEdit`, `CropMath`, `EditRender`, `CropEditView` : retouche d'une vue (cadre, redressement, profil) mémorisée par série et rendue depuis le négatif entier.
- `Skin`, `SkinDrawables`, `LensRingView` : directions artistiques (couleurs, polices, boutons dessinés, retours visuels, sonores et vibrations).
- `confidentialite.html` : politique de confidentialité à mettre en ligne pour Google Play (remplacer VOTRE_EMAIL).
