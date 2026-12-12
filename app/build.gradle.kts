import java.util.Properties
import org.gradle.api.DefaultTask
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}
val hasReleaseKeystore = keystorePropertiesFile.exists() &&
    listOf("storeFile", "storePassword", "keyAlias", "keyPassword").all {
        !keystoreProperties.getProperty(it).isNullOrBlank()
    }

abstract class EnsurePersonalPresetTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val exampleFile: RegularFileProperty

    @get:Internal
    abstract val targetFile: RegularFileProperty

    @TaskAction
    fun ensurePresetExists() {
        val target = targetFile.get().asFile
        if (!target.exists()) {
            target.parentFile.mkdirs()
            exampleFile.get().asFile.copyTo(target, overwrite = false)
            logger.warn(
                "Personal flavor: app/src/personal/assets/preset.json was missing. " +
                    "Copied app/src/personal/preset.example.json to app/src/personal/assets/preset.json."
            )
        }
    }
}

val ensurePersonalPreset = tasks.register<EnsurePersonalPresetTask>("ensurePersonalPreset") {
    exampleFile.set(layout.projectDirectory.file("src/personal/preset.example.json"))
    targetFile.set(layout.projectDirectory.file("src/personal/assets/preset.json"))
    outputs.upToDateWhen { targetFile.get().asFile.exists() }
}

android {
    namespace = "com.attendancejournal.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.attendancejournal.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 8
        versionName = "1.2.2"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    flavorDimensions += "edition"
    productFlavors {
        create("universal") {
            dimension = "edition"
            applicationIdSuffix = ".universal"
            versionNameSuffix = "-universal"
            buildConfigField("boolean", "IS_PERSONAL", "false")
            resValue("string", "app_name", "Журнал посещаемости")
        }
        create("personal") {
            dimension = "edition"
            applicationIdSuffix = ".personal"
            versionNameSuffix = "-personal"
            buildConfigField("boolean", "IS_PERSONAL", "true")
            resValue("string", "app_name", "Журнал (Личный)")
        }
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            versionNameSuffix = "-release"
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

tasks.matching {
    it.name == "prePersonalDebugBuild" ||
        it.name == "prePersonalReleaseBuild" ||
        (it.name.startsWith("mergePersonal") && it.name.endsWith("Assets"))
}.configureEach {
    dependsOn(ensurePersonalPreset)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.adaptive)
    implementation(libs.androidx.compose.material3.adaptive.layout)
    implementation(libs.androidx.compose.material3.adaptive.navigation)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.work.runtime.ktx)

    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
}
