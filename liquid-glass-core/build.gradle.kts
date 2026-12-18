plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    `maven-publish`
}

android {
    namespace = "io.liquidglass.core"
    compileSdk = 35

    defaultConfig {
        minSdk = 24
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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

    publishing {
        singleVariant("release") {
            withSourcesJar()
            withJavadocJar()
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    testImplementation(libs.junit)
}

/**
 * Ensures embedded shader constants in `LiquidGlassShaders.kt` remain byte-for-byte
 * identical to standalone `.agsl` asset files during every build.
 */
tasks.register("verifyAgslShaderSync") {
    val singleAsset = file("src/main/assets/shaders/liquid_glass.agsl")
    val groupAsset = file("src/main/assets/shaders/liquid_glass_group.agsl")
    val ktFile = file("src/main/kotlin/io/liquidglass/core/LiquidGlassShaders.kt")
    inputs.files(singleAsset, groupAsset, ktFile)
    doLast {
        val ktText = ktFile.readText()
        val singleText = singleAsset.readText().trim()
        val groupText = groupAsset.readText().trim()
        if (!ktText.contains(singleText)) {
            throw GradleException("LiquidGlassShaders.SINGLE_SURFACE_AGSL is out of sync with liquid_glass.agsl")
        }
        if (!ktText.contains(groupText)) {
            throw GradleException("LiquidGlassShaders.GROUP_MERGE_AGSL is out of sync with liquid_glass_group.agsl")
        }
    }
}

tasks.named("preBuild").configure {
    dependsOn("verifyAgslShaderSync")
}

afterEvaluate {
    publishing {
        publications {
            register<MavenPublication>("release") {
                groupId = rootProject.ext["libraryGroup"] as String
                artifactId = "liquid-glass-core"
                version = rootProject.ext["libraryVersion"] as String
                from(components["release"])

                pom {
                    name.set("Liquid Glass Core")
                    description.set("GPU-accelerated optical rendering engine and AGSL shaders recreating Apple Liquid Glass on Android.")
                    licenses {
                        license {
                            name.set("The Apache License, Version 2.0")
                            url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                        }
                    }
                }
            }
        }
    }
}
