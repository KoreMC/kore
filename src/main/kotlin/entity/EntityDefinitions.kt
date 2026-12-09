package org.koremc.entity

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText

private val log = LoggerFactory.getLogger(EntityDefinitions::class.java)

/** Entity files as the game reads them, with comments, and a comma after the last of a list. */
@OptIn(ExperimentalSerializationApi::class)
private val json = Json {
    allowComments = true
    allowTrailingComma = true
}

/** An entity file that couldn't be read, and why. */
data class EntityFileProblem(val file: String, val problem: String)

/**
 * Every entity Kore knows the definition of, by identifier: the game's own
 * first, then each behaviour pack's, a later one's taking the place of an
 * earlier one of the same identifier, as a pack's does the game's.
 */
class EntityDefinitions(definitions: List<EntityDefinition>, val problems: List<EntityFileProblem> = emptyList()) {
    private val byIdentifier = LinkedHashMap<String, EntityDefinition>().apply { for (definition in definitions) put(definition.identifier, definition) }

    /** In the order they were first read. */
    val all: Collection<EntityDefinition> get() = byIdentifier.values

    operator fun get(identifier: String): EntityDefinition? = byIdentifier[identifier.lowercase()]

    operator fun contains(identifier: String) = identifier.lowercase() in byIdentifier

    /** These, with [later] in place of any of the same identifier. */
    operator fun plus(later: EntityDefinitions) = EntityDefinitions(all + later.all, problems + later.problems)

    companion object {
        val NONE = EntityDefinitions(emptyList())

        /** Reads one entity file's text, named [file] for its problems. */
        fun parse(file: String, text: String): Result<EntityDefinition> =
            runCatching { json.parseToJsonElement(text) }.fold(
                onSuccess = { EntityDefinition.parse(it) },
                onFailure = { Result.failure(IllegalArgumentException("not JSON: ${it.message?.lineSequence()?.firstOrNull()}")) },
            ).onFailure { log.warn("Can't read the entity file {}: {}", file, it.message) }

        /**
         * Reads every `.json` file in [directory] and the folders in it, in
         * name order, as a pack's `entities` folder holds them. A file it
         * can't read is left out, and said why in [problems].
         */
        fun read(directory: Path): EntityDefinitions {
            val definitions = mutableListOf<EntityDefinition>()
            val problems = mutableListOf<EntityFileProblem>()
            fun walk(folder: Path) {
                for (entry in folder.listDirectoryEntries().sortedBy { it.name }) {
                    when {
                        entry.isDirectory() -> walk(entry)
                        entry.isRegularFile() && entry.extension == "json" -> parse(entry.toString(), entry.readText()).fold(
                            onSuccess = { definitions += it },
                            onFailure = { problems += EntityFileProblem(directory.relativize(entry).toString(), it.message ?: "unreadable") },
                        )
                    }
                }
            }
            walk(directory)
            return EntityDefinitions(definitions, problems)
        }

        /** Reads each of [directories] in turn, the game's first, a later one's entities taking the place of an earlier one's. */
        fun read(directories: List<Path>): EntityDefinitions = directories.fold(NONE) { all, directory -> all + read(directory) }
    }
}
