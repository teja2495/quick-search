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

// Keep Play's feature list, @help context and release notes in sync with the tools it ships. Release-note points
// ending in this label are left out of Play's current notes. PREVIOUS_RELEASE_NOTES.md ships unchanged, label included.
val nonPlayReleaseNoteLabel = "(Not available in Google Play version)"

abstract class PlayToolDocs : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val documents: ConfigurableFileCollection

    @get:Input
    abstract val nonPlayLabel: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val output = outputDirectory.get().asFile
        output.deleteRecursively()
        output.mkdirs()
        for (document in documents) {
            val lines = document.readText().lineSequence()
            output.resolve(document.name).writeText(
                lines.filterNot {
                    it.trimEnd().endsWith(nonPlayLabel.get()) ||
                        (document.name == "FEATURES.md" && it.contains("speed test", ignoreCase = true))
                }.joinToString("\n") { line ->
                        line.replace("; videos to MP4 or M4A", "")
                            .replace("PDF, video, audio file", "PDF, audio file")
                            .replace("document, video, or audio file", "document, or audio file")
                            .replace("Everything happens on your device, and it can continue in the background.",
                                "Keep Quick Search open while it processes the file on your device.")
                    },
            )
        }
    }
}

// PRIVACY_POLICY.md stays at the repo root, where its public link points; the app shows a copy of the same file.
abstract class BundledPrivacyPolicy : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val document: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun copy() {
        val source = document.get().asFile
        source.copyTo(outputDirectory.get().asFile.resolve(source.name), overwrite = true)
    }
}

androidComponents {
    onVariants { variant ->
        val policy = tasks.register<BundledPrivacyPolicy>("bundle${variant.name.replaceFirstChar { it.uppercase() }}PrivacyPolicy") {
            document.set(rootProject.layout.projectDirectory.file("PRIVACY_POLICY.md"))
        }
        variant.sources.assets?.addGeneratedSourceDirectory(policy, BundledPrivacyPolicy::outputDirectory)
    }
    onVariants(selector().withFlavor("distribution" to "googlePlay")) { variant ->
        val docs = tasks.register<PlayToolDocs>("generate${variant.name.replaceFirstChar { it.uppercase() }}ToolDocs") {
            documents.from(fileTree("src/main/assets") { include("FEATURES.md", "RELEASE_NOTES.md") })
            nonPlayLabel.set(nonPlayReleaseNoteLabel)
        }
        variant.sources.assets?.addGeneratedSourceDirectory(docs, PlayToolDocs::outputDirectory)
    }
}

android {
    namespace = "com.tk.quicksearch"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.tk.quicksearch"
        minSdk = 24
        targetSdk = 37
        versionCode = 126
        versionName = "5.8"
        // Ringing reminders take over a locked or idle screen with ReminderAlertActivity. Google Play
        // limits the full-screen intent permission to alarm and calling apps, so that build turns it off.
        buildConfigField("boolean", "REMINDER_FULL_SCREEN_ALERT", "true")
        // Tapping an APK result starts the system installer. Google Play restricts the install packages
        // permission, so that build opens the APK's folder instead.
        buildConfigField("boolean", "APK_INSTALL", "true")
        // Weather and AI questions can use the current location, and sites in the In-App Browser can ask for it. The Google
        // Play build leaves out the location permission, so it turns this off.
        buildConfigField("boolean", "DEVICE_LOCATION", "true")
        buildConfigField("boolean", "INTERNET_SPEED_TEST", "true")
        buildConfigField("boolean", "VIDEO_SIZE_REDUCTION", "true")
        buildConfigField("boolean", "BACKGROUND_FILE_CONVERSION", "true")
        // Sends typed text to Google, so the Play build waits for the user to turn it on.
        buildConfigField("boolean", "WEB_SUGGESTIONS_ON_BY_DEFAULT", "true")
        // Lets custom AI providers use http://, such as a server on the local network. Play requires encryption.
        buildConfigField("boolean", "HTTP_AI_PROVIDERS", "true")
        // Voice typing can use TinyASR, whose prebuilt library is in src/standard/jniLibs (see native/tinyasr).
        // F-Droid accepts no prebuilt binaries, so that build has the system recognizer only.
        buildConfigField("boolean", "TINY_ASR", "true")
        manifestPlaceholders["profileCaptureExported"] =
            providers.gradleProperty("profileCapture").orElse("false").get().toBoolean()

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    flavorDimensions += "distribution"
    productFlavors {
        // Google Play and GitHub releases are nearly the same app. Code they share with personal, such as
        // Google Sans, lives in src/standard; put code for one of them only in src/googlePlay or src/github.
        // Play in-app updates are in src/googlePlay and GitHub release updates in src/github; the Play
        // review prompt is Google Play only (src/playReview).
        create("googlePlay") {
            dimension = "distribution"
            isDefault = true
            // Ringing reminders are a notification and ringtone only; src/googlePlay drops the permission.
            buildConfigField("boolean", "REMINDER_FULL_SCREEN_ALERT", "false")
            // APK results open their folder; src/googlePlay drops the install permission.
            buildConfigField("boolean", "APK_INSTALL", "false")
            // No current location for weather, AI questions, or sites; src/googlePlay drops the location permissions.
            buildConfigField("boolean", "DEVICE_LOCATION", "false")
            buildConfigField("boolean", "INTERNET_SPEED_TEST", "false")
            buildConfigField("boolean", "VIDEO_SIZE_REDUCTION", "false")
            buildConfigField("boolean", "BACKGROUND_FILE_CONVERSION", "false")
            buildConfigField("boolean", "WEB_SUGGESTIONS_ON_BY_DEFAULT", "false")
            buildConfigField("boolean", "HTTP_AI_PROVIDERS", "false")
        }
        create("github") {
            dimension = "distribution"
        }
        create("fdroid") {
            dimension = "distribution"
            buildConfigField("boolean", "TINY_ASR", "false")
        }
        // The author's own phone: the GitHub build, plus the Noted and PM integrations in src/personal.
        // Never publish it.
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
    listOf("googlePlay", "github", "fdroid").forEach { sourceSets.getByName(it).kotlin.directories.add("src/public/java") }
    // Every flavor except F-Droid shares src/standard, and the baseline profile generated for googlePlayRelease
    // (see BaselineProfileGenerator).
    listOf("googlePlay", "github", "personal").forEach { flavor ->
        sourceSets.getByName(flavor) {
            kotlin.directories.add("src/standard/java")
            res.srcDir("src/standard/res")
            assets.srcDir("src/standard/assets")
            jniLibs.srcDir("src/standard/jniLibs")
        }
    }
    // Google Play updates through Play and GitHub through its releases; F-Droid and personal share a no-op.
    listOf("fdroid", "personal").forEach { sourceSets.getByName(it).kotlin.directories.add("src/noInAppUpdates/java") }
    // Only Google Play asks for a Play review; the others share a no-op.
    sourceSets.getByName("googlePlay").kotlin.directories.add("src/playReview/java")
    listOf("github", "fdroid", "personal").forEach { sourceSets.getByName(it).kotlin.directories.add("src/noReview/java") }
    listOf("githubRelease", "personalRelease").forEach {
        sourceSets.maybeCreate(it).baselineProfiles.srcDir("src/googlePlayRelease/generated/baselineProfiles")
    }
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
    "googlePlayImplementation"(libs.play.review.ktx)
    "googlePlayImplementation"(libs.play.app.update)
    implementation(libs.libphonenumber)
    implementation(libs.reorderable)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.media3.transformer)
    implementation(libs.androidx.heifwriter)
    implementation(libs.androidx.room.runtime)
    implementation(libs.kotlin.parcelize.runtime)
    ksp(libs.androidx.room.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.org.json)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.junit)
}
