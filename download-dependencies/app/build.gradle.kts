@file:Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")

import org.gradle.api.artifacts.VersionCatalogsExtension
import java.lang.Boolean as B

plugins {
    id("artemis.android.application")
    id("artemis.android.application.compose")
}

android {
    namespace = "de.tum.informatics.www1.artemis.native_app.android.download_dependencies"

    defaultConfig {
        applicationId = "de.tum.informatics.www1.artemis.native_app.android.download_dependencies"
        versionCode = 1
        versionName = "1.0.0"
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        getByName("debug") {
            isMinifyEnabled = false
        }
    }
}

repositories {
    google()
    // Maven Central as mirrored by TUM AET, see settings.gradle.kts
    maven("https://reposilite.aet.cit.tum.de/releases")
    mavenCentral()
    maven("https://jitpack.io")
    // The diagram renderer is published as a GitHub release of ls1intum/Apollon
    exclusiveContent {
        forRepository {
            ivy("https://github.com/ls1intum/Apollon/releases/download") {
                patternLayout {
                    artifact("go-renderer-mobile-v[revision]/[artifact].[ext]")
                    ivy("go-renderer-mobile-v[revision]/ivy.xml")
                }
            }
        }
        filter { includeModule("de.tum.cit.ase", "apollon-renderer") }
    }
}

dependencies {
    if (!B.getBoolean("skip.deps")) {
        val catalog = project.extensions.getByType<VersionCatalogsExtension>().named("libs")
        catalog.libraryAliases.forEach { alias ->
            val library = catalog.findLibrary(alias).get()
            implementation(if (alias.endsWith(".bom")) platform(library) else library)
        }
    }
}
