plugins {
    id("java-module")
}

dependencies {
    testImplementation(project(":bank"))
    testImplementation(project(":clearing"))
    testImplementation(project(":postgres"))
    testImplementation(testFixtures(project(":postgres")))
}
