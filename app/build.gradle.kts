plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.parcelize)
    alias(libs.plugins.oss.licenses)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.baselineprofile)
}

// The PM product name, the same one the Mac apps use, kept in a local file. Only the personal flavor
// reads it into its code, so published APKs never contain it. Without the file PM stays off.
val pmProduct =
    providers.fileContents(rootProject.layout.projectDirectory.file("PMProduct.local.txt"))
        .asText.orElse("").get().trim()
require(pmProduct.matches(Regex("[A-Za-z]*"))) { "Invalid PM product name" }
val pmNamespace = pmProduct.lowercase().ifEmpty { "pm" }

android {
    namespace = "com.tk.quicksearch"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.tk.quicksearch"
        minSdk = 24
        targetSdk = 37
        versionCode = 121
        versionName = "5.6"
        manifestPlaceholders["profileCaptureExported"] =
            providers.gradleProperty("profileCapture").orElse("false").get().toBoolean()

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("standard") {
            dimension = "distribution"
            isDefault = true
        }
        create("fdroid") {
            dimension = "distribution"
        }
        // The author's own phone: standard, plus the Noted and PM integrations in src/personal. Never publish it.
        create("personal") {
            dimension = "distribution"
            buildConfigField("String", "PM_NAMESPACE", "\"$pmNamespace\"")
            buildConfigField("boolean", "PM_INTEGRATION", pmProduct.isNotEmpty().toString())
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            isDebuggable = true
            isJniDebuggable = true
            isMinifyEnabled = false
            resValue("string", "app_name", "QS Debug")
        }
        release {
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    installation {
        installOptions.addAll(listOf("--user", "0"))
    }

    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }
    // Published flavors share no-op stand-ins for the integrations in src/personal.
    listOf("standard", "fdroid").forEach { sourceSets.getByName(it).kotlin.directories.add("src/public/java") }
    sourceSets.getByName("personal") {
        kotlin.directories.add("src/standard/java")
        res.srcDir("src/standard/res")
    }
    sourceSets.maybeCreate("personalRelease").baselineProfiles.srcDir("src/standardRelease/generated/baselineProfiles")
    // Room's exported schemas, for migration tests.
    sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas")
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    androidResources {
        localeFilters +=
            listOf(
                "en",
                "ar",
                "bn",
                "de",
                "el",
                "es",
                "fr",
                "hi",
                "id",
                "in",
                "it",
                "ja",
                "ko",
                "nl",
                "pl",
                "pt-rBR",
                "ru",
                "ta",
                "te",
                "th",
                "tr",
                "uk",
                "ur",
                "vi",
                "zh-rCN",
            )
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

baselineProfile {
    // Dependencies ship their own profiles. Keep our generated profile focused on Quick Search
    // so startup DEX layout is not inflated by captured framework and library implementation code.
    filter {
        include("com.tk.quicksearch.**")
    }
}

// AGP 9 removed the legacy variant API that renamed APK outputs in place. Keep the
// existing release artifact name as a compatibility copy for release automation.
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        if (variant.name == "standardRelease") {
            val apkDirectory = variant.artifacts.get(com.android.build.api.artifact.SingleArtifact.APK)
            val sourceApk = apkDirectory.map { it.file("app-standard-release.apk") }
            val compatibilityApk =
                layout.buildDirectory.file("outputs/apk/standard/release/app-release.apk")
            val copyStandardReleaseApk = tasks.register("copyStandardReleaseApk") {
                inputs.file(sourceApk).withPropertyName("sourceApk")
                outputs.file(compatibilityApk)

                doLast {
                    sourceApk.get().asFile.copyTo(compatibilityApk.get().asFile, overwrite = true)
                }
            }

            tasks.matching { it.name == "assembleStandardRelease" }.configureEach {
                finalizedBy(copyStandardReleaseApk)
            }
        }
    }
}

dependencies {
    baselineProfile(project(":benchmark"))

    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.biometric)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.graphics.shapes)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.material.color.utilities)
    implementation(libs.okhttp)
    "standardImplementation"(libs.play.review.ktx)
    "standardImplementation"(libs.play.app.update)
    "personalImplementation"(libs.play.review.ktx)
    "personalImplementation"(libs.play.app.update)
    implementation(libs.libphonenumber)
    implementation(libs.reorderable)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.room.runtime)
    implementation(libs.kotlin.parcelize.runtime)
    ksp(libs.androidx.room.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.org.json)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.junit)
}
