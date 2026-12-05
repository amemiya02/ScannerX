import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// 发布签名：从仓库之外的属性文件读取（storeFile / storePassword / keyAlias / keyPassword），密钥与密码不进仓库。
val keystorePropertiesFile = file(System.getenv("SCANNERX_KEYSTORE_PROPERTIES") ?: "${System.getProperty("user.home")}/.scannerx/keystore.properties")
val keystoreProperties = Properties().apply { if (keystorePropertiesFile.isFile) keystorePropertiesFile.inputStream().use { load(it) } }
val hasReleaseKey = keystoreProperties.getProperty("storeFile") != null
// 没有发布密钥时，任何 release 打包任务都直接失败；只有显式传 -Pscannerx.allowDebugSigning=true 才允许用调试密钥签名。
val allowDebugSigning = providers.gradleProperty("scannerx.allowDebugSigning").orNull == "true"
if (!hasReleaseKey) {
    val propertiesPath = keystorePropertiesFile.path
    if (allowDebugSigning) {
        logger.warn("ScannerX: $propertiesPath not found; release builds will be signed with the DEBUG key and must not be published.")
    } else {
        val releaseTask = Regex("(assemble|bundle|package|install)\\w*Release")
        gradle.taskGraph.whenReady {
            if (allTasks.any { it.project == project && releaseTask.matches(it.name) }) {
                throw GradleException(
                    "ScannerX: release signing key not found ($propertiesPath). " +
                        "Create it (storeFile, storePassword, keyAlias, keyPassword), point SCANNERX_KEYSTORE_PROPERTIES at it, " +
                        "or pass -Pscannerx.allowDebugSigning=true to sign this release with the debug key (never publish that build).",
                )
            }
        }
    }
}
// 版本号只在这里写一次；versionCode 由它推出：major*10000 + minor*100 + patch（0.1.0 → 100）。
// 两个 -P 参数只用于在本机验证升级安装流程。
val appVersionName = providers.gradleProperty("scannerx.versionName").orNull ?: "0.1.0"
val appVersionCode = providers.gradleProperty("scannerx.versionCode").orNull?.toInt()
    ?: appVersionName.split(".").map { it.toInt() }.let { (major, minor, patch) ->
        require(minor in 0..99 && patch in 0..99) { "minor and patch must be 0..99: $appVersionName" }
        major * 10000 + minor * 100 + patch
    }
// 截图与安装流程验证用的入口，见 MainActivity.demoHooks；正式发布包不带这个参数。
val demoHooks = providers.gradleProperty("scannerx.demo").orNull == "true"

android {
    namespace = "app.scannerx"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "app.scannerx"
        minSdk = 29
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
        buildConfigField("boolean", "DEMO_HOOKS", "false")
        androidResources.localeFilters += listOf("en", "zh-rCN")
        // 只打包真机用的 ARM 架构；x86 的识别引擎会让安装包多出约 22 MB。
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseKey) create("release") {
            storeFile = file(keystoreProperties.getProperty("storeFile").replaceFirst("~", System.getProperty("user.home")))
            storePassword = keystoreProperties.getProperty("storePassword")
            keyAlias = keystoreProperties.getProperty("keyAlias")
            keyPassword = keystoreProperties.getProperty("keyPassword")
        }
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "DEMO_HOOKS", "true")
        }
        release {
            buildConfigField("boolean", "DEMO_HOOKS", demoHooks.toString())
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (hasReleaseKey) "release" else "debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        // BouncyCastle 的后量子算法参数表（约 4 MB）用不到：PDF 加密只用 AES。
        resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/*.kotlin_module", "org/bouncycastle/pqc/**")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

ksp {
    arg("room.generateKotlin", "true")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material3.navsuite)
    implementation(libs.compose.icons.extended)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.coil.compose)
    implementation(libs.reorderable)
    implementation(libs.mlkit.document.scanner)
    implementation(libs.mlkit.text.chinese)
    implementation(libs.pdfbox.android)

    testImplementation(libs.junit)
    // android.jar 里的 org.json 只是桩，单元测试用真实实现；不进入应用。
    testImplementation("org.json:json:20250517")
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
