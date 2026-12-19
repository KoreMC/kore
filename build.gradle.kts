import java.util.zip.ZipFile

plugins {
    kotlin("jvm") version "2.4.20"
    kotlin("plugin.serialization") version "2.4.20"
    application
}

group = "org.koremc"
// The release being worked towards, a snapshot until it's out. After each release this moves on to the next one's snapshot.
version = "0.4.0-SNAPSHOT"

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(kotlin("test"))

    // Netty (Handles the TCP HTTP Signaling and the UDP WebRTC traffic)
    implementation("io.netty:netty-all:4.1.101.Final")

    // Kotlinx Serialization (To parse the NetherNet HTTP JSON handshakes and the vanilla data)
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")

    // Cloudburst NBT (Reads the vanilla data files, and writes NBT for packets and block state hashes)
    implementation("org.cloudburstmc:nbt:3.0.5.Final")

    // LevelDB as the game stores worlds, with Mojang's compression, for saving and loading them.
    // The uber jar carries its API and its own copy of Guava, which it needs and doesn't declare.
    implementation("com.hivemc.leveldb:leveldb:1.1.0:uber")

    // libdeflate, which compresses every batch several times faster than the JDK's zlib, for the same DEFLATE
    implementation("com.fulcrumgenomics:jlibdeflate:1.27.0")

    // Logback for clean server console logging
    implementation("ch.qos.logback:logback-classic:1.4.14")

    // JLine, so commands typed at the console keep their own line below what the server logs
    implementation("org.jline:jline:3.30.17")

    // GraalJS, which runs plugins: modern JavaScript, sandboxed from the server, in pure Java
    implementation("org.graalvm.polyglot:polyglot:25.6.5.1")
    implementation("org.graalvm.polyglot:js-community:25.6.5.1")
}

kotlin {
    jvmToolchain(25)
}

// The tools for updating Kore to a new release, run with Gradle and kept out of the server's jar. They use Kore's own code, internals included.
val tools: SourceSet = sourceSets.create("tools") {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}
configurations[tools.implementationConfigurationName].extendsFrom(configurations.implementation.get())
configurations[tools.runtimeOnlyConfigurationName].extendsFrom(configurations.runtimeOnly.get())
kotlin.target.compilations.getByName("tools").associateWith(kotlin.target.compilations.getByName("main"))

// The tests check the tools as well.
sourceSets.test {
    compileClasspath += tools.output
    runtimeClasspath += tools.output
}
kotlin.target.compilations.getByName("test").associateWith(kotlin.target.compilations.getByName("tools"))

/** A tool from src/tools, run in the project's directory with what follows --args. */
fun tool(name: String, main: String, what: String) = tasks.register<JavaExec>(name) {
    group = "kore tools"
    description = what
    classpath = tools.runtimeClasspath
    mainClass = "org.koremc.tools.${main}Kt"
    workingDir = projectDir
}

// Kore's benchmarks, from the tests' sources, which share their harness: --args="chunks ticks transport", or any of them.
tasks.register<JavaExec>("bench") {
    group = "kore tools"
    description = "Times sending chunks, ticking with players and mobs, and NetherNet: --args=\"chunks\""
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "org.koremc.bench.BenchKt"
    workingDir = projectDir
    maxHeapSize = "4g"
    // libdeflate's native code, which the jar's manifest allows the same way.
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    // -PbenchProfile=file.jfr records a profile of the run with Java Flight Recorder.
    providers.gradleProperty("benchProfile").orNull?.let { jvmArgs("-XX:StartFlightRecording=filename=$it,settings=profile") }
}

tool("packetGen", "PacketGen", "Generates a class for every packet Mojang's protocol docs lay out fully, and every packet's ID: --args=\"26.70/protocol_docs/metadata\"")
tool("protocolDiff", "ProtocolDiff", "Shows how the packets Kore speaks change between two tags of Mojang's protocol docs: --args=\"v1.26.66 v1.26.70\"")
tool("serverInfo", "ServerInfo", "Asks a server on the local network, as Mojang's dedicated server, its name, protocol and version: --args=\"127.0.0.1\"")
tool("blockPalette", "BlockPalette", "Builds the block palette from Mojang's block list for a tag of bedrock-samples, and compares it with data/: --args=\"v1.26.70.2 [--samples=path] [--write]\"")
tool("voxelShapes", "VoxelShapeData", "Builds data/voxel_shapes.json, the collision shapes blocks name, from bedrock-samples at a tag, or a download of it: --args=\"v1.26.70.26-preview [--samples=path] [--write]\"")
tool("blockProbe", "BlockProbe", "Probes the block states AllayMC's data doesn't name with Mojang's dedicated server: --args=\"--server=26.70/bedrock_server [--module=2.13.0-beta] [--write]\"")

application {
    mainClass = "org.koremc.MainKt"
}

/**
 * Every library's services, as META-INF/services lists them, each file
 * merged across the libraries: a jar of everything keeps one of each file,
 * and GraalJS finds JavaScript, and the regular expressions it runs on, by
 * services of the same name in different jars.
 */
val mergeServices = tasks.register("mergeServices") {
    val jars = configurations.runtimeClasspath.map { files -> files.filter { it.name.endsWith(".jar") } }
    inputs.files(jars)
    val output = layout.buildDirectory.dir("merged-services")
    outputs.dir(output)
    doLast {
        val merged = sortedMapOf<String, LinkedHashSet<String>>()
        for (jar in jars.get()) {
            ZipFile(jar).use { zip ->
                for (entry in zip.entries()) {
                    if (entry.isDirectory || !entry.name.startsWith("META-INF/services/")) continue
                    val lines = zip.getInputStream(entry).bufferedReader().readLines().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }
                    merged.getOrPut(entry.name) { LinkedHashSet() } += lines
                }
            }
        }
        val root = output.get().asFile
        root.deleteRecursively()
        for ((name, lines) in merged) root.resolve(name).apply { parentFile.mkdirs() }.writeText(lines.joinToString("\n", postfix = "\n"))
    }
}

// The jar is the whole server: Kore, what it runs on, and the game data from data/, to run with java -jar wherever it's put.
tasks.jar {
    // The console reaches the terminal through native code, which Java asks the jar to allow.
    // GraalJS's jars hold classes for newer Javas apart, which only a multi-release jar reads.
    manifest {
        attributes("Main-Class" to application.mainClass, "Implementation-Version" to version, "Enable-Native-Access" to "ALL-UNNAMED", "Multi-Release" to "true")
    }
    dependsOn(mergeServices)
    // The services merged first, so they win over each jar's own.
    from(mergeServices)
    from(configurations.runtimeClasspath.map { files -> files.filter { it.isDirectory || it.name.endsWith(".jar") }.map { if (it.isDirectory) it else zipTree(it) } })
    from("data") { into("data") }
    // A signed library's signatures don't hold for a jar of everything.
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

tasks.test {
    // libdeflate's native code, which the jar's manifest allows the same way.
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    useJUnitPlatform()

    // Some tests check against the game data in data/, so they rerun when it changes. Without it, they're skipped.
    inputs.files(fileTree("data")).withPropertyName("gameData").withPathSensitivity(PathSensitivity.RELATIVE)
}

// The console reads commands from the server's input, which Gradle passes on only if asked.
tasks.named<JavaExec>("run") {
    standardInput = System.`in`
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}
