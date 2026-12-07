import community.flock.wirespec.compiler.core.emit.EmitShared
import community.flock.wirespec.compiler.core.emit.PackageName
import community.flock.wirespec.compiler.core.parse.ast.Module
import community.flock.wirespec.compiler.core.parse.ast.Refined
import community.flock.wirespec.compiler.core.parse.ast.Type
import community.flock.wirespec.compiler.core.parse.ast.Union
import community.flock.wirespec.emitters.kotlin.KotlinEmitter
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
    emitterClass = KotlinSerializableEmitter::class.java
    shared = true
    // The shared Wirespec runtime is emitted as community.flock.wirespec.kotlin.Wirespec. Published under that name
    // it clashes with the runtime of an application on another Wirespec version, so it moves into our own package.
    doLast {
        val root = output.get().asFile
        val shared = root.resolve("community/flock/wirespec/kotlin/Wirespec.kt")
        if (shared.exists()) {
            shared.copyTo(root.resolve("community/flock/aigentic/gateway/wirespec/Wirespec.kt"), overwrite = true)
            root.resolve("community/flock/wirespec").deleteRecursively()
        }
        root.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
            val source = file.readText()
            val relocated = source.replace("community.flock.wirespec.kotlin", "community.flock.aigentic.gateway.wirespec")
            if (relocated != source) file.writeText(relocated)
        }
    }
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

class KotlinSerializableEmitter(packageName: PackageName, emitShared: EmitShared) : KotlinEmitter(packageName, emitShared) {

    override fun emit(type: Type, module: Module): String = """
    |@kotlinx.serialization.Serializable
    |@kotlinx.serialization.SerialName("${type.identifier.value}")
    |${super.emit(type, module)}
    """.trimMargin()

    override fun emit(refined: Refined): String = """
    |@kotlinx.serialization.Serializable
    |@kotlinx.serialization.SerialName("${refined.identifier.value}")
    |${super.emit(refined)}
    """.trimMargin()

    override fun emit(union: Union): String = """
    |@kotlinx.serialization.Serializable
    |${super.emit(union)}
    """.trimMargin()

}
