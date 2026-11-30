// 插件与依赖版本统一由 gradle/libs.versions.toml 管理
import java.util.Properties
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// 正式 release 签名：keystore 与口令只放仓库外/本机，不进版本库。
// 迁移说明见 release/release-notes-v3.22.0.md：debug 包不能覆盖安装 release 包，先 zip 备份再卸载重装。
val releaseKeystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.isFile) f.inputStream().use { load(it) }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

val sharedDebugKeystorePath: String? = System.getenv("STUDYKIT_DEBUG_KEYSTORE")
val sharedDebugKeystoreFile: File? = sharedDebugKeystorePath?.let { path ->
    val f = file(path)
    if (!f.isFile) {
        error("STUDYKIT_DEBUG_KEYSTORE 指向的文件不存在：$path（secret 解码步骤没跑成？）")
    }
    f
}
if (System.getenv("REQUIRE_DEBUG_KEYSTORE")?.toBoolean() == true && sharedDebugKeystoreFile == null) {
    error(
        "这一条 CI 路径必须带固定 debug keystore（STUDYKIT_DEBUG_KEYSTORE），" +
            "否则产物签名每次都不一样，用户换包就得卸载重装、连学习数据一起丢。",
    )
}

android {
    namespace = "com.studykit"
    compileSdk = 35

    signingConfigs {
        if (releaseKeystoreProps.getProperty("storeFile") != null) {
            create("release") {
                storeFile = file(releaseKeystoreProps.getProperty("storeFile"))
                storePassword = releaseKeystoreProps.getProperty("storePassword")
                keyAlias = releaseKeystoreProps.getProperty("keyAlias")
                keyPassword = releaseKeystoreProps.getProperty("keyPassword")
            }
        }
        if (sharedDebugKeystoreFile != null) {
            create("sharedDebug") {
                storeFile = sharedDebugKeystoreFile
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    defaultConfig {
        applicationId = "com.studykit"
        minSdk = 26
        targetSdk = 35
        versionCode = 45
        versionName = "3.23.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    sourceSets.getByName("main").assets.apply {
        if (project.hasProperty("noOcrModels")) {
            exclude("models/det_ppocrv6_small.onnx")
            exclude("models/rec_ppocrv6_small.onnx")
        }
    }

    buildTypes {
        debug {
            if (sharedDebugKeystoreFile != null) {
                signingConfig = signingConfigs.getByName("sharedDebug")
            }
        }
        release {
            if (releaseKeystoreProps.getProperty("storeFile") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    defaultConfig {
        buildConfigField(
            "boolean",
            "DEMO_SEED",
            "${project.findProperty("demoSeed") == "true"}",
        )
        buildConfigField(
            "boolean",
            "SEED_SYNTH_LOG",
            "${project.findProperty("seedSynth") == "true"}",
        )
        buildConfigField(
            "boolean",
            "MODEL_PACK_UI",
            "${project.findProperty("modelPackUi") == "true"}",
        )
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
    sourceSets {
        getByName("debug").assets.srcDirs("$projectDir/schemas")
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.coil.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.onnxruntime.android)
    implementation(libs.pdfbox.android)
    implementation(libs.androidx.core.ktx)
    testImplementation(libs.junit)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.json)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.espresso.core)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    testImplementation(libs.onnxruntime)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}

configurations.configureEach {
    if (name == "debugUnitTestCompileClasspath" || name == "debugUnitTestRuntimeClasspath") {
        exclude(group = "com.microsoft.onnxruntime", module = "onnxruntime-android")
    }
}

tasks.withType<Test>().configureEach {
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStackTraces = true
        events(org.gradle.api.tasks.testing.logging.TestLogEvent.FAILED)
    }
    val testTmpDir = layout.buildDirectory.dir("tmp/unit-test").get().asFile
    doFirst { testTmpDir.mkdirs() }
    systemProperty("java.io.tmpdir", testTmpDir.absolutePath)
}

tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    if (project.hasProperty("ocrEvalDir")) {
        systemProperty("ocr.eval.dir", project.property("ocrEvalDir").toString())
        outputs.upToDateWhen { false }
        outputs.cacheIf { false }
    }
    if (project.hasProperty("ocrEvalOut")) {
        systemProperty("ocr.eval.out", project.property("ocrEvalOut").toString())
    }
}