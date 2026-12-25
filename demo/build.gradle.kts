plugins {
    id("java-module")
    application
}

dependencies {
    implementation(project(":apps"))
    implementation(testFixtures(project(":apps")))
    implementation(testFixtures(project(":postgres")))
    implementation(platform(libs.spring.boot.dependencies))
    implementation("org.springframework.boot:spring-boot")
}

application {
    mainClass = "io.github.dromero001.tenseconds.demo.Demo"
}
