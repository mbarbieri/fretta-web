import java.security.MessageDigest

plugins { id("org.jetbrains.kotlin.multiplatform") }

kotlin {
    // La JVM serve solo ai test, che leggono le registrazioni.
    jvm {
        testRuns.all {
            executionTask.configure {
                val takes = rootProject.layout.projectDirectory.dir("recordings")
                inputs.dir(takes).withPathSensitivity(PathSensitivity.RELATIVE)
                systemProperty("recordings", takes.asFile.path)
                testLogging.showStandardStreams = true
            }
        }
    }
    js {
        outputModuleName = "core"
        browser()
        useEsModules()
        binaries.executable()
    }
    sourceSets { commonTest.dependencies { implementation(kotlin("test")) } }
}

/** Mette in docs/core il codice Kotlin compilato, che GitHub Pages pubblica insieme alla pagina, e aggiorna l'elenco dei file del service worker. */
tasks.register<Sync>("publishWeb") {
    from(tasks.named("compileProductionExecutableKotlinJs")) { include("**/*.mjs") }
    into(rootProject.layout.projectDirectory.dir("docs/core"))
    val docs = rootProject.layout.projectDirectory.dir("docs").asFile
    doLast {
        val files = docs.walkTopDown().filter { it.isFile && it.name !in setOf("sw.js", ".nojekyll", "CNAME") && "licenze" !in it.path }.sorted()
        val entries = files.joinToString(",") { file ->
            val hash = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }.take(12)
            "\"${file.relativeTo(docs).invariantSeparatorsPath}\":\"$hash\""
        }
        val worker = docs.resolve("sw.js")
        worker.writeText(worker.readText().replace(Regex("const FILES = .*"), "const FILES = {$entries};"))
    }
    outputs.upToDateWhen { false }
}
