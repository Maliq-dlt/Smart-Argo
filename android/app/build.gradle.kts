import java.util.Properties

plugins {
    id("com.android.application")
    id("androidx.baselineprofile")
    id("org.jetbrains.kotlin.plugin.compose")
}

val local = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val releaseProperties = Properties().apply {
    rootProject.file(".private/release.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val hasReleaseSigning = listOf("storeFile", "storePassword", "keyAlias", "keyPassword").all {
    !releaseProperties.getProperty(it).isNullOrBlank()
}
fun publicSetting(name: String) = providers.gradleProperty(name).orNull ?: local.getProperty(name, "")
fun quoted(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "").replace("\r", "") + "\""

android {
    namespace = "id.smartagro.app"
    compileSdk = 36
    buildToolsVersion = "36.1.0"
    defaultConfig {
        applicationId = "id.smartagro.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 19
        versionName = "0.2.15"
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", quoted(publicSetting("GOOGLE_WEB_CLIENT_ID")))
        buildConfigField("String", "SUPABASE_URL", quoted(publicSetting("SUPABASE_URL")))
        buildConfigField("String", "SUPABASE_ANON_KEY", quoted(publicSetting("SUPABASE_ANON_KEY")))
        buildConfigField("String", "TURNSTILE_SITE_KEY", quoted(publicSetting("TURNSTILE_SITE_KEY")))
    }
    signingConfigs {
        getByName("debug") { storeFile = rootProject.file(".cache/debug.keystore") }
        if (hasReleaseSigning) create("release") {
            storeFile = rootProject.file(releaseProperties.getProperty("storeFile"))
            storePassword = releaseProperties.getProperty("storePassword")
            keyAlias = releaseProperties.getProperty("keyAlias")
            keyPassword = releaseProperties.getProperty("keyPassword")
        }
    }
    buildTypes {
        getByName("release") {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("release")
        }
        // Release code (R8, not debuggable) signed with the local debug key: the build to judge smoothness on an
        // emulator or phone. Debug Compose runs several times slower. Never published.
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { abortOnError = true; checkReleaseBuilds = true }
    testOptions.unitTests.isIncludeAndroidResources = true
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    baselineProfile(project(":baselineprofile"))
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation(platform("androidx.compose:compose-bom:2026.04.01"))
    implementation("androidx.compose.material3:material3")
    implementation("dev.chrisbanes.haze:haze:1.6.10")
    // Liquid Glass refraction (LiquidGlass.kt). 1.0.6 is the newest that fits this toolchain (Kotlin 2.3 metadata, which our
    // 2.2 compiler reads, and compileSdk 36). ponytail: 2.x needs compileSdk 37 and AGP past 9.0; move with that upgrade.
    implementation("io.github.kyant0:backdrop:1.0.6")
    implementation("io.github.kyant0:shapes:1.2.0") // the capsule the lens can bend; backdrop keeps it off our classpath
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    // Credential Manager is required for Google's native, nonce-protected account picker.
    implementation("androidx.credentials:credentials:1.6.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.6.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    // JVM UI verification without installing Android Studio or an emulator.
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
}

// Robolectric's own fetcher is refused by Maven Central on GitHub runners (every CI run since 19 Nov failed with an
// IOException in MavenArtifactFetcher). Gradle downloads the same framework jars reliably, so it fetches them and
// Robolectric runs offline from that folder. One jar per SDK the tests use (34 and 35).
// One configuration per jar: in a shared one Gradle resolves the two versions of the same module to the newest only.
val robolectricJars = listOf("14-robolectric-10818077-i7", "15-robolectric-13954326-i7").map { version ->
    configurations.create("robolectricSdk${version.substringBefore('-')}") {
        isTransitive = false
        dependencies.add(project.dependencies.create("org.robolectric:android-all-instrumented:$version"))
    }
}
val robolectricJarDir = layout.buildDirectory.dir("robolectric-jars")
val copyRobolectricJars by tasks.registering(Copy::class) {
    from(robolectricJars)
    into(robolectricJarDir)
}

tasks.withType<Test>().configureEach {
    dependsOn(copyRobolectricJars)
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", robolectricJarDir.get().asFile.absolutePath)
    // .tmp too: it is the tests' java.io.tmpdir and is ignored by Git, so a fresh checkout (CI) does not have it.
    doFirst { rootProject.file(".cache/test-home").mkdirs(); rootProject.file(".cache/robolectric").mkdirs(); rootProject.file(".tmp").mkdirs() }
    systemProperty("user.home", rootProject.file(".cache/test-home").absolutePath)
    systemProperty("maven.repo.local", rootProject.file(".cache/robolectric").absolutePath)
    systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
    systemProperty("smartagro.screenshots", rootProject.file(".tmp/screenshots").absolutePath)
    jvmArgs("-Djava.io.tmpdir=${rootProject.file(".tmp").absolutePath}")
    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

// Standard Android debug signing key, generated inside the project instead of the user profile.
val debugKey = rootProject.file(".cache/debug.keystore")
val createDebugKey = tasks.register<Exec>("createDebugKey") {
    onlyIf { !debugKey.exists() }
    doFirst { debugKey.parentFile.mkdirs() }
    val suffix = if (System.getProperty("os.name").startsWith("Windows")) ".exe" else ""
    commandLine(File(System.getProperty("java.home"), "bin/keytool$suffix"), "-genkeypair",
        "-keystore", debugKey.absolutePath, "-storepass", "android", "-keypass", "android",
        "-alias", "androiddebugkey", "-dname", "CN=Android Debug,O=Android,C=US",
        "-keyalg", "RSA", "-keysize", "2048", "-validity", "10000")
}
tasks.matching { it.name == "validateSigningDebug" || it.name == "validateSigningBenchmark" }.configureEach { dependsOn(createDebugKey) }

// AGP assigns unit-test report paths after the main DSL; override after its task configuration.
afterEvaluate {
    tasks.withType<Test>().configureEach {
        reports.html.outputLocation.set(rootProject.file(".tmp/reports/$name"))
    }
}

// Fail closed instead of silently producing an unsigned release or reusing the debug key.
val verifyReleaseSigning = tasks.register("verifyReleaseSigning") {
    doLast {
        check(hasReleaseSigning) { "Prepare release signing with ./prepare-release.ps1 first. Never commit .private/." }
        check(rootProject.file(releaseProperties.getProperty("storeFile")).isFile) { "Release keystore is missing." }
        check(releaseProperties.getProperty("keyAlias") != "androiddebugkey") { "Debug signing cannot be used for release." }
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(verifyReleaseSigning) }
