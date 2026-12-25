import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

plugins {
    kotlin("multiplatform")
    id("com.android.kotlin.multiplatform.library")
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    kotlin("plugin.parcelize")
}

// Dev-only single-target mode: pass -PenableDeviceTarget=false to skip
// configuring iosArm64 (dependency resolution, KSP, task graph) when only
// building for the simulator. Saves ~3-5s of configuration overhead per
// build. Restore by omitting the flag (default: both targets enabled).
val enableDeviceTarget = (findProperty("enableDeviceTarget") as? String)?.toBoolean() ?: true
val webBundleDir = providers.gradleProperty("plainWebDist")
    .orElse(providers.environmentVariable("PLAIN_WEB_DIST"))
    .orNull?.let { rootProject.file(it) }

val rustupExe = rootProject.extra["plainRustup"] as String
val cargoExe = rootProject.extra["plainCargo"] as String
val localCoreOverride = rootProject.file(".cargo/core-dependency-state").exists()

apply(from = rootProject.file("gradle/rust-constants.gradle.kts"))
val generatePrefKeys = tasks.named("generatePrefKeys")
val generateHttpServerPorts = tasks.named("generateHttpServerPorts")

kotlin {
    jvmToolchain(17)

    android {
        namespace = "com.ismartcoding.plain.shared"
        compileSdk {
            version = release(37) { minorApiLevel = 1 }
        }
        minSdk = 28

        // Required so that Compose Multiplatform resources (drawable/strings/etc.)
        // are packaged into the consuming Android app's assets. Without this the
        // new `com.android.kotlin.multiplatform.library` plugin disables Android
        // resource processing and `copyAndroidMainComposeResourcesToAndroidAssets`
        // is never wired up.
        androidResources {
            enable = true
        }

        // Enable Android host-side unit tests so `commonTest` (and any
        // androidUnitTest-specific sources) get compiled and runnable via
        // `testDebugUnitTest` / `testReleaseUnitTest`. Without this the
        // plugin silently ignores both source sets and `:shared:commonTest`
        // emits a warning on every build.
        withHostTest {}
    }

    // Dev-only single-target mode: see enableDeviceTarget above.
    val iosTargets = mutableListOf<KotlinNativeTarget>()
    if (enableDeviceTarget) iosTargets.add(iosArm64())
    iosTargets.add(iosSimulatorArm64())
    iosTargets.forEach { iosTarget ->
        val rustTarget = if (iosTarget.name == "iosArm64") "aarch64-apple-ios" else "aarch64-apple-ios-sim"
        val rustTargetDir = layout.buildDirectory.dir("rust-target")
        val installRustTarget = tasks.register<Exec>("installPlainRustTarget${iosTarget.name.replaceFirstChar { it.uppercase() }}") {
            commandLine(rustupExe, "target", "add", rustTarget)
        }
        val buildPlainRust = tasks.register<Exec>("buildPlainRust${iosTarget.name.replaceFirstChar { it.uppercase() }}") {
            dependsOn(installRustTarget)
            inputs.file(rootProject.file("plain-rs/Cargo.toml"))
            inputs.file(rootProject.file("plain-rs/Cargo.lock"))
            inputs.dir(rootProject.file("plain-rs/src"))
            outputs.file(rustTargetDir.map { it.file("$rustTarget/release/libplain_rust.a") })
            outputs.upToDateWhen { false }
            webBundleDir?.let {
                inputs.dir(it).withPropertyName("webBundle")
                environment("PLAIN_WEB_DIST", it.absolutePath)
            }
            environment("CARGO_TARGET_DIR", rustTargetDir.get().asFile.absolutePath)
            // iOS frameworks consume only the static archive.
            commandLine(listOfNotNull(cargoExe, "rustc", "--locked".takeUnless { localCoreOverride }, "--manifest-path", rootProject.file("plain-rs/Cargo.toml"), "--lib", "--crate-type", "staticlib", "--release", "--target", rustTarget))
        }
        iosTarget.compilations.getByName("main").cinterops.create("plainPrefs") {
            defFile(rootProject.file("shared/src/nativeInterop/cinterop/plainPrefs.def"))
            compilerOpts("-I${rootProject.file("plain-rs/include").absolutePath}")
        }
        tasks.matching { it.name == "cinteropPlainPrefs${iosTarget.name.replaceFirstChar { c -> c.uppercase() }}" }.configureEach {
            inputs.file(rootProject.file("plain-rs/include/plain_rust.h"))
        }
        iosTarget.binaries.all {
            linkerOpts("-L${rustTargetDir.get().asFile.absolutePath}/$rustTarget/release", "-lplain_rust")
        }
        iosTarget.binaries.framework {
            baseName = "PlainShared"
            isStatic = true
        }
        tasks.matching { it.name.startsWith("link") && it.name.contains(iosTarget.name.replaceFirstChar { c -> c.uppercase() }) }.configureEach {
            dependsOn(buildPlainRust)
            inputs.files(buildPlainRust).withPropertyName("plainRustLibrary")
        }
    }

    sourceSets {
        configureEach {
            if (name.endsWith("Test")) {
                kotlin.setSrcDirs(listOf(rootProject.file("tests/shared/$name/kotlin")))
                resources.setSrcDirs(listOf(rootProject.file("tests/shared/$name/resources")))
            }
        }
        commonMain {
            kotlin.srcDir(generatePrefKeys)
            kotlin.srcDir(generateHttpServerPorts)
        }
        commonMain.dependencies {
            api(project(":plain-common"))
            api(libs.atomicfu)
            api(libs.kotlinx.serialization.json)
            api(libs.coil)

            implementation(libs.runtime)
            implementation(libs.foundation)
            implementation(libs.material3)
            implementation(libs.ui)
            api(libs.compose.components.resources)
            implementation(libs.navigation.compose)
            implementation(libs.jetbrains.lifecycle.viewmodel.compose)
            implementation(libs.compose.lifecycle.runtime)
            implementation(libs.kotlinx.datetime)
            implementation(libs.coil.compose)
            implementation(libs.coil.svg)

            // Vendored multiplatform-markdown-renderer (lib/markdown/) depends on these.
            api(libs.jetbrains.markdown)
            api(libs.kotlinx.coroutines.core)

            // LaTeX math rendering (KMP — Compose Multiplatform renderer)
            api(libs.latex.base)
            api(libs.latex.parser)
            api(libs.latex.renderer)
        }
        androidMain.dependencies {
            api(libs.androidx.core.ktx)
            implementation(libs.zxing.core)

            implementation(libs.okhttp)

            // Offline phone number metadata: region, number type, carrier, geo description

            implementation(libs.androidx.exifinterface)
            implementation(libs.androidx.appcompat)
            implementation(libs.coil)
            implementation(libs.coil.gif)
            implementation(libs.coil.video)
            implementation(libs.coil.network.okhttp)

            // Shizuku (shell-uid privileged ops for SMS deletion)
            implementation(libs.shizuku.api)
            implementation(libs.shizuku.provider)
            implementation(libs.shizuku.aidl)

            // Vendored libraries (lib/) dependencies
            implementation(libs.pdfium.android)


            // Media3 (AudioPlayerService, audio playback, PlayerView UI)
            implementation(libs.media3.exoplayer)
            implementation(libs.media3.datasource)
            implementation(libs.media3.session)
            implementation(libs.media3.ui.compose)
            implementation(libs.media3.dash)
            implementation(libs.media3.hls)

            // LifecycleService (HttpServerForegroundService)
            implementation(libs.androidx.lifecycle.service)

            // Splash screen (MainActivity)
            implementation(libs.androidx.core.splashscreen)

            // Activity Compose (LocalActivity)
            implementation(libs.compose.activity)

        }
        iosMain.dependencies {
            implementation(libs.coil)
            implementation(libs.coil.network.core)
        }
        getByName("commonTest").kotlin.srcDirs("../tests/shared/testFixtures/kotlin", "../tests/plain-common/testFixtures/kotlin")
        getByName("androidHostTest").kotlin.srcDir("../tests/shared/androidTestFixtures/kotlin")
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

dependencies {
    add("androidHostTestImplementation", kotlin("test"))
    add("androidHostTestImplementation", libs.junit)
    add("androidHostTestImplementation", libs.tink.android)
}

compose.resources {
    packageOfResClass = "com.ismartcoding.plain.i18n"
    generateResClass = always
    publicResClass = true
}

// Check every string resource namespace before Compose resource processing.
val checkStringResources = tasks.register("checkStringResources") {
    group = "verification"
    description = "Checks localized keys, duplicate definitions, and format arguments."

    val resourceDirs = listOf(
        "shared/src/commonMain/composeResources",
        "plain-common/src/commonMain/composeResources",
        "app/src/main/res",
        "shared/src/androidMain/res",
    ).map(rootProject::file)
    val localeConfig = rootProject.file("app/src/main/res/xml/locales_config.xml")
    inputs.files(resourceDirs + localeConfig)

    doLast {
        val parser = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }.newDocumentBuilder()
        val errors = mutableListOf<String>()
        val localePattern = Regex("""values-[a-z]{2,3}(-r[A-Z]{2})?""")
        val formatPattern = Regex("""(?<!%)%(?:[0-9]+\$)?[a-zA-Z]""")
        val resourceTypes = setOf("string", "plurals", "string-array")
        fun org.w3c.dom.Element.children(): List<org.w3c.dom.Element> =
            (0 until childNodes.length).mapNotNull { childNodes.item(it) as? org.w3c.dom.Element }
        fun arguments(text: String) = formatPattern.findAll(text).map { it.value }.groupingBy { it }.eachCount()
        fun read(dir: java.io.File): Map<String, Pair<java.io.File, org.w3c.dom.Element>> {
            val entries = linkedMapOf<String, Pair<java.io.File, org.w3c.dom.Element>>()
            dir.listFiles { file -> file.isFile && file.extension == "xml" }
                ?.sortedBy { it.name }?.forEach { file ->
                    parser.parse(file).documentElement.children().filter { it.tagName in resourceTypes }.forEach { element ->
                        val key = "${element.tagName}:${element.getAttribute("name")}"
                        val previous = entries.putIfAbsent(key, file to element)
                        if (previous != null) errors.add("${file.relativeTo(rootProject.projectDir)}: duplicate $key (also in ${previous.first.name})")
                    }
                }
            return entries
        }

        // A translated language must also be available in Android's app-language picker.
        val resourceLocales = resourceDirs.flatMap { root ->
            root.listFiles().orEmpty().filter { it.isDirectory && localePattern.matches(it.name) }.map { it.name }
        }.toSet()
        val declaredLanguages = parser.parse(localeConfig).documentElement.children()
            .map { it.getAttribute("android:name") }
        val declaredLocales = declaredLanguages.filter { it != "en-US" }
            .map { "values-" + it.replace(Regex("""-([A-Z]{2})$"""), "-r$1") }.toSet()
        if ("en-US" !in declaredLanguages) errors.add("locales_config.xml: missing en-US")
        (resourceLocales - declaredLocales).sorted().forEach { locale ->
            errors.add("locales_config.xml: missing ${locale.removePrefix("values-").replace("-r", "-")}")
        }
        // Include declared languages even if an entire translated directory is removed.
        val locales = resourceLocales + declaredLocales

        resourceDirs.forEach { root ->
            val baseline = read(root.resolve("values"))
            if (baseline.isEmpty()) errors.add("${root.relativeTo(rootProject.projectDir)}/values: no English string resources")
            locales.sorted().forEach { locale ->
                val translated = read(root.resolve(locale))
                baseline.forEach keyLoop@{ (key, source) ->
                    if (source.second.getAttribute("translatable") == "false") return@keyLoop
                    val target = translated[key]
                    if (target == null) {
                        errors.add("${root.relativeTo(rootProject.projectDir)}/$locale/${source.first.name}: missing $key")
                        return@keyLoop
                    }
                    val location = "${target.first.relativeTo(rootProject.projectDir)}: $key"
                    val from = source.second
                    val to = target.second
                    fun compareArguments(expected: String, actual: String, label: String = location) {
                        if (actual.isBlank()) errors.add("$label: empty translation")
                        if (arguments(expected) != arguments(actual)) errors.add("$label: format arguments differ from English")
                    }
                    when (from.tagName) {
                        "string" -> compareArguments(from.textContent, to.textContent)
                        "string-array" -> {
                            val expected = from.children()
                            val actual = to.children()
                            if (expected.size != actual.size) errors.add("$location: array item count differs from English")
                            expected.zip(actual).forEachIndexed { index, (a, b) ->
                                compareArguments(a.textContent, b.textContent, "$location item $index")
                            }
                        }
                        "plurals" -> {
                            val expected = from.children().firstOrNull { it.getAttribute("quantity") == "other" }
                            val actual = to.children().firstOrNull { it.getAttribute("quantity") == "other" }
                            if (expected == null || actual == null) errors.add("$location: missing plural quantity 'other'")
                            else compareArguments(expected.textContent, actual.textContent, "$location (other)")
                            // Other plural forms can spell out fixed numbers, but may not introduce arguments.
                            val available = from.children().flatMap { arguments(it.textContent).keys }.toSet()
                            to.children().forEach { item ->
                                val label = "$location (${item.getAttribute("quantity")})"
                                if (item.textContent.isBlank()) errors.add("$label: empty translation")
                                if (!available.containsAll(arguments(item.textContent).keys)) errors.add("$label: unexpected format argument")
                            }
                        }
                    }
                }
            }
        }
        if (errors.isNotEmpty()) throw GradleException(
            "Found ${errors.size} string resource error(s):\n" + errors.joinToString("\n"),
        )
    }
}

tasks.matching { it.name.contains("ComposeResources", ignoreCase = true) }.configureEach {
    dependsOn(checkStringResources)
}
tasks.named("check").configure { dependsOn(checkStringResources) }

val checkJava21Collisions = tasks.register("checkJava21Collisions") {
    group = "verification"
    description = "Rejects Java 21 collection member calls in androidMain (unavailable below API 35)"
    dependsOn(":ui-check:checkAndroidCollections")
}

tasks.matching {
    it.name.startsWith("compile") && it.name.contains("Android", ignoreCase = true)
}.configureEach { dependsOn(checkJava21Collisions) }
