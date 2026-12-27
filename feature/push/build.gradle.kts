plugins {
    id("artemis.android.feature")
    id("artemis.android.library.compose")
    id("kotlin-parcelize")
    kotlin("plugin.serialization")
    id("artemis.android.room")
}

android {
    namespace = "de.tum.informatics.www1.artemis.native_app.feature.push"

    defaultConfig {
        // The instrumented tests of the library run in its own test package, never in the app.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:data"))
    implementation(project(":core:datastore"))
    implementation(project(":core:device"))
    implementation(project(":core:ui"))
    implementation(project(":feature:metis"))

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.playServices)
    implementation(libs.kotlinx.coroutines.guava)
    implementation(libs.accompanist.permissions)

    implementation(platform(libs.google.firebase.bom))
    implementation(libs.google.firebase.messaging)
    implementation(libs.koin.android.compat)
    implementation(libs.koin.androidx.workmanager)

    implementation(libs.androidx.work.runtime.ktx)

    implementation(libs.androidx.dataStore.core)
    implementation(libs.androidx.dataStore.preferences)
    implementation(libs.auth0.java.jwt)

    testImplementation(project(":feature:login"))
    testImplementation(project(":feature:login-test"))

    testImplementation(libs.mockk.android)
    testImplementation(libs.mockk.agent)
    testImplementation("io.ktor:ktor-client-mock:${libs.versions.ktor.get()}")
    testImplementation(libs.okhttp.mockwebserver)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)

    // Room needs to process the in-memory database that the unit tests define.
    add("kspTest", libs.androidx.room.compiler)
}