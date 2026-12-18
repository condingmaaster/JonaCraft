plugins {
    java
}
version = "0.1.0-alpha.1"
base.archivesName.set("jonacraft-terra-preview")
dependencies {
    implementation(project(path = ":core", configuration = "namedElements"))
}
java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}
tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
    options.encoding = "UTF-8"
}
val terrainSelfTest by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Runs deterministic preview sampler tests (not Minecraft world generation)."
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("io.github.codingjona.jonacraft.terra.TerrainSelfTest")
}
val biomeSelfTest by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Runs deterministic biome selection tests (not Minecraft biome registration)."
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("io.github.codingjona.jonacraft.terra.BiomeSelfTest")
}
tasks.check { dependsOn(terrainSelfTest, biomeSelfTest) }
