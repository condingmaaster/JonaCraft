plugins {
    id("fabric-loom")
}
version = property("core_version").toString()
base.archivesName.set("jonacraft-core")
loom {
    mixin {
        // Measuring hooks behind /jonacraft perf; Loom validates the targets and writes this refmap.
        defaultRefmapName.set("jonacraft_core.refmap.json")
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
val coreSelfTest by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Runs dependency-free Core self-tests."
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("io.github.codingjona.jonacraft.core.CoreSelfTest")
}
tasks.check { dependsOn(coreSelfTest) }
