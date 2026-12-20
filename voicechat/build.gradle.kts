plugins {
    id("fabric-loom")
}
version = "0.1.0-alpha.1"
base.archivesName.set("jonacraft-voicechat")
repositories {
    // Official repository of Simple Voice Chat; only its API group may be resolved from it.
    exclusiveContent {
        forRepository { maven("https://maven.maxhenkel.de/repository/public") { name = "henkelmaxPublic" } }
        filter { includeGroup("de.maxhenkel.voicechat") }
    }
}
dependencies {
    minecraft("com.mojang:minecraft:${property("minecraft_version")}")
    mappings(loom.officialMojangMappings())
    modImplementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    modImplementation("net.fabricmc.fabric-api:fabric-api:${property("fabric_api_version")}")
    implementation(project(path = ":wildlife", configuration = "namedElements"))
    // Compile-time only: the API is neither bundled nor put on the runtime classpath (all rights reserved upstream).
    compileOnly("de.maxhenkel.voicechat:voicechat-api:2.5.27")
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
val voicechatSelfTest by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Runs deterministic voice-level tests (pure logic, no Minecraft or voice chat classes)."
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("io.github.codingjona.jonacraft.voicechat.VoicechatSelfTest")
}
tasks.check { dependsOn(voicechatSelfTest) }
