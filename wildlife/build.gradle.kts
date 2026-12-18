plugins {
    java
}
version = "0.1.0-alpha.1"
base.archivesName.set("jonacraft-wildlife-logic")
java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}
tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
    options.encoding = "UTF-8"
}
val wildlifeSelfTest by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Runs deterministic wildlife decision tests (pure logic, not Minecraft entities)."
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("io.github.codingjona.jonacraft.wildlife.WildlifeSelfTest")
}
tasks.check { dependsOn(wildlifeSelfTest) }
