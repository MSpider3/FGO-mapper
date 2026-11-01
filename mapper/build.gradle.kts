import org.gradle.api.attributes.java.TargetJvmVersion
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Pure JVM so all mapper decisions are unit-testable without a device (ADR-006).
// Same shape as :libautomata and :scripts: JDK 21 toolchain and Java 11 bytecode come from the
// root build; only the test compilation targets 17 because JUnit 6 ships Java 17 bytecode.
plugins {
    id("java-library")
    id("kotlin")
}

dependencies {
    // Tree API only (no serialization plugin): keymap JSON is validated by hand for path-precise errors.
    implementation(libs.kotlinx.serialization.json)
    // FGA locations, templates and ImageMatcher: refs and screen checks resolve through them (S2).
    api(project(":scripts"))

    testImplementation(platform(libs.junit.bom)) {
        because("kotlin-test comes with conflicting junit versions")
    }
    testImplementation(libs.kotlin.test)
}

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

tasks.test {
    useJUnitPlatform()
}

tasks.compileTestKotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// Kotlin refuses to compile when the paired Java task disagrees, even with no Java test sources.
tasks.compileTestJava {
    sourceCompatibility = JavaVersion.VERSION_17.toString()
    targetCompatibility = JavaVersion.VERSION_17.toString()
    options.release.set(17)
}

listOf(configurations.testCompileClasspath, configurations.testRuntimeClasspath).forEach { config ->
    config.configure {
        attributes {
            attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, 17)
        }
    }
}
