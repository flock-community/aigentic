import community.flock.wirespec.compiler.core.ir.File
import community.flock.wirespec.compiler.core.ir.IR
import community.flock.wirespec.compiler.core.ir.Name
import community.flock.wirespec.compiler.core.ir.RawElement
import community.flock.wirespec.compiler.core.ir.Struct
import community.flock.wirespec.compiler.core.ir.Union
import community.flock.wirespec.compiler.core.ir.extension.IrExtension
import community.flock.wirespec.compiler.core.parse.ast.AST
import community.flock.wirespec.compiler.core.parse.ast.Refined
import community.flock.wirespec.compiler.core.parse.ast.Type
import community.flock.wirespec.plugin.Language
import community.flock.wirespec.plugin.gradle.CompileWirespecTask

buildscript {
    dependencies {
        classpath(libs.wirespec.core)
        classpath(libs.wirespec.emitters.kotlin)
    }
}

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinx.serialization)
    alias(libs.plugins.dokka)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotest.multiplatform)
    alias(libs.plugins.wirespec)
    id("module.publication")
}


val wirespecKotlin = tasks.register<CompileWirespecTask>("wirespec-kotlin") {
    input = layout.projectDirectory.dir("./wirespec")
    output = layout.buildDirectory.dir("generated/wirespec")
    packageName = "community.flock.aigentic.gateway.wirespec"
    language = Language.Kotlin
    shared = true
    sharedPackageName = "community.flock.aigentic.gateway.wirespec"
    extensionClasses = listOf(KotlinSerializableExtension::class.java)
}

kotlin {
    jvm()
    js(IR) {
        nodejs()
        generateTypeScriptDefinitions()
    }

    sourceSets {
        all {
            languageSettings.optIn("kotlin.time.ExperimentalTime")
        }

        val commonMain by getting {
            kotlin {
                srcDir(wirespecKotlin.get().output)
            }
            dependencies {
                implementation(project(":src:core"))
                implementation(project(":src:providers:jsonschema"))
                implementation(libs.coroutines.core)
                implementation(libs.serialization.json)
                implementation(libs.ktor.client.logging)
                implementation(libs.ktor.client.auth)
                implementation(libs.ktor.client.content.negotiation)
                implementation(libs.ktor.client.serialization.json)
            }
        }
        val commonTest by getting {
            dependencies {
                implementation(libs.kotest.framework.engine)
                implementation(libs.kotest.assertions.core)
                implementation(libs.kotest.property)
                implementation(libs.ktor.client.mock)
            }
        }
        val jvmMain by getting {
            dependencies {
                implementation(libs.ktor.client.okhttp)
            }
        }

        val jvmTest by getting {
            dependencies {
                implementation(libs.logback.classic)
                implementation(libs.kotest.runner.junit5)
                implementation(libs.kotlin.reflect)
                implementation(libs.ktor.client.mock)
                implementation(libs.mockk)
            }
        }
    }
}

tasks.named<Test>("jvmTest") {
    useJUnitPlatform()
    filter {
        isFailOnNoMatchingTests = false
    }
    testLogging {
        showExceptions = true
        showStandardStreams = true
        events = setOf(
            org.gradle.api.tasks.testing.logging.TestLogEvent.FAILED,
            org.gradle.api.tasks.testing.logging.TestLogEvent.PASSED
        )
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

// Unlike the KotlinxSerialization extension of Wirespec, which writes a union member without saying which one it is,
// this keeps the polymorphic serialization of a sealed interface: a union member is written with a "type" field
// holding its serial name, the format the aigentic platform expects.
class KotlinSerializableExtension : IrExtension {

    override fun extend(ir: IR, ast: AST): IR {
        val definitions = ast.modules.toList().flatMap { it.statements }
        val serialNames = definitions
            .filter { it is Type || it is Refined }
            .associate { Name.of(it.identifier.value).pascalCase() to it.identifier.value }
        return ir.map { element -> if (element is File) element.annotate(serialNames) else element }
    }

    private fun File.annotate(serialNames: Map<String, String>): File = copy(
        elements = elements.flatMap { element ->
            when {
                element is Struct && element.name.pascalCase() in serialNames -> listOf(
                    RawElement("@kotlinx.serialization.Serializable"),
                    RawElement("@kotlinx.serialization.SerialName(\"${serialNames.getValue(element.name.pascalCase())}\")"),
                    element,
                )
                element is Union -> listOf(RawElement("@kotlinx.serialization.Serializable"), element)
                else -> listOf(element)
            }
        },
    )
}
