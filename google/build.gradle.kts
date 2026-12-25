import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeLink

plugins {
    id("kory.kmp-library")
    alias(libs.plugins.kotlinPluginSerialization)
    alias(libs.plugins.dokka)
}

dokka {
    dokkaSourceSets.commonMain {
        samples.from("src/samples/kotlin")
    }
}

kotlin {
    jvm()
    jvmToolchain(21)

    iosArm64()
    iosSimulatorArm64()
    iosX64()
    macosArm64()

    mingwX64()
    linuxX64()

    sourceSets {
        commonMain.dependencies {
            api(project(":core"))
            api(project(":kory-ktor"))

            implementation(libs.kotlinxCoroutines)
            implementation(libs.kotlinxSerialization)
        }

        commonTest {
            kotlin.srcDir("src/samples/kotlin")

            dependencies {
                implementation(kotlin("test"))
                implementation(libs.kotlinxCoroutinesTest)
                implementation(libs.ktor.client.mock)
            }
        }
    }
}

tasks.withType<KotlinNativeLink>().configureEach {
    val hostOs = System.getProperty("os.name").lowercase()
    val target = this.target

    if (hostOs.startsWith("windows") && (target.contains("linux") || target.contains("macos") || target.contains("ios"))) {
        enabled = false
    }
}