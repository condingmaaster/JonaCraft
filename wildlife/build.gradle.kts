plugins {
    id("fabric-loom")
}
version = "0.1.0-alpha.1"
base.archivesName.set("jonacraft-wildlife")
loom {
    // Checked by Loom against the mapped game jar at build time; exposes Mob.goalSelector to the wolf adapter.
    accessWidenerPath.set(file("src/main/resources/jonacraft_wildlife.accesswidener"))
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
val wildlifeSelfTest by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Runs deterministic wildlife decision tests (pure logic, not Minecraft entities)."
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("io.github.codingjona.jonacraft.wildlife.WildlifeSelfTest")
}
tasks.check { dependsOn(wildlifeSelfTest) }
