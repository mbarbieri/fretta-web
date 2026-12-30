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

/** Mette in docs/app/core il codice Kotlin compilato, che GitHub Pages pubblica insieme alla pagina, e aggiorna l'elenco dei file del service worker. */
tasks.register<Sync>("publishWeb") {
    from(tasks.named("compileProductionExecutableKotlinJs")) { include("**/*.mjs") }
    into(rootProject.layout.projectDirectory.dir("docs/app/core"))
    val app = rootProject.layout.projectDirectory.dir("docs/app").asFile
    doLast {
        val files = app.walkTopDown().filter { it.isFile && it.name != "sw.js" && "licenze" !in it.path }.sorted()
        val entries = files.joinToString(",") { file ->
            val hash = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }.take(12)
            "\"${file.relativeTo(app).invariantSeparatorsPath}\":\"$hash\""
        }
        val worker = app.resolve("sw.js")
        worker.writeText(worker.readText().replace(Regex("const FILES = .*"), "const FILES = {$entries};"))
    }
    outputs.upToDateWhen { false }
}
