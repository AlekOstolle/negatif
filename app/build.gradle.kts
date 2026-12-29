// Import explicite : dans ce script, « java » désigne l'extension Gradle, pas le paquet java.*
import java.security.MessageDigest

plugins {
    id("com.android.application")
}

// Liste des fichiers de l'appli et de leur empreinte (app/sources.sha256, livrée avec chaque version).
// Son empreinte courte (6 caractères) s'affiche en bas des réglages : si c'est la bonne, tout est là.
val sourceList: File = file("sources.sha256")
val sourceId: String = if (sourceList.exists()) {
    MessageDigest.getInstance("SHA-256").digest(sourceList.readBytes())
        .joinToString("") { "%02x".format(it) }.take(6)
} else {
    "local"
}

android {
    namespace = "fr.al.negatif"
    compileSdk = 36

    defaultConfig {
        applicationId = "fr.al.negatif"
        minSdk = 31
        targetSdk = 36
        // Chaque build GitHub a un numéro plus grand que le précédent (obligatoire pour Google Play).
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()?.let { 100 + it } ?: 22
        versionName = "1.0"
        buildConfigField("String", "SOURCE_ID", "\"$sourceId\"")
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        // Clé fixe incluse dans le projet : chaque build (GitHub ou Android Studio)
        // a la même signature, donc les mises à jour s'installent par-dessus sans tout perdre.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        // Clé d'envoi Google Play : fournie par le workflow de publication (secrets GitHub),
        // jamais rangée dans le dépôt.
        create("upload") {
            System.getenv("NEGATIF_UPLOAD_KEYSTORE")?.let { path ->
                storeFile = file(path)
                storePassword = System.getenv("NEGATIF_UPLOAD_PASSWORD")
                keyAlias = System.getenv("NEGATIF_UPLOAD_ALIAS") ?: "upload"
                keyPassword = System.getenv("NEGATIF_UPLOAD_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (System.getenv("NEGATIF_UPLOAD_KEYSTORE") != null) {
                signingConfigs.getByName("upload")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Tests de logique sur ordinateur (./gradlew testDebugUnitTest) : recadrage, exposition, profils...
    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    // Analyse Android Lint (./gradlew lintDebug) : rapport HTML toujours produit, le job de tests échoue s'il trouve une erreur.
    lint {
        abortOnError = true
        checkReleaseBuilds = false
    }
}

dependencies {
    val camerax = "1.5.3"
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.annotation:annotation-experimental:1.4.1")
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    // Achat unique de la version Pro
    implementation("com.android.billingclient:billing:9.2.1")

    // Tests (jamais inclus dans l'appli)
    testImplementation("junit:junit:4.13.2")
    // org.json réel : celui d'Android n'existe que sur le téléphone
    testImplementation("org.json:json:20240303")
}

// Avant chaque build : chaque fichier de sources.sha256 doit être présent et à jour.
// Sinon le build échoue et liste les fichiers à renvoyer sur GitHub.
val checkSources = tasks.register("checkSources") {
    description = "Vérifie que les fichiers envoyés sur GitHub sont ceux de la version."
    val appDir = layout.projectDirectory
    doLast {
        val list = appDir.file("sources.sha256").asFile
        if (!list.exists()) return@doLast
        val bad = mutableListOf<String>()
        for (line in list.readLines()) {
            if (line.isBlank()) continue
            val (hash, path) = line.trim().split(Regex("\\s+"), limit = 2)
            val f = appDir.file(path).asFile
            if (!f.exists()) {
                bad += "manquant : app/$path"
                continue
            }
            val actual = MessageDigest.getInstance("SHA-256").digest(f.readBytes())
                .joinToString("") { "%02x".format(it) }
            if (actual != hash) bad += "pas à jour : app/$path"
        }
        if (bad.isNotEmpty()) {
            throw GradleException("Fichiers à renvoyer sur GitHub :\n" + bad.joinToString("\n"))
        }
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(checkSources) }
