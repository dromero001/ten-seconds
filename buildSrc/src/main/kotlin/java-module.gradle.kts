plugins {
    `java-library`
    jacoco
}

group = "io.github.dromero001.tenseconds"

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

// the version catalogue is not generated for buildSrc's own scripts: it is looked up by name
val libs = the<VersionCatalogsExtension>().named("libs")

dependencies {
    // Spring Boot's list of versions that work together; the core modules use only its test libraries
    testImplementation(platform(libs.findLibrary("spring-boot-dependencies").get()))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("org.assertj:assertj-core")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

tasks.test {
    useJUnitPlatform()
    finalizedBy(tasks.jacocoTestReport)
}
