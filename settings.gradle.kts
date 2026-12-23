pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/")
        gradlePluginPortal()
        mavenCentral()
    }
}
rootProject.name = "JonaCraft"
include("core")
include(":core-example")
project(":core-example").projectDir = file("examples/core-bridge")
include("terra")
include("wildlife")
include("industry")
include("candidate")
include("atmosphere")
include("voicechat")
include("visuals")
include("furniture")
include("building")
include("combat")
include("survival")
include("ascension")
include("automation")
