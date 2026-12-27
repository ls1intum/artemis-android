plugins {
    id("artemis.android.feature")
    id("artemis.android.library.compose")
    kotlin("plugin.serialization")
}

android {
    namespace = "de.tum.informatics.www1.artemis.native_app.feature.login"

    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    implementation(project(":core:ui"))
    implementation(project(":core:data"))
    implementation(project(":core:device"))
    implementation(project(":core:datastore"))
    implementation(project(":feature:push"))
    implementation(libs.browser)
    testImplementation(project(":feature:login-test"))
    testImplementation("io.ktor:ktor-client-mock:${libs.versions.ktor.get()}")
    testImplementation(libs.mockk.android)
    testImplementation(libs.mockk.agent)

    implementation(libs.androidx.dataStore.preferences)

    // Supporting passkeys
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
}
