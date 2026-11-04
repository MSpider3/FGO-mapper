import javax.inject.Inject

plugins {
    alias(libs.plugins.android.application)
    id("kotlin-parcelize")
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.ksp)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

/*
 * OpenCV is pinned to 4.11.0 because every later release bundles a KleidiCV that runs
 * SVE instructions, and BlueStacks Air on macOS advertises SVE2 in HWCAP2 without
 * implementing SVE, so those builds die with SIGILL. Do not bump `opencv_version`
 * until that is fixed upstream.
 *
 * The 4.11.0 AAR ships a 4 KB aligned libc++_shared.so, which Play's 16 KB page size
 * requirement rejects, so the 16 KB aligned copy from a current OpenCV release is
 * packaged in its place. libc++_shared.so only ever gains symbols, so the newer one
 * still satisfies the older libopencv_java4.so.
 */
val alignedLibCxx = configurations.create("alignedLibCxx") {
    isTransitive = false
}

abstract class ExtractAlignedLibCxx : DefaultTask() {
    @get:InputFiles
    abstract val aar: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val archives: ArchiveOperations

    @get:Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun extract() {
        files.sync {
            from(archives.zipTree(aar.singleFile)) {
                include("jni/*/libc++_shared.so")
                // jniLibs source dirs are laid out as <abi>/<lib>, the AAR as jni/<abi>/<lib>.
                eachFile { path = path.removePrefix("jni/") }
            }
            includeEmptyDirs = false
            into(outputDir)
        }

        /*
         * On an empty extraction the packaging step falls back to OpenCV's own 4 KB aligned
         * copy and the build still succeeds, so Play would be the first thing to complain.
         */
        if (!outputDir.get().file("arm64-v8a/libc++_shared.so").asFile.exists()) {
            throw GradleException(
                "No arm64-v8a/libc++_shared.so in ${aar.singleFile.name} — its layout changed.",
            )
        }
    }
}

val extractAlignedLibCxx = tasks.register<ExtractAlignedLibCxx>("extractAlignedLibCxx") {
    description = "Extracts the 16 KB aligned libc++_shared.so packaged in place of OpenCV's."
    aar.from(alignedLibCxx)
    outputDir.set(layout.buildDirectory.dir("alignedLibCxx"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.jniLibs?.addGeneratedSourceDirectory(
            extractAlignedLibCxx,
            ExtractAlignedLibCxx::outputDir,
        )
    }
}

android {
    compileSdk = 37

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        generateLocaleConfig = true
    }

    defaultConfig {
        // fgomapper: own app id so it installs next to FGA; Kotlin packages stay FGA's (ADR-006)
        applicationId = "io.github.fgomapper"
        minSdk = 24
        targetSdk = 36
        versionCode = System.getenv("FGA_VERSION_CODE")?.toInt() ?: 1
        versionName = System.getenv("FGA_VERSION_NAME") ?: System.getenv("FGA_VERSION_CODE") ?: "0.1.0"

        // fgomapper: instrumented tests (ScreenClassifierTest) run on Waydroid, ADR-009
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // fgomapper: Waydroid (x86_64) and phones (arm64) only; drops the 32-bit OpenCV libs
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    signingConfigs {
        getByName("debug") {
            storeFile = file("fgadebug.keystore")
            storePassword = "123abc"
            keyAlias = "fgadebug"
            keyPassword = "123abc"
        }
        create("release") {
            storeFile = file("fgautomata.keystore")
            storePassword = System.getenv("KEYSTORE_PASS")
            keyAlias = "fgautomata"
            keyPassword = System.getenv("KEYSTORE_PASS")
        }
    }

    buildTypes {
        getByName("debug") {
            isDebuggable = true
            applicationIdSuffix = ".debug"
            signingConfig = signingConfigs.getByName("debug")
        }
        getByName("release") {
            isMinifyEnabled = true
            // TODO test app extensively before enabling
            // isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
        create("ci") {
            initWith(getByName("release"))
            applicationIdSuffix = ".debug"
            signingConfig = signingConfigs.getByName("debug")

            ndk {
                //noinspection ChromeOsAbiSupport
                abiFilters.add("armeabi-v7a")
                abiFilters.add("arm64-v8a")
            }
        }
    }
    lint {
        abortOnError = false
        disable += "MissingTranslation"
    }
    // fgomapper: instrumented tests run against the debug build installed on Waydroid
    testBuildType = "debug"

    // fgomapper: ScreenClassifierTest's reference screenshots, see copyClassifierImages below
    sourceSets.getByName("androidTest").assets.srcDir(layout.buildDirectory.dir("classifierImages").get().asFile)

    packaging {
        jniLibs {
            // Project-local jniLibs are merged ahead of any dependency's, so ours wins.
            pickFirsts += "**/libc++_shared.so"
        }
    }

    namespace = "io.github.fate_grand_automata"
}

kotlin {
    compilerOptions {
        optIn.add("androidx.compose.material3.ExperimentalMaterial3Api")
        optIn.add("androidx.compose.foundation.ExperimentalFoundationApi")
        optIn.add("androidx.compose.animation.ExperimentalAnimationApi")
        optIn.add("androidx.compose.ui.ExperimentalComposeUiApi")
        optIn.add("androidx.compose.foundation.layout.ExperimentalLayoutApi")
        optIn.add("androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi")
    }
}

dependencies {
    implementation(project(":libautomata"))
    implementation(project(":scripts"))
    implementation(project(":prefs"))
    // fgomapper: mapper logic lives in a pure JVM module (ADR-006)
    implementation(project(":mapper"))


    implementation(libs.kotlin.stdlib)

    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)

    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.documentfile)

    implementation(libs.opencv)
    alignedLibCxx("${libs.opencv.aligned.libcxx.get()}@aar")

    implementation(libs.lifecycle.viewmodel.ktx)
    implementation(libs.lifecycle.viewmodel.savedstate)
    implementation(libs.lifecycle.viewmodel.compose)


    implementation(libs.kotlinx.serialization.json)

    implementation(libs.dagger.hilt.android)
    ksp(libs.dagger.hilt.compiler)

    implementation(libs.timber)

    val composeBom = platform(libs.compose.bom)
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material3.window.size)
    implementation(libs.compose.material.icons.core)
    implementation(libs.compose.material.icons.extended)

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)



    implementation(libs.accompanist.permissions)

    implementation(libs.google.android.play.update.ktx)
    // fgomapper: tesseract4android, coil, reorderable and constraintlayout removed with the farming UI

    testImplementation(platform(libs.junit.bom)) {
        because("kotlin-test comes with conflicting junit versions")
    }
    testImplementation(libs.kotlin.test.junit5)
    testImplementation(libs.willowtreeapps.assertk)

    // fgomapper: ADR-009
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}

// fgomapper: packages only the reference screenshots ScreenClassifierTest needs (the whole
// docs/reference-images folder is ~135 MB), regrouped as screens/<server>/<expected classifier id>/;
// the test classifies each with that server's templates. Screens missing here are known gaps,
// listed in docs/screen-detection.md §6.
val classifierImages = mapOf(
    "En" to mapOf(
        "cards" to listOf("cards/01.png", "cards/03.png", "cards/05.png", "battle/battle-card-selection.png"),
        "servant_target" to listOf("servant_target/01.png", "battle/battle-skill-target.png"),
        "skill_confirm" to listOf("skill_confirm/01.png"),
        "battle" to listOf(
            "battle/01.png", "battle/03.png", "battle/06.png", "battle/battle-screen.png",
            "battle/battle-master-skills.png", "battle_master/01.png", "battle_menu/01.png",
        ),
        "support" to listOf("support/01.png", "support/02.png", "support/03.png", "support/support-screen.png"),
        "party" to listOf("party_setup/01.png", "party_setup/02-wide.png", "party_confirm/01.png", "party_confirm/02-wide.png"),
        "story" to listOf("story/01.png", "story_log/01.png", "dialog_skip/01.png"),
        "result" to listOf(
            "result/01.png", "battle-result/battle-result-bond.png", "result_drops/01.png", "battle-result/battle-result-drops.png",
        ),
        "quest_menu" to listOf("quest/quest-list.png", "quest_list/01.png", "quest_list/02-wide.png", "quest_list/03-wide.png"),
        "menu_bar" to listOf("main_menu/01.png", "main_menu/02-wide.png"),
        "menu_list" to listOf("formation_menu/02-wide.png", "enhance_menu/02-wide.png"),
        "support_setup" to listOf("support_setup/01-wide.png"),
        "game_options" to listOf("game_options/01.png", "game_options/02-wide.png"),
        "other" to listOf(
            "title/01.png", "loading_tips/01.png", "np_animation/01.png", "map/01.png",
            "summon/01.png", "terminal/01.png", "dialog_login_bonus/01.png", "name_entry/01.png",
            // Tutorial screens: the dimmed overlay hides the Formation / Enhancement titles.
            "my_room/01.png", "enhance_menu/01.png", "formation_menu/01.png",
            // A3, 20:9 phone
            "present_box/01-wide.png", "servant_list/01-wide.png", "event_map/01-wide.png",
            "shop/01-wide.png", "terminal/02-wide.png",
        ),
    ),
    "Jp" to mapOf(
        "cards" to listOf("cards/01.png", "cards/02.png", "cards/03.png", "cards/04.png"),
        "servant_target" to listOf("servant_target/01.png", "servant_target/02.png", "servant_target/03.png"),
        "skill_confirm" to listOf("skill_confirm/01.png", "skill_confirm/02.png"),
        "battle" to listOf(
            "battle/01.png", "battle/02.png", "battle/03.png", "battle/04.png",
            "battle_master/01.png", "battle_menu/01.png",
        ),
        "support" to listOf(
            "support/03.png", "support/04.png", "support/05.png",
            "support/support-grand-bond-ce-16x9.png", "support/support-grand-bond-ce-wide.png",
        ),
        "party" to listOf(
            "party_setup/01.png", "party_setup/02.png", "party_setup/03-wide.png",
            "party_confirm/01.png", "party_confirm/02.png", "party_confirm/03-wide.png",
        ),
        "story" to listOf("story/01.png", "dialog_skip/01.png"),
        "result" to listOf("result/01.png", "result_drops/01.png"),
        "quest_menu" to listOf("quest_list/01.png", "quest_list/02.png", "quest_list/03.png", "quest_list/04-wide.png", "quest_list/05-wide.png"),
        "menu_bar" to listOf("main_menu/01.png", "main_menu/02.png", "main_menu/03-wide.png"),
        "menu_list" to listOf("enhance_menu/02-wide.png", "formation_menu/02-wide.png"),
        "support_setup" to listOf("support_setup/01-wide.png"),
        "game_options" to listOf("game_options/01.png", "game_options/02-wide.png"),
        "other" to listOf(
            "title/01.png", "loading_tips/01.png", "map/01.png", "summon/01.png",
            "terminal/01.png", "dialog_login_bonus/01.png", "name_entry/01.png", "my_room/01.png",
            // Tutorial: the dimmed overlay hides the Enhancement title.
            "enhance_menu/01.png", "shop/01.png", "friend_list/01.png", "map/02.png",
            // A3, 20:9 phone
            "event_map/01-wide.png", "present_box/02-wide.png",
            "servant_list/01-wide.png", "shop/02-wide.png", "summon/02-wide.png", "terminal/02-wide.png",
        ),
    ),
)
val copyClassifierImages = tasks.register<Sync>("copyClassifierImages") {
    into(layout.buildDirectory.dir("classifierImages/screens"))
    classifierImages.forEach { (server, screens) ->
        screens.forEach { (screen, files) ->
            files.forEach { file ->
                from(rootProject.file("docs/reference-images/$server/$file")) {
                    into("$server/$screen")
                    rename { file.replace('/', '_') }
                }
            }
        }
    }
}
tasks.matching { it.name.endsWith("AndroidTestAssets") }.configureEach { dependsOn(copyClassifierImages) }

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // fgomapper: the Support assets the old test read are deleted
}
