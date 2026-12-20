plugins {
    id("fabric-loom")
}

version = "0.1.0-alpha.1"
base.archivesName.set("jonacraft-survival")

loom {
    mixin {
        // The Mixin annotation processor validates every target against the mapped jar and writes this refmap.
        defaultRefmapName.set("jonacraft_survival.refmap.json")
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
    // Optional: only the stamina capability class (rules/CoreStaminaHook) touches Core, and it is loaded only when
    // jonacraft_core is installed. Survival runs without Core; then combat simply sees no stamina modifier.
    compileOnly(project(path = ":core", configuration = "namedElements"))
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

val survivalSelfTest by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Runs dependency-free thirst, temperature, food variety, rest, config and resource self-tests (does not start Minecraft)."
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("io.github.codingjona.jonacraft.survival.SurvivalSelfTest")
}

tasks.check { dependsOn(survivalSelfTest) }
