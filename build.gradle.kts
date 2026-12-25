plugins {
    base
}

/** Every document exists in English and in Spanish, with the same sections. */
val checkDocs = tasks.register("checkDocs") {
    val english = fileTree("docs") { include("**/*.md"); exclude("es/**", "private/**") }
    val spanish = fileTree("docs/es") { include("**/*.md") }
    val readme = file("README.md")
    val leeme = file("LEEME.md")
    inputs.files(english, spanish, readme, leeme)
    doLast {
        fun byPath(tree: ConfigurableFileTree) = tree.files.associateBy { it.relativeTo(tree.dir).invariantSeparatorsPath }
        fun sections(file: File) = file.readLines().filter { it.startsWith("#") }.map { it.takeWhile { c -> c == '#' } }
        val en = byPath(english) + ("README.md" to readme)
        val es = byPath(spanish) + ("README.md" to leeme)
        val problems = (en.keys - es.keys).map { "$it has no Spanish version" } +
            (es.keys - en.keys).map { "$it has no English version" } +
            en.keys.intersect(es.keys).filter { sections(en.getValue(it)) != sections(es.getValue(it)) }
                .map { "$it does not have the same sections in both languages" }
        if (problems.isNotEmpty()) throw GradleException(problems.joinToString("\n"))
    }
}

tasks.check { dependsOn(checkDocs) }
