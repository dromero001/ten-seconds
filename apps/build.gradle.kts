plugins {
    id("java-module")
    `java-test-fixtures`
    application
}

dependencies {
    api(project(":postgres"))
    implementation(platform(libs.spring.boot.dependencies))
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-kafka")
    implementation("org.springframework.boot:spring-boot-starter-security")

    runtimeOnly(project(":web"))

    testFixturesImplementation(platform(libs.spring.boot.dependencies))
    testFixturesImplementation("org.springframework.kafka:spring-kafka-test")
    testImplementation(testFixtures(project(":postgres")))
    // reads every module's classes and checks that the core knows nothing of how it is run
    testImplementation(libs.archunit)
}

application {
    mainClass = "io.github.dromero001.tenseconds.apps.bank.BankApplication"
}

// Spring reads the names of parameters and record components
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-parameters")
}

tasks.test {
    // the page's texts are checked against what the bank can say, wherever the tests are run from
    inputs.file("../web/src/app/texts/es.ts")
    systemProperty("texts", rootDir.resolve("web/src/app/texts").absolutePath)
}
