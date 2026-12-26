import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// The F-Droid build server signs the unsigned APK after building from source.
val fdroid = providers.gradleProperty("fdroid").map { it.toBooleanStrict() }.orElse(false).get()

// Release signing comes from keystore.properties (not in git). Without it the release build is debug-signed.
val ksFile = rootProject.file("keystore.properties")
val ks = Properties().also { p -> if (!fdroid && ksFile.exists()) ksFile.inputStream().use { p.load(it) } }

android {
    namespace = "com.polaris.browser"
    compileSdk = 36
    // Language changes must also work offline when installed from a bundle.
    bundle { language { enableSplit = false } }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    sourceSets {
        getByName("main").java.srcDir(if (fdroid) "src/fdroid/java" else "src/github/java")
        if (!fdroid) {
            getByName("main").res.srcDir("src/github/res")
            getByName("debug").manifest.srcFile("src/github/AndroidManifest.xml")
            getByName("release").manifest.srcFile("src/github/AndroidManifest.xml")
        }
    }

    defaultConfig {
        applicationId = "com.polaris.browser"
        minSdk = 29
        targetSdk = 35
        versionCode = 80
        versionName = "2.39"
    }

    signingConfigs {
        create("release") {
            if (!fdroid && ksFile.exists()) {
                storeFile = rootProject.file(ks.getProperty("storeFile"))
                storePassword = ks.getProperty("storePassword")
                keyAlias = ks.getProperty("keyAlias")
                keyPassword = ks.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (!fdroid) {
                signingConfig = if (ksFile.exists()) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin { jvmToolchain(21) }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.webkit:webkit:1.14.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-exoplayer-hls:1.8.0")
    implementation("androidx.media3:media3-ui:1.8.0")
}

// Keep one reviewed inventory for the repository, offline reader and CI.
val inventory = rootProject.file("licenses/dependencies.txt")
val runtimeModules = providers.provider { configurations.getByName("releaseRuntimeClasspath") }
val verifyLicenses by tasks.registering {
    group = "verification"
    description = "Require reviewed license entries for every release runtime artifact."
    inputs.file(inventory)
    listOf(rootProject.file("LICENSE"), rootProject.file("licenses/Apache-2.0.txt"),
        rootProject.file("ASSETS.md"), rootProject.file("THIRD_PARTY_NOTICES.md")).forEach { inputs.file(it) }
    doLast {
        val records = inventory.readLines()
        require(records.all { it.matches(Regex("""[^: ]+:[^: ]+:[^: ]+ Apache-2\.0""")) }) {
            "Review the license and bundle its text before adding a new license type."
        }
        val reviewed = records.map { it.substringBefore(' ') }.toSet()
        check(reviewed.size == records.size) { "Duplicate module in licenses/dependencies.txt" }
        val resolved = runtimeModules.get().resolvedConfiguration.resolvedArtifacts
            .map { it.moduleVersion.id.toString() }.toSet()
        check(reviewed == resolved) {
            "License review required. New or changed: ${resolved - reviewed}. Removed: ${reviewed - resolved}"
        }
    }
}

val legalAssets = layout.buildDirectory.dir("generated/polarisLegal")
val prepareLicenses by tasks.registering(Sync::class) {
    dependsOn(verifyLicenses)
    from(rootProject.projectDir) {
        include("LICENSE", "THIRD_PARTY_NOTICES.md", "ASSETS.md")
        into("legal")
    }
    from(rootProject.file("licenses")) { into("legal") }
    into(legalAssets)
}
android.sourceSets.getByName("main").assets.srcDir(prepareLicenses)
tasks.named("preBuild") { dependsOn(prepareLicenses) }
