plugins {
    id("fabric-loom")
}

version = "0.1.0-alpha.1"
base.archivesName.set("jonacraft-building")

loom {
    mixin {
        // The Mixin annotation processor validates every target against the mapped jar and writes this refmap.
        defaultRefmapName.set("jonacraft_building.refmap.json")
    }
    runs {
        // Headless smoke test of this module: shares the ignored run directory of the dev candidate.
        named("server") { runDir("../candidate/run") }
    }
}

dependencies {
    minecraft("com.mojang:minecraft:${property("minecraft_version")}")
    mappings(loom.officialMojangMappings())
    modImplementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    modImplementation("net.fabricmc.fabric-api:fabric-api:${property("fabric_api_version")}")
    // No compile dependency on other JonaCraft modules. `-PwithFurniture` only puts the furniture module on the
    // development runtime classpath so a headless test can put objects on its side tables.
    if (providers.gradleProperty("withFurniture").isPresent) {
        runtimeOnly(project(mapOf("path" to ":furniture", "configuration" to "namedElements")))
    }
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

// Lets a headless smoke test feed console commands to the dedicated server.
tasks.named<JavaExec>("runServer") {
    standardInput = System.`in`
}

val buildingSelfTest by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Runs dependency-free support-shape logic, config and resource self-tests (does not start Minecraft)."
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("io.github.codingjona.jonacraft.building.BuildingSelfTest")
}

tasks.check { dependsOn(buildingSelfTest) }
