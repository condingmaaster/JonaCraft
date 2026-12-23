// Development-only aggregate: runs all JonaCraft jonaCraftModules together and collects their JARs.
// It ships no code of its own and is not a release artifact.
plugins {
    id("fabric-loom")
}
version = "0.1.0-dev.5"
base.archivesName.set("jonacraft-dev-candidate")
val jonaCraftModules = listOf(":core", ":terra", ":industry", ":wildlife", ":atmosphere", ":voicechat", ":visuals", ":furniture", ":building", ":combat", ":survival", ":ascension", ":automation")
dependencies {
    minecraft("com.mojang:minecraft:${property("minecraft_version")}")
    mappings(loom.officialMojangMappings())
    modImplementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    modImplementation("net.fabricmc.fabric-api:fabric-api:${property("fabric_api_version")}")
    for (module in jonaCraftModules) {
        add("implementation", project(mapOf("path" to module, "configuration" to "namedElements")))
    }
}
java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}
// In-game tests (dev only): ./gradlew :candidate:runGametest starts a headless server with the tests of
// src/main/java and writes a JUnit report to build/gametest/junit.xml; the exit code is non-zero on a failure.
loom {
    runs {
        create("gametest") {
            inherit(getByName("server"))
            name("Game Test")
            vmArg("-Dfabric-api.gametest")
            vmArg("-Dfabric-api.gametest.report-file=${layout.buildDirectory.get().asFile}/gametest/junit.xml")
            runDir("build/gametest/run")
        }
    }
}
tasks.register("prepareGametestRun") {
    doLast {
        val run = layout.buildDirectory.dir("gametest/run").get().asFile
        run.mkdirs()
        File(run, "eula.txt").writeText("eula=true\n")
    }
}
tasks.matching { it.name == "runGametest" }.configureEach { dependsOn("prepareGametestRun") }
// Lets a headless smoke test feed console commands to the dedicated server.
tasks.named<JavaExec>("runServer") {
    standardInput = System.`in`
}
val assembleCandidate by tasks.registering(Copy::class) {
    group = "build"
    description = "Collects the remapped module JARs and the developer notes into build/dev-candidate."
    jonaCraftModules.forEach { from(project(it).tasks.named("remapJar")) }
    from("README.md")
    into(layout.buildDirectory.dir("dev-candidate"))
}
tasks.build { dependsOn(assembleCandidate) }
