import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

plugins {
    java
    id("com.gradleup.shadow") version "9.3.0"
}

repositories { mavenCentral() }

// LWJGL 2 und 3 teilen sich Klassennamen, deshalb ein eigenes Source-Set für LWJGL 2.
val lwjgl2: SourceSet by sourceSets.creating { compileClasspath += sourceSets.main.get().output }
val dev: SourceSet by sourceSets.creating { compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath }

dependencies {
    implementation("org.ow2.asm:asm-tree:9.10.1")
    compileOnly("org.lwjgl:lwjgl-glfw:3.3.3")
    compileOnly("org.lwjgl:lwjgl-opengl:3.3.3")
    compileOnly("org.lwjgl:lwjgl-sdl:3.4.3") { isTransitive = false }
    compileOnly("org.lwjgl:lwjgl:3.3.3")
    "lwjgl2CompileOnly"("org.lwjgl.lwjgl:lwjgl:2.9.3")
}

// Java 8 Bytecode: dieselbe Datei läuft von Minecraft 1.0 (Java 8) bis 26.x (Java 25).
tasks.withType<JavaCompile> { options.release.set(8); options.encoding = "UTF-8"; options.compilerArgs.add("-Xlint:-options") }

// Zwei Dateien: flint.jar startet nur, flint-core.jar kommt in den Boot-Klassenlader.
// Läge der Kern in flint.jar (= Klassenpfad), würde Fabric ihn als "nicht freigegeben" sperren.
fun ShadowJar.core(name: String) {
    archiveFileName.set(name)
    from(lwjgl2.output)
    relocate("org.objectweb.asm", "flint.asm")
    exclude("module-info.class", "META-INF/versions/**", "flint/Agent.class")
}
fun Jar.starter(name: String) {
    archiveFileName.set(name)
    from(sourceSets.main.get().output) { include("flint/Agent.class") }
    manifest { attributes("Premain-Class" to "flint.Agent") }
}
tasks.shadowJar { core("flint-core.jar") }
val starterJar by tasks.registering(Jar::class) { starter("flint.jar") }
// mit Fernsteuerung für automatische Tests, wird nicht ausgeliefert
val devJar by tasks.registering(ShadowJar::class) {
    configurations = listOf(project.configurations.runtimeClasspath.get())
    from(sourceSets.main.get().output, dev.output); core("flint-dev-core.jar")
}
val devStarterJar by tasks.registering(Jar::class) { starter("flint-dev.jar") }
tasks.jar { enabled = false }
tasks.assemble { dependsOn(tasks.shadowJar, starterJar, devJar, devStarterJar) }
