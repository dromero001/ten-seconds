plugins {
    id("java-module")
    `java-test-fixtures`
}

dependencies {
    api(project(":domain"))

    // the contract every store of the history and the decisions must keep, for this module's tests and for PostgreSQL's
    testFixturesApi(platform(libs.spring.boot.dependencies))
    testFixturesApi("org.junit.jupiter:junit-jupiter")
    testFixturesApi("org.assertj:assertj-core")
}

tasks.test {
    // the figures they give are checked, wherever the tests are run from
    inputs.files("../docs/FRAUD.md", "../docs/es/FRAUD.md")
    systemProperty("docs", rootDir.resolve("docs").absolutePath)
}
