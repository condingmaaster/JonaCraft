plugins {
    id("fabric-loom")
}

version = "0.1.0-alpha.1"
base.archivesName.set("jonacraft-visuals")

loom {
    mixin {
        // Loom adds the Mixin annotation processor. It validates every injection target against
        // the mapped Minecraft jar at compile time and writes this refmap into the jar.
        defaultRefmapName.set("jonacraft_visuals.refmap.json")
    }
}

dependencies {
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

val visualsSelfTest by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Runs dependency-free config/transform arithmetic and mod metadata self-tests (does not start Minecraft)."
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("io.github.codingjona.jonacraft.visuals.VisualsSelfTest")
}

tasks.check { dependsOn(visualsSelfTest) }
