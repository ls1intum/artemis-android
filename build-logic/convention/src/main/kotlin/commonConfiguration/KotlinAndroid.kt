@file:Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")

import com.android.build.api.dsl.CommonExtension
import com.android.build.api.dsl.ProductFlavor
import com.android.build.api.variant.AndroidComponentsExtension
import org.gradle.api.JavaVersion
import org.gradle.api.NamedDomainObjectContainer
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmCompilerOptions
import util.libs
import java.lang.Boolean
import kotlin.String
import kotlin.Suppress
import kotlin.Unit
import kotlin.apply

//Adapted from: https://github.com/android/nowinandroid/blob/bbc5460b624d67b64b5b5118f8a0e1763427e7e4/build-logic/convention/src/main/kotlin/com/google/samples/apps/nowinandroid/KotlinAndroid.kt

object ProductFlavors {
    object Dimensions {
        object InstanceSelection {
            const val Key = "instance-selection"

            object Flavors {
                const val FreeInstanceSelection = "unrestricted"

                const val Tum = "tum"
            }
        }

        object ReleaseType {
            const val Key = "release-type"

            object Flavors {
                const val Beta = "beta"

                const val Production = "production"
            }
        }
    }

    object BuildConfigFields {
        const val HasInstanceRestriction = "hasInstanceRestriction"

        const val DefaultServerUrl = "defaultServerUrl"

        const val IsBeta = "isBeta"
    }
}

/**
 * Configure base Kotlin with Android options
 */
internal fun Project.configureKotlinAndroid(
    commonExtension: CommonExtension,
) {
    commonExtension.apply {
        val compileSdkMajor = libs.findVersion("compileSdk").get().toString().toInt()
        val compileSdkMinor = libs.findVersion("compileSdkMinor").get().toString().toInt()
        compileSdk {
            version = release(compileSdkMajor) {
                minorApiLevel = compileSdkMinor
            }
        }
        buildToolsVersion = libs.findVersion("buildToolsVersion").get().toString()

        defaultConfig.minSdk = libs.findVersion("minSdk").get().toString().toInt()

        compileOptions.apply {
            sourceCompatibility = JavaVersion.VERSION_25
            targetCompatibility = JavaVersion.VERSION_25
            isCoreLibraryDesugaringEnabled = true
        }

        testOptions.unitTests.isIncludeAndroidResources = true

        // The product flavors below declare BuildConfig fields, so the feature has to be on. It used
        // to be switched on by "android.defaults.buildfeatures.buildconfig" in gradle.properties,
        // which is deprecated and gone in AGP 9.
        buildFeatures.buildConfig = true

        // As of now, we can skip the linter on release builds.
        lint.apply {
            checkReleaseBuilds = false
            checkTestSources = false
        }

    }

    // Qualified against the project: AGP 9 makes CommonExtension itself ExtensionAware, so an
    // unqualified "extensions" inside the block above now resolves to the Android extension's own
    // (empty) container rather than the project's.
    this.extensions.getByType(AndroidComponentsExtension::class).apply {
        if (Boolean.getBoolean("skip.debugVariants")) {
            beforeVariants(selector().withBuildType("debug")) { variantBuilder ->
                variantBuilder.enable = false
            }
        }
    }

    kotlinCompilerOptions {
        freeCompilerArgs.addAll(
            "-opt-in=kotlin.RequiresOptIn",
            // Enable experimental coroutines APIs, including Flow
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
            "-opt-in=kotlinx.coroutines.FlowPreview"
        )

        jvmTarget.set(JvmTarget.JVM_25)
    }

    dependencies {
        add("coreLibraryDesugaring", libs.findLibrary("android.desugarJdkLibs").get())
    }

    configureReleaseTypeFlavors(commonExtension)
}

internal fun Project.configureReleaseTypeFlavors(
    commonExtension: CommonExtension,
) {
    commonExtension.apply {
        flavorDimensions += ProductFlavors.Dimensions.ReleaseType.Key

        productFlavors.apply {
            createFlavor(
                ProductFlavors.Dimensions.ReleaseType.Key,
                ProductFlavors.Dimensions.ReleaseType.Flavors.Beta
            ) {
                buildConfigField("boolean", ProductFlavors.BuildConfigFields.IsBeta, "true")
            }

            createFlavor(
                ProductFlavors.Dimensions.ReleaseType.Key,
                ProductFlavors.Dimensions.ReleaseType.Flavors.Production
            ) {
                buildConfigField("boolean", ProductFlavors.BuildConfigFields.IsBeta, "false")
            }
        }
    }
}

private const val TUM_ARTEMIS_SERVER_URL = "https://artemis.tum.de/"        // The "/" at the end is important, as it is used in the URL building process

internal fun Project.configureInstanceSelectionFlavors(
    commonExtension: CommonExtension,
) {
    commonExtension.apply {
        flavorDimensions += ProductFlavors.Dimensions.InstanceSelection.Key

        productFlavors.apply {
            createFlavor(
                ProductFlavors.Dimensions.InstanceSelection.Key,
                ProductFlavors.Dimensions.InstanceSelection.Flavors.FreeInstanceSelection
            ) {
                buildConfigField(
                    "boolean",
                    ProductFlavors.BuildConfigFields.HasInstanceRestriction,
                    "false"
                )
                buildConfigField(
                    "String",
                    ProductFlavors.BuildConfigFields.DefaultServerUrl,
                    "\"$TUM_ARTEMIS_SERVER_URL\""
                )
            }

            createFlavor(
                ProductFlavors.Dimensions.InstanceSelection.Key,
                ProductFlavors.Dimensions.InstanceSelection.Flavors.Tum
            ) {
                buildConfigField(
                    "boolean",
                    ProductFlavors.BuildConfigFields.HasInstanceRestriction,
                    "true"
                )
                buildConfigField(
                    "String",
                    ProductFlavors.BuildConfigFields.DefaultServerUrl,
                    "\"$TUM_ARTEMIS_SERVER_URL\""
                )
            }
        }
    }
}

private fun NamedDomainObjectContainer<out ProductFlavor>.createFlavor(
    dimensionKey: String,
    name: String,
    configure: ProductFlavor.() -> Unit
) {
    if (!Boolean.getBoolean("skip.flavor.$name")) {
        create(name) {
            dimension = dimensionKey

            configure()
        }
    }
}

/**
 * Configures the Kotlin compiler of this project.
 *
 * Kotlin 2.2 turned the "kotlinOptions" block on the Android extension into an error, so the options
 * are set on the Kotlin extension itself instead.
 */
fun Project.kotlinCompilerOptions(block: KotlinJvmCompilerOptions.() -> Unit) {
    extensions.configure<KotlinAndroidProjectExtension> {
        compilerOptions(block)
    }
}
