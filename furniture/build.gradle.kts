plugins {
    id("fabric-loom")
}
version = "0.1.0-alpha.1"
base.archivesName.set("jonacraft-furniture")
dependencies {
    minecraft("com.mojang:minecraft:${property("minecraft_version")}")
    mappings(loom.officialMojangMappings())
    modImplementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    modImplementation("net.fabricmc.fabric-api:fabric-api:${property("fabric_api_version")}")
    // No compile dependency on other JonaCraft modules. `-PwithIndustry` only puts Core and Industry on the
    // development runtime classpath so a headless test can exercise the guarded sawdust and sawing recipes.
    if (providers.gradleProperty("withIndustry").isPresent) {
        runtimeOnly(project(mapOf("path" to ":core", "configuration" to "namedElements")))
        runtimeOnly(project(mapOf("path" to ":industry", "configuration" to "namedElements")))
    }
}
loom {
    runs {
        // Headless smoke test of this module: shares the ignored run directory of the dev candidate.
        named("server") { runDir("../candidate/run") }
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
val furnitureSelfTest by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Runs dependency-free shape logic and resource consistency self-tests (does not start Minecraft)."
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("io.github.codingjona.jonacraft.furniture.FurnitureSelfTest")
}
tasks.check { dependsOn(furnitureSelfTest) }
