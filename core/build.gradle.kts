plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(17)
}

tasks.register<JavaExec>("runTests") {
    group = "verification"
    description = "Runs the lightweight core test harness."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("org.supersimpledaydream.core.TestMainKt")
}
