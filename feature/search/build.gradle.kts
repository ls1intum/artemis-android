plugins {
    id("artemis.android.feature")
    id("artemis.android.library.compose")
}

android {
    namespace = "de.tum.informatics.www1.artemis.native_app.feature.search"
}

dependencies {
    implementation(project(":core:device"))

    testImplementation("io.ktor:ktor-client-mock:${libs.versions.ktor.get()}")
}
