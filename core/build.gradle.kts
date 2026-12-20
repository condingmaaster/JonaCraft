import java.io.ByteArrayOutputStream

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

val settingsSelfTest by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Runs the dependency-free settings registry, properties editor and layout self-tests."
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("io.github.codingjona.jonacraft.core.SettingsSelfTest")
}
tasks.check { dependsOn(settingsSelfTest) }

// Mod Menu (optional, MIT) is not a dependency: a tiny signature stub in its own source set is compiled against
// only, never packaged (docs/design/SETTINGS.md). The real classes come from Mod Menu at runtime.
val modmenuStub: SourceSet by sourceSets.creating
// The stub sees the same Minecraft classes as main; main sees the stub only on the javac classpath (not through a
// configuration, which would make the two classpaths depend on each other).
configurations["modmenuStubCompileOnly"].extendsFrom(configurations["compileClasspath"])
tasks.compileJava {
    dependsOn(tasks.named("modmenuStubClasses"))
    classpath += modmenuStub.output
}

// Fails the build if any Mod Menu class ended up in a JAR of this module.
val checkNoModMenuInJar by tasks.registering {
    group = "verification"
    description = "Fails if com/terraformersmc classes are in the built Core JARs."
    val jars = listOf(tasks.jar, tasks.remapJar)
    dependsOn(jars)
    val files = jars.map { it.flatMap { task -> task.archiveFile } }
    doLast {
        for (provider in files) {
            val jar = provider.get().asFile
            zipTree(jar).visit {
                if (this.path.replace('\\', '/').startsWith("com/terraformersmc")) {
                    throw GradleException("Mod Menu class " + this.path + " found in " + jar.name)
                }
            }
        }
    }
}
tasks.check { dependsOn(checkNoModMenuInJar) }

// Compares the stub's public signatures with the real Mod Menu JAR: -PmodmenuJar=/path/modmenu-11.0.5.jar
// (the file is only read). The real JAR uses intermediary names; the one Minecraft type involved is mapped here.
val checkModMenuStub by tasks.registering {
    group = "verification"
    description = "Compares the Mod Menu signature stub with a real Mod Menu JAR (-PmodmenuJar=path)."
    dependsOn(tasks.named("modmenuStubClasses"))
    val jarPath = providers.gradleProperty("modmenuJar")
    val stubClasses = modmenuStub.output.classesDirs
    onlyIf { jarPath.isPresent }
    doLast {
        val javap = File(System.getProperty("java.home"), "bin/javap").absolutePath
        val classes = listOf("com.terraformersmc.modmenu.api.ModMenuApi", "com.terraformersmc.modmenu.api.ConfigScreenFactory")
        fun signatures(classpath: String): Set<String> {
            val out = ByteArrayOutputStream()
            val result = project.exec {
                commandLine(listOf(javap, "-public", "-cp", classpath) + classes)
                standardOutput = out
            }
            result.assertNormalExitValue()
            return out.toString().lines().map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("Compiled from") && it != "}" && !it.endsWith("{") }
                .map { it.replace("net.minecraft.class_437", "net.minecraft.client.gui.screens.Screen") }
                .toSet()
        }
        val real = signatures(jarPath.get())
        val stub = signatures(stubClasses.files.joinToString(File.pathSeparator) { it.absolutePath } +
            File.pathSeparator + configurations["modmenuStubCompileClasspath"].files.joinToString(File.pathSeparator))
        val missing = stub - real
        if (missing.isNotEmpty()) throw GradleException("Stub signatures not in the real Mod Menu jar: $missing")
        println("checkModMenuStub: ${stub.size} stub signatures all present in ${jarPath.get()}")
    }
}
tasks.check { dependsOn(checkModMenuStub) }
tasks.named<Jar>("sourcesJar") { exclude("com/terraformersmc/**") }
