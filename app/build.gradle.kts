import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Firefox's translator engine (mozilla/translations inference/, v0.6.0; scripts/fetch-deps.sh pins the commit).
val bergamotSrc = rootProject.file("third_party/translations/inference").absolutePath
// -Pvocabulary=/path/vocabulary.json: the desktop app's word list, built into the APK. It holds family names,
// so it is never in the repository; without it the app runs with an empty list.
val vocabularyFile = (project.findProperty("vocabulary") as String?)?.let { file(it) }
// The release key is made and kept by the owner: its path and passwords come from ~/.gradle/gradle.properties and are
// never in the repository. Without them the release APK is left unsigned; -PdebugSigned signs a trial build with the
// debug key.
val releaseKey = listOf("tirgumStoreFile", "tirgumStorePassword", "tirgumKeyAlias", "tirgumKeyPassword")
    .map { project.findProperty(it) as String? }
// -PspeakerCall: a trial that hears a call through the microphone, on speakerphone. Android gives an app the microphone during a call only
// while its accessibility service is on, so only this build declares one (src/speaker); the beta has none.
val speakerCall = project.hasProperty("speakerCall")
val vocabularyDir = layout.buildDirectory.dir("generated/vocabulary")

android {
    namespace = "app.tirgumlive"
    compileSdk = 36
    ndkVersion = "28.2.13676358"

    buildFeatures {
        aidl = true
        buildConfig = true
        compose = true
        prefab = true
    }

    defaultConfig {
        applicationId = "io.github.igor_markin.tirgumlive"
        minSdk = 31
        targetSdk = 36
        // raise both with every build that goes to a phone: the shell process is renewed only for a new versionCode
        versionCode = 206
        versionName = "0.60.32"
        // the phone is arm64
        ndk { abiFilters += listOf("arm64-v8a") }
        manifestPlaceholders["appLabel"] = (project.findProperty("idSuffix") as String?)?.let { "Tirgum$it" } ?: "Тиргум"
        // -PidSuffix=.trial: a second app beside the owner's, for PhoneReplayTest on the phone
        (project.findProperty("idSuffix") as String?)?.let { applicationIdSuffix = it }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // the Mac's address on the tailnet (wss://<mac>.<tailnet>.ts.net:8770/ws), from -PmacUrl=…
        // kept out of the repository, editable on the screen
        buildConfigField("String", "MAC_URL", "\"" + ((project.findProperty("macUrl") as String?) ?: "") + "\"")
        // -PmacMode=true: the owner's own build, which can also translate on a Mac at home; the beta hides that
        buildConfigField("boolean", "MAC_MODE", (project.findProperty("macMode") == "true").toString())
        buildConfigField("boolean", "SPEAKER_CALL", speakerCall.toString())
        if (speakerCall) versionNameSuffix = "-speaker.7"
        // the commit of the build, for the problem report; empty outside a git checkout
        val commit = providers.exec { commandLine("git", "rev-parse", "--short=7", "HEAD"); isIgnoreExitValue = true }.standardOutput.asText.map { it.trim() }.getOrElse("")
        buildConfigField("String", "COMMIT", "\"$commit\"")
        externalNativeBuild {
            cmake {
                arguments += listOf("-DCMAKE_BUILD_TYPE=Release", "-DBERGAMOT_SRC=$bergamotSrc")
                cppFlags += "-O3"
            }
        }
    }

    signingConfigs {
        if (releaseKey.all { !it.isNullOrBlank() }) create("release") {
            storeFile = file(releaseKey[0]!!)
            storePassword = releaseKey[1]
            keyAlias = releaseKey[2]
            keyPassword = releaseKey[3]
        }
    }

    // -Pbench: the tests on a phone (SessionBench) measure the release build, not the slower debug one
    if (project.hasProperty("bench")) testBuildType = "release"

    buildTypes {
        release {
            // R8 shrinking without renaming (0.19.1.6)
            isMinifyEnabled = !project.hasProperty("bench")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName(if (project.hasProperty("debugSigned")) "debug" else "release")
        }
    }

    externalNativeBuild {
        cmake {
            path("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    sourceSets["main"].assets.srcDir(vocabularyDir)
    if (speakerCall) {
        sourceSets["main"].res.srcDir("src/speaker/res")
        for (type in listOf("debug", "release")) sourceSets[type].manifest.srcFile("src/speaker/AndroidManifest.xml")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        // Robolectric draws the Compose screens on the JVM (ScreensTest: -Pscreens.out=<dir> saves them as PNG).
        unitTests.isIncludeAndroidResources = true
        unitTests.all { test ->
            listOf("screens.out", "robolectric.dependency.repo.url").forEach { key ->
                project.findProperty(key)?.let { test.systemProperty(key, it) }
            }
            // conscrypt-android has no host library: Robolectric must not try to install it
            test.systemProperty("robolectric.conscryptMode", "OFF")
            test.outputs.upToDateWhen { false }
        }
    }

    androidResources {
        // The recognizer's files stay uncompressed so sherpa-onnx can read them from the assets quickly.
        noCompress += listOf("onnx", "txt", "vocab")
    }

    lint {
        checkReleaseBuilds = false
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
            // sherpa-onnx's C++ API: nothing loads it (the Kotlin API is the jni library)
            excludes += "**/libsherpa-onnx-cxx-api.so"
        }
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

// The mapping of Compose groups for obfuscated crash traces: nothing is obfuscated here, and its reader does not take the
// Java 25 classes of litertlm-android.
composeCompiler { includeComposeMappingFile.set(false) }

val copyVocabulary = tasks.register<Copy>("copyVocabulary") {
    into(vocabularyDir)
    if (vocabularyFile != null) {
        from(vocabularyFile) { rename { "vocabulary.json" } }
    }
}
tasks.named("preBuild") { dependsOn(copyVocabulary) }

// LicensesTest reads what the release build really takes in: a new dependency without a row in licenses.tsv fails it.
val releaseModules = tasks.register("releaseModules") {
    val root = configurations.named("releaseRuntimeClasspath").flatMap { it.incoming.resolutionResult.rootComponent }
    val out = layout.buildDirectory.file("release-modules.txt")
    inputs.property("modules", root.map { r ->
        val seen = linkedSetOf<String>()
        fun walk(c: ResolvedComponentResult) {
            for (d in c.dependencies.filterIsInstance<ResolvedDependencyResult>()) d.selected.let { s ->
                val m = s.moduleVersion
                if (m != null && seen.add("${m.group}:${m.name}:${m.version}")) walk(s)
            }
        }
        walk(r)
        seen.sorted()
    })
    outputs.file(out)
    doLast { out.get().asFile.writeText((inputs.properties["modules"] as List<*>).joinToString("\n")) }
}
tasks.withType<Test>().configureEach { dependsOn(releaseModules) }

dependencies {
    // The phone mode's recognizer (scripts/fetch-deps.sh)
    implementation(files("libs/sherpa-onnx-2.0.3.aar"))
    // The model of «Точный» (Gemma 4 E4B), Apache-2.0
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.21.0")
    // Call audio: the app's own adb client over Wireless debugging (adb/, from Shizuku-Next; shell/). Pairing needs TLS
    // 1.3 with exportKeyingMaterial, which Android's own Conscrypt hides, and SPAKE2 from BoringSSL.
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    implementation("io.github.vvb2060.ndk:boringssl:20250114")
    // the WebSocket to the Tirgum core on the Mac
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // The screen: Jetpack Compose with Material 3.
    implementation(platform("androidx.compose:compose-bom:2025.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.12.4")
    testImplementation("junit:junit:4.13.2")
    // The real org.json for JVM tests (Android's is a stub there).
    testImplementation("org.json:json:20240303")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation(platform("androidx.compose:compose-bom:2025.12.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
