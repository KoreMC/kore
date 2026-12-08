package org.koremc.tools

import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

/** Where the tools keep what they fetch from Mojang, rebuilt as needed after a clean. */
internal val cacheDirectory = File("build/mojang")

/**
 * A clone of one of Mojang's repositories on GitHub, read at any of its
 * tags without checking one out. It's cloned the first time and fetched
 * each time after, so a tag Mojang pushed minutes ago is there.
 */
internal class MojangRepository(val name: String, private val directory: File = File(cacheDirectory, name)) {
    fun update() {
        if (File(directory, "HEAD").isFile) git("fetch", "--quiet", "--tags", "--force", "origin")
        else {
            directory.parentFile.mkdirs()
            run(listOf("git", "clone", "--quiet", "--bare", "https://github.com/Mojang/$name.git", directory.path))
        }
    }

    /** The tags, oldest first. */
    fun tags(): List<String> = git("tag", "--sort=creatordate").lines().filter(String::isNotBlank)

    /** The paths of the files under [folder] at [tag]. */
    fun files(tag: String, folder: String): List<String> =
        git("ls-tree", "-r", "--name-only", tag, "--", folder).lines().filter(String::isNotBlank)

    /** The text of each of [paths] at [tag], one git process for all of them; a path not there is left out. */
    fun read(tag: String, paths: List<String>): Map<String, String> {
        if (paths.isEmpty()) return emptyMap()
        val process = ProcessBuilder("git", "-C", directory.path, "cat-file", "--batch").start()
        // Asked from another thread, as git stops reading once its answers fill the pipe.
        Thread { process.outputStream.bufferedWriter().use { input -> paths.forEach { input.write("$tag:$it\n") } } }.start()
        val output = process.inputStream.buffered()
        val texts = mutableMapOf<String, String>()
        for (path in paths) {
            val header = output.readLine()
            if (header.endsWith(" missing")) continue
            val size = header.substringAfterLast(' ').toInt()
            texts[path] = String(output.readNBytes(size), Charsets.UTF_8)
            output.read() // The newline after the object
        }
        check(process.waitFor() == 0) { "git cat-file failed in $directory" }
        return texts
    }

    private fun git(vararg args: String) = run(listOf("git", "-C", directory.path) + args)
}

private fun java.io.InputStream.readLine(): String {
    val line = ByteArrayOutputStream()
    while (true) {
        val byte = read()
        check(byte >= 0) { "git ended early" }
        if (byte == '\n'.code) return line.toString(Charsets.UTF_8)
        line.write(byte)
    }
}

private fun run(command: List<String>): String {
    val process = ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT).start()
    val output = process.inputStream.bufferedReader().readText()
    check(process.waitFor() == 0) { "${command.joinToString(" ")} failed" }
    return output
}

/**
 * One file of Mojang's `bedrock-samples` at [tag], fetched on its own:
 * the repository holds every vanilla pack and is far too big to clone for
 * the few files the tools read. Each is kept in [cacheDirectory], as a
 * tag's files never change.
 */
internal fun bedrockSample(tag: String, path: String): String {
    val cached = File(cacheDirectory, "bedrock-samples/$tag/$path")
    if (cached.isFile) return cached.readText()
    val request = HttpRequest.newBuilder(URI("https://raw.githubusercontent.com/Mojang/bedrock-samples/$tag/$path")).build()
    val response = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build().send(request, HttpResponse.BodyHandlers.ofString())
    check(response.statusCode() == 200) { "bedrock-samples has no $path at $tag (HTTP ${response.statusCode()}); its tags are at https://github.com/Mojang/bedrock-samples/tags" }
    cached.parentFile.mkdirs()
    cached.writeText(response.body())
    return response.body()
}
