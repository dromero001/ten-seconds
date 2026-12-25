import com.github.gradle.node.npm.task.NpmTask

plugins {
    java
    alias(libs.plugins.node)
}

repositories {
    mavenCentral()
}

// Node comes with the build: whoever tries the project needs only Java
node {
    download = true
    version = "26.15.1"
    npmInstallCommand = "ci" // exactly what package-lock.json says, and the lockfile is never rewritten
}

val sources = files("src", "package.json", "package-lock.json", "angular.json", "tsconfig.json", "tsconfig.app.json", "tsconfig.spec.json")

val npmBuild = tasks.register<NpmTask>("npmBuild") {
    dependsOn(tasks.npmInstall)
    args = listOf("run", "build")
    inputs.files(sources)
    outputs.dir("dist")
}

val npmTest = tasks.register<NpmTask>("npmTest") {
    dependsOn(tasks.npmInstall)
    args = listOf("test")
    inputs.files(sources)
    val done = layout.buildDirectory.file("npmTest.txt")
    outputs.file(done)
    doLast { done.get().asFile.writeText("passed") }
}

// a jar with the page inside, for the bank to serve
tasks.processResources {
    from(npmBuild) {
        include("browser/**")
        eachFile { path = path.replaceFirst("browser/", "web/") }
        includeEmptyDirs = false
    }
}

tasks.check { dependsOn(npmTest) }
