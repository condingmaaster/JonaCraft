plugins {
    id("fabric-loom")
}
version = "0.1.0-alpha.1"
base.archivesName.set("jonacraft-terra")
loom {
    mixin {
        // Loom adds the Mixin annotation processor; it validates the injection target against the mapped
        // Minecraft jar at compile time and writes this refmap into the jar.
        defaultRefmapName.set("jonacraft_terra.refmap.json")
    }
}
dependencies {
    implementation(project(path = ":core", configuration = "namedElements"))
    minecraft("com.mojang:minecraft:${property("minecraft_version")}")
    mappings(loom.officialMojangMappings())
    modImplementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    modImplementation("net.fabricmc.fabric-api:fabric-api:${property("fabric_api_version")}")
}
java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
    withSourcesJar()
}
tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
    options.encoding = "UTF-8"
}
tasks.processResources {
    inputs.property("version", project.version)
    filesMatching("fabric.mod.json") {
        expand("version" to project.version)
    }
}
tasks.jar {
    from(rootProject.file("LICENSE")) { rename { "LICENSE_JonaCraft" } }
}
// Self-tests are plain main classes; none of them starts Minecraft.
fun selfTest(name: String, main: String, text: String) = tasks.register<JavaExec>(name) {
    group = "verification"
    description = text
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("io.github.codingjona.jonacraft.terra.$main")
}
val terrainSelfTest = selfTest("terrainSelfTest", "TerrainSelfTest",
    "Runs deterministic preview sampler tests (not Minecraft world generation).")
val biomeSelfTest = selfTest("biomeSelfTest", "BiomeSelfTest",
    "Runs deterministic biome selection tests (not Minecraft biome registration).")
val worldgenDataSelfTest = selfTest("worldgenDataSelfTest", "WorldgenDataSelfTest",
    "Parses the bundled worldgen and lang JSON and checks its structure (the game is not launched).")
val streamSelfTest = selfTest("streamSelfTest", "StreamSelfTest",
    "Runs the mountain stream planner on synthetic terrain (not Minecraft world generation).")
val crystalGrottoSelfTest = selfTest("crystalGrottoSelfTest", "CrystalGrottoSelfTest",
    "Checks that the citrine grotto rule reads and writes only its own chunk (not Minecraft world generation).")
tasks.check { dependsOn(terrainSelfTest, biomeSelfTest, worldgenDataSelfTest, streamSelfTest, crystalGrottoSelfTest) }
