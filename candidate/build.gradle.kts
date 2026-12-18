// Development-only aggregate: runs all JonaCraft jonaCraftModules together and collects their JARs.
// It ships no code of its own and is not a release artifact.
plugins {
    id("fabric-loom")
}
version = "0.1.0-dev.3"
base.archivesName.set("jonacraft-dev-candidate")
val jonaCraftModules = listOf(":core", ":terra", ":industry", ":wildlife", ":atmosphere")
// Optional third-party companion mods for the local development client only (never bundled, never in CI):
// enable with -Pcompanions. Sound Physics Remastered is GPL-3.0-only and is fetched from Modrinth.
val companions = providers.gradleProperty("companions").isPresent
repositories {
    if (companions) {
        exclusiveContent {
            forRepository { maven("https://api.modrinth.com/maven") { name = "Modrinth" } }
            filter { includeGroup("maven.modrinth") }
        }
    }
}
dependencies {
    if (companions) {
        modLocalRuntime("maven.modrinth:sound-physics-remastered:fabric-1.21.1-1.5.5")
    }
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
