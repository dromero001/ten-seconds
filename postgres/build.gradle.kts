plugins {
    id("java-module")
    `java-test-fixtures`
}

dependencies {
    api(project(":bank"))
    api(project(":clearing"))
    api(project(":fraud"))
    api(project(":iso20022"))
    implementation(platform(libs.spring.boot.dependencies))
    implementation("org.flywaydb:flyway-core")
    runtimeOnly("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")

    testImplementation(testFixtures(project(":fraud")))
    testFixturesImplementation(platform(libs.spring.boot.dependencies))
    testFixturesImplementation("com.zaxxer:HikariCP")
    testFixturesApi(platform(libs.embedded.postgres.binaries.bom))
    testFixturesApi(libs.embedded.postgres)
}
