import java.io.File
import com.android.build.gradle.internal.cxx.configure.gradleLocalProperties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.kotlin.parcelize)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}


// Portable sccache detection for fast incremental C/C++ rebuilds
val stormSccacheExe: String? = run {
    val candidates = listOf(
        "C:/Users/ReiKa/AppData/Local/Microsoft/WinGet/Packages/Mozilla.sccache_Microsoft.Winget.Source_8wekyb3d8bbwe/sccache-v0.21.0-x86_64-pc-windows-msvc/sccache.exe",
        "C:/ProgramData/chocolatey/bin/sccache.exe",
    )
    candidates.firstOrNull { File(it).isFile } ?: run {
        val bin = if (System.getProperty("os.name").lowercase().contains("win")) "sccache.exe" else "sccache"
        val pathEnv = System.getenv("PATH") ?: ""
        pathEnv.split(File.pathSeparatorChar)
            .filter { it.isNotBlank() }
            .map { File(it, bin) }
            .firstOrNull { it.isFile }
            ?.absolutePath
            ?.replace("\\", "/")
    }
}

android {
    testBuildType = "debug"

    val stormSigningProps = Properties().apply {
        val centralProps = file("F:/STORM ALL PROJECTS/.storm-secrets/storm_signing.properties")
        val envProps = System.getenv("STORM_SIGNING_PROPS")?.let { file(it) }
        val activePropsFile = listOfNotNull(envProps, centralProps).firstOrNull { it.exists() }
        if (activePropsFile != null) {
            activePropsFile.inputStream().use { load(it) }
        }
    }
    val localProps = gradleLocalProperties(rootDir, providers)
    val unifiedCertFile = (
        System.getenv("STORM_CERT_FILE")
            ?: localProps.getProperty("STORM_CERT_FILE")
            ?: stormSigningProps.getProperty("STORM_CERT_FILE")
        )?.let { file(it) }?.takeIf { it.exists() }
    val unifiedCertPassword = System.getenv("STORM_CERT_PASSWORD")
        ?: localProps.getProperty("STORM_CERT_PASSWORD")
        ?: stormSigningProps.getProperty("STORM_CERT_PASSWORD")
        ?: ""
    val unifiedKeyAlias = System.getenv("STORM_KEY_ALIAS")
        ?: localProps.getProperty("STORM_KEY_ALIAS")
        ?: stormSigningProps.getProperty("STORM_KEY_ALIAS")
        ?: ""
    val unifiedKeyPassword = System.getenv("STORM_KEY_PASSWORD")
        ?: localProps.getProperty("STORM_KEY_PASSWORD")
        ?: stormSigningProps.getProperty("STORM_KEY_PASSWORD")
        ?: ""

    signingConfigs {
        create("release") {
            if (unifiedCertFile != null) {
                storeFile = unifiedCertFile
                storePassword = unifiedCertPassword
                keyAlias = unifiedKeyAlias
                keyPassword = unifiedKeyPassword
            }
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
        getByName("debug") {
            if (unifiedCertFile != null) {
                storeFile = unifiedCertFile
                storePassword = unifiedCertPassword
                keyAlias = unifiedKeyAlias
                keyPassword = unifiedKeyPassword
            }
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    namespace = "com.stormsaturn.emulator"
    compileSdk = AppConfig.compileSdkVersion
    ndkVersion = AppConfig.ndkVersion
    defaultConfig {
        applicationId = "com.stormsaturn.emulator"
        minSdk = AppConfig.minSdkVersion
        targetSdk = AppConfig.targetSdkVersion
        versionCode = AppConfig.versionCode
        versionName = AppConfig.versionName
        manifestPlaceholders["appName"] = "@string/app_name"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }

        externalNativeBuild {
            cmake {
                arguments(
                    "-DANDROID_STL=c++_shared",
                    "-DANDROID_ARM_NEON=TRUE",
                    "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON",
                    "-DCMAKE_BUILD_PARALLEL_LEVEL=4",
                )
                if (stormSccacheExe != null) {
                    arguments(
                        "-DCMAKE_C_COMPILER_LAUNCHER=$stormSccacheExe",
                        "-DCMAKE_CXX_COMPILER_LAUNCHER=$stormSccacheExe",
                    )
                }
                targets("stormsaturn")
            }
        }
        vectorDrawables.useSupportLibrary = true
    }

    buildFeatures {
        viewBinding = true
        compose = true
        resValues = true
        buildConfig = true
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")?.takeIf { it.storeFile != null }
                ?: signingConfigs.getByName("debug")
            externalNativeBuild {
                cmake {
                    cFlags(
                        "-O3", "-flto=thin", "-fomit-frame-pointer", "-finline-functions",
                        "-fvectorize", "-fslp-vectorize", "-funroll-loops",
                        "-fno-semantic-interposition", "-fno-math-errno", "-fno-trapping-math",
                        "-ffunction-sections", "-fdata-sections",
                    )
                    cppFlags(
                        "-O3", "-flto=thin", "-fomit-frame-pointer", "-fvisibility-inlines-hidden",
                        "-finline-functions", "-fvectorize", "-fslp-vectorize", "-funroll-loops",
                        "-fno-semantic-interposition", "-fno-math-errno", "-fno-trapping-math",
                        "-ffunction-sections", "-fdata-sections",
                    )
                    arguments(
                        "-DCMAKE_SHARED_LINKER_FLAGS_RELEASE=-flto=thin -fuse-ld=lld -Wl,-O3,--lto-O3,--gc-sections,--icf=safe",
                    )
                }
            }
        }
        getByName("debug") {
            applicationIdSuffix = ".dev"
        }
    }

    flavorDimensions += listOf("version", "build")
    productFlavors {
        create("legacy") {
            dimension = "version"
            resValue("bool", "adrenotools_enabled", "false")
            externalNativeBuild {
                cmake {
                    arguments("-DSTORM_ENABLE_ADRENOTOOLS=OFF")
                }
            }
        }
        create("gitHub") {
            dimension = "version"
            isDefault = true
            resValue("bool", "adrenotools_enabled", "true")
            externalNativeBuild {
                cmake {
                    arguments("-DSTORM_ENABLE_ADRENOTOOLS=ON")
                }
            }
        }
        create("prod") {
            dimension = "build"
            isDefault = true
        }
        create("nightly") {
            dimension = "build"
            applicationIdSuffix = ".nightly"
        }
    }

    externalNativeBuild {
        cmake {
            path = file("../core/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    sourceSets {
        getByName("androidTest").assets.directories += "$projectDir/schemas"
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
            pickFirsts += "**/libc++_shared.so"
            excludes += "**/libVkLayer_khronos_validation.so"
        }
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/LICENSE.md",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/NOTICE.md",
                "META-INF/AL2.0",
                "META-INF/LGPL2.1",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

androidComponents {
    onVariants(selector().withName("gitHubProdDebug")) { variant ->
        variant.manifestPlaceholders.put("appName", "debug STORM SATURN")
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_21
        freeCompilerArgs.add("-opt-in=kotlin.ExperimentalUnsignedTypes")
    }

    ksp {
        arg("room.schemaLocation", "$projectDir/schemas")
    }
}

configurations.configureEach {
    exclude(group = "androidx.concurrent", module = "concurrent-futures-ktx")
    resolutionStrategy.dependencySubstitution {
        substitute(module("com.google.dagger:hilt-compiler:2.59.2"))
            .using(module("com.google.dagger:hilt-android-compiler:2.59.2"))
    }
}

dependencies {
    implementation(projects.masterswitch)
    implementation(projects.rcheevosApi)
    implementation(projects.common)

    implementation(libs.androidx.activity)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.cardview)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.hilt.work)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.preference)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.room)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.room.rxjava)
    implementation(libs.androidx.splashscreen)
    implementation(libs.androidx.startup)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.swiperefreshlayout)
    implementation(libs.androidx.window)
    implementation(libs.androidx.work) {
        exclude(group = "androidx.concurrent", module = "concurrent-futures-ktx")
    }
    implementation(libs.android.material)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.compose.material)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.compose.navigation)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)

    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.coil)
    implementation(libs.gson)
    implementation(libs.hilt)
    implementation(libs.kotlin.serialization)
    implementation(libs.kotlin.serialization.protobuf)
    implementation(libs.kotlinx.coroutines.rx)
    implementation(libs.picasso)
    implementation(libs.markwon)
    implementation(libs.markwon.imagepicasso)
    implementation(libs.markwon.linkify)
    implementation(libs.commons.compress)
    implementation(libs.junrar)
    implementation(libs.xz)
    implementation(libs.okhttp)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.text.recognition.japanese)
    implementation(libs.mlkit.text.recognition.chinese)
    implementation(libs.mlkit.translate)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.kotlinx)

    ksp(libs.hilt.compiler)
    ksp(libs.hilt.compiler.android)
    ksp(libs.room.compiler)

    testImplementation(libs.junit)

    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
}

tasks.register("renameReleaseApk") {
    doLast {
        val releaseDir = layout.buildDirectory.dir("outputs/apk/gitHubProd/release").get().asFile
        val defaultApk = File(releaseDir, "app-gitHubProd-release.apk")
        val altApk = File(releaseDir, "app-gitHub-prod-release.apk")
        val sourceApk = listOf(defaultApk, altApk).firstOrNull { it.exists() }
        val targetApk = File(releaseDir, "STORM_SATURN_${AppConfig.versionName}.apk")
        val releasesDir = rootDir.resolve("releases").apply { mkdirs() }
        val persistentApk = File(releasesDir, "STORM_SATURN_${AppConfig.versionName}.apk")
        if (sourceApk != null) {
            sourceApk.copyTo(targetApk, overwrite = true)
            sourceApk.copyTo(persistentApk, overwrite = true)
        }
    }
}

tasks.matching { it.name == "assembleGitHubProdRelease" }.configureEach {
    finalizedBy("renameReleaseApk")
}

tasks.register("renameLegacyReleaseApk") {
    doLast {
        val releaseDir = layout.buildDirectory.dir("outputs/apk/legacyProd/release").get().asFile
        val defaultApk = File(releaseDir, "app-legacyProd-release.apk")
        val altApk = File(releaseDir, "app-legacy-prod-release.apk")
        val sourceApk = listOf(defaultApk, altApk).firstOrNull { it.exists() }
        val targetApk = File(releaseDir, "STORM_SATURN_${AppConfig.versionName}_LEGACY.apk")
        val releasesDir = rootDir.resolve("releases").apply { mkdirs() }
        val persistentApk = File(releasesDir, "STORM_SATURN_${AppConfig.versionName}_LEGACY.apk")
        if (sourceApk != null) {
            sourceApk.copyTo(targetApk, overwrite = true)
            sourceApk.copyTo(persistentApk, overwrite = true)
        }
    }
}

tasks.matching { it.name == "assembleLegacyProdRelease" }.configureEach {
    finalizedBy("renameLegacyReleaseApk")
}
