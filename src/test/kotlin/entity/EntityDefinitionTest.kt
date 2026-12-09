package org.koremc.entity

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.koremc.registry.assumeGameData
import org.koremc.registry.gameData
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Answers filter tests by name from [answers], rolls [rolls] in turn, and keeps what the engine asks of it. */
private class Host(
    val answers: Map<String, Boolean> = emptyMap(),
    rolls: List<Float> = emptyList(),
) : EventHost {
    private val rolls = rolls.toMutableList()
    val responses = mutableListOf<String>()
    val triggers = mutableListOf<String>()

    override val random: Random = object : Random() {
        override fun nextBits(bitCount: Int) = 0
        override fun nextFloat() = if (this@Host.rolls.isEmpty()) 0f else this@Host.rolls.removeAt(0)
    }

    override fun test(test: FilterTest) = answers[test.name]

    override fun respond(response: Response) {
        responses += response.name
    }

    override fun trigger(trigger: Trigger) {
        triggers += "${trigger.target}:${trigger.event}"
    }
}

private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

private fun definition(text: String) = EntityDefinition.parse(json(text)).getOrThrow()

/** Entity definitions as the game reads and runs them, as Basalt ports them from Helix's. */
class EntityDefinitionTest {
    private val entity = definition(
        """
        {"format_version": "1.26.60", "minecraft:entity": {
          "description": {
            "identifier": "test:mob", "is_spawnable": true,
            "properties": {
              "test:mood": {"type": "enum", "values": ["calm", "angry"], "default": "calm"},
              "test:count": {"type": "int", "range": [0, 5], "default": 9},
              "test:on": {"type": "bool", "default": false}
            }
          },
          "components": {"minecraft:a": {"v": 0}, "minecraft:b": {}},
          "component_groups": {
            "g1": {"minecraft:a": {"v": 1}},
            "g2": {"minecraft:c": {}},
            "g3": {"minecraft:b": {}}
          },
          "events": {
            "minecraft:entity_spawned": {"add": {"component_groups": ["g1"]}},
            "seq": {"sequence": [
              {"filters": {"test": "yes"}, "add": {"component_groups": "g2"}},
              {"filters": {"test": "no"}, "add": {"component_groups": "g3"}},
              {"trigger": "other_event", "set_property": {"test:on": true, "test:mood": "angry"}}
            ]},
            "other_event": {"remove": {"component_groups": ["g1"]}, "play_sound": {"sound": "x"}},
            "rand": {"randomize": [
              {"weight": 1, "add": {"component_groups": ["g1"]}},
              {"weight": 3, "add": {"component_groups": ["g2"]}}
            ]},
            "first": {"first_valid": [
              {"filters": {"test": "no"}, "add": {"component_groups": ["g1"]}},
              {"filters": {"any_of": [{"test": "no"}, {"test": "yes"}]}, "add": {"component_groups": ["g3"]}}
            ]},
            "loop": {"trigger": "loop"},
            "both": {"randomize": [{"add": {"component_groups": ["g2"]}}], "add": {"component_groups": ["g3"]}},
            "far": {"trigger": {"event": "x", "target": "target"}}
          }
        }}
        """,
    )

    private val yesNo = mapOf("yes" to true, "no" to false)

    private fun names(state: EntityState, definition: EntityDefinition = entity) = state.components(definition).map { it.first }.sorted()

    private fun groups(state: EntityState, definition: EntityDefinition = entity) = state.groups.map { (group, added) -> definition.groups[group].first to added }

    @Test
    fun `the spawn event folds its group over the base`() {
        val state = EntityState(entity)
        state.init(entity, EntityDefinition.SPAWNED, Host())
        assertEquals("minecraft:a" to json("""{"v": 1}"""), state.components(entity)[0], "g1 takes the place of minecraft:a")
        assertTrue(state.takeChanged() && !state.takeChanged())
        state.push(entity, "g1", added = false)
        assertTrue(state.components(entity).none { it.first == "minecraft:a" }, "removing g1 removes minecraft:a, though the base has it")
    }

    @Test
    fun `a sequence runs the children that pass, then triggers and sets properties`() {
        val state = EntityState(entity)
        val host = Host(yesNo)
        state.init(entity, null, host)
        assertEquals(PropValue.Number(5f), state.property(entity, "test:count"), "kept in its range")
        state.push(entity, "g1", added = true)
        assertTrue(state.execute(entity, "seq", host))
        assertEquals(listOf("minecraft:b", "minecraft:c"), names(state))
        assertEquals(listOf("play_sound"), host.responses)
        // As the game's, the values land on the entity's next tick.
        assertEquals(PropValue.Number(0f), state.property(entity, "test:on"))
        state.settle()
        assertEquals(PropValue.Number(1f), state.property(entity, "test:on"))
        assertEquals(PropValue.Enum(1), state.property(entity, "test:mood"))
        assertTrue(state.takePropertiesChanged() && !state.takePropertiesChanged())
    }

    @Test
    fun `randomize, first valid, loops, and triggers for others`() {
        val state = EntityState(entity)
        val host = Host(yesNo, rolls = listOf(0.5f))
        // 0.5 of 4 is 2, past the weight of 1, so the child weighing 3 runs.
        state.execute(entity, "rand", host)
        assertEquals(listOf("g2" to true), groups(state))
        state.execute(entity, "first", host)
        assertEquals("g3", groups(state).last().first)
        assertTrue(state.execute(entity, "loop", host), "a loop runs once")
        state.execute(entity, "far", host)
        assertEquals(listOf("TARGET:x"), host.triggers)
        val both = assertNotNull(entity.event("both"))
        assertTrue(both.kind == EntityEvent.Kind.RANDOMIZE && both.add.isEmpty(), "randomize wins")
        assertFalse(state.execute(entity, "missing", host))
    }

    @Test
    fun `filter collections join as the game's do`() {
        val cases = listOf(
            """{"test": "yes"}""" to true,
            """[{"test": "yes"}, {"test": "no"}]""" to false,
            """{"any_of": [{"test": "no"}, {"test": "yes"}]}""" to true,
            """{"any_of": []}""" to false,
            """{"all_of": [{"any_of": []}]}""" to false,
            """{"none_of": [{"test": "missing"}]}""" to true,
            """{"all_of": [{"test": "missing"}]}""" to false,
            """{"NOT": [{"test": "yes"}]}""" to false,
        )
        val host = Host(yesNo)
        for ((filter, passes) in cases) assertEquals(passes, Filter.parse(json(filter)).eval(host), filter)
        assertTrue(Operator.GREATER_OR_EQUAL.compare(true, true))
        assertFalse(Operator.GREATER.compare(false, true))
    }

    @Test
    fun `filters read subjects and operators by name and number`() {
        val isPlayer = Tester { test -> if (test.name == "is_family") test.operator.compare(test.textValue == "player", true) else null }
        val player = """{"test": "is_family", "subject": "other", "value": "player"}"""
        val wolf = """{"test": "is_family", "subject": "other", "value": "wolf"}"""
        assertTrue(Filter.parse(json("""{"any_of": [$player, $wolf]}""")).eval(isPlayer))
        assertFalse(Filter.parse(json("""{"all_of": [$player, $wolf]}""")).eval(isPlayer))
        assertTrue(Filter.parse(json("""{"none_of": [$wolf]}""")).eval(isPlayer))
        val numbered = Filter.parse(json("""{"AND": [{"OR": [{"test": "is_family", "subject": 1, "operator": 0, "value": "player"}]}]}"""))
        assertTrue(numbered.eval(isPlayer))
        assertEquals(Subject.OTHER, numbered.groups[0].tests[0].subject)
        assertFalse(Filter.parse(json("""{"test": "is_family", "operator": "not", "value": "player"}""")).eval(isPlayer))
        assertFalse(Filter.parse(json("""{"test": "has_tag", "value": "x"}""")).eval(isPlayer), "a test nobody answers fails")
    }

    @Test
    fun `the stack drops steps that no longer matter`() {
        val stacked = definition(
            """{"minecraft:entity": {
              "description": {"identifier": "test:stack"},
              "components": {"a": {}},
              "component_groups": {"x": {"a": {}}, "y": {"b": {}}, "z": {"b": {}}, "w": {"c": {}}}
            }}""",
        )
        val state = EntityState(stacked)
        for (name in listOf("y", "w", "y")) state.push(stacked, name, added = true)
        assertEquals(3, state.groups.size, "the first y is never dropped")
        state.push(stacked, "z", added = true)
        val stack = groups(state, stacked)
        assertEquals(3, stack.size, "the second y is covered by z")
        assertEquals("z", stack[2].first)
        state.push(stacked, "x", added = false)
        assertTrue(state.components(stacked).any { it.first == "a" }, "a removal meeting only the base is dropped")
    }

    @Test
    fun `components keep the order they were added in`() {
        val ordered = definition(
            """{"minecraft:entity": {
              "description": {"identifier": "test:order"},
              "components": {"minecraft:c": {}, "minecraft:a": {}},
              "component_groups": {"g1": {"minecraft:b": {}, "minecraft:a": {"v": 2}}, "g2": {"minecraft:c": {}}}
            }}""",
        )
        val state = EntityState(ordered)
        state.push(ordered, "g1", added = true)
        assertEquals(listOf("minecraft:a", "minecraft:c", "minecraft:b"), state.components(ordered).map { it.first })
        state.push(ordered, "g2", added = false)
        assertEquals(listOf("minecraft:a", "minecraft:b"), state.components(ordered).map { it.first })
    }

    private fun upgraded(format: String, list: String) = definition(
        """{"format_version": "$format", "minecraft:entity": {
          "description": {"identifier": "test:old", "entity_version": {"upgrades": $list}},
          "component_groups": {"g1": {"minecraft:scale": {"value": 2}}, "g2": {}},
          "upgrades": {
            "to1": {"add": {"component_groups": ["g1"]}},
            "to2": {"add": {"component_groups": ["g2"]}, "remove": {"component_groups": ["g1"]}, "trigger": "ev1"}
          }
        }}""",
    )

    @Test
    fun `upgrades run past the saved version, without their triggers`() {
        val list = """[{"upgrade_to": 1, "name": "to1"}, {"upgrade_to": 2, "name": "to2"}]"""
        val old = upgraded("1.26.30", list)
        assertEquals(2, old.version)
        val state = EntityState(old)
        assertEquals(2, state.version, "a new entity starts at the latest")
        state.version = 0
        val host = Host()
        val ran = state.upgrade(old, host)
        assertEquals(listOf("to1", "to2"), ran.map { it.name })
        assertEquals(listOf("g1") to listOf("ev1"), ran[1].removed to ran[1].triggers)
        assertTrue(host.triggers.isEmpty())
        assertTrue(state.hasGroup(old, "g2") && !state.hasGroup(old, "g1"))
        assertEquals(2, state.version)
        assertTrue(state.upgrade(old, host).isEmpty())

        assertEquals(0, upgraded("1.26.20", list).version, "an older format has no upgrades")
        val gap = """[{"upgrade_to": 1, "name": "to1"}, {"upgrade_to": 3, "name": "to2"}]"""
        assertEquals(0, upgraded("1.26.30", gap).version, "numbered 1, 2, 3, or not at all")
    }

    @Test
    fun `a file with no identifier is no definition`() {
        assertTrue(EntityDefinition.parse(json("""{"minecraft:entity": {"description": {}}}""")).isFailure)
        assertTrue(EntityDefinitions.parse("broken.json", "{").isFailure)
    }

    @Test
    fun `a later source's entity takes the place of an earlier one's`() {
        val vanilla = EntityDefinitions(listOf(definition("""{"minecraft:entity": {"description": {"identifier": "minecraft:cow"}}}""")))
        val pack = EntityDefinitions(listOf(definition("""{"minecraft:entity": {"description": {"identifier": "minecraft:cow", "is_summonable": true}}}""")))
        val both = vanilla + pack
        assertEquals(1, both.all.size)
        assertEquals(true, both["Minecraft:Cow"]?.summonable)
    }

    @Test
    fun `every vanilla file reads`() {
        assumeGameData()
        val vanilla = EntityDefinitions.read(gameData.resolve("entities"))
        assertEquals(emptyList(), vanilla.problems)
        assertTrue(vanilla.all.size > 100)
        assertTrue(vanilla.all.all { it.identifier.startsWith("minecraft:") })
        val zombie = assertNotNull(vanilla["minecraft:zombie"])
        assertNotNull(zombie.event(EntityDefinition.SPAWNED))
        assertNotNull(zombie.group("minecraft:zombie_adult"))
        assertEquals("monster", zombie.spawnCategory)
        for (kind in listOf("minecraft:cow", "minecraft:pig", "minecraft:sheep", "minecraft:chicken")) assertTrue(kind in vanilla, kind)
    }

    @Test
    fun `a vanilla cow spawns as the game's does`() {
        assumeGameData()
        val cow = assertNotNull(EntityDefinitions.read(gameData.resolve("entities"))["minecraft:cow"])
        val health = cow.component("minecraft:health")
        assertEquals(JsonPrimitive(10), (health as JsonObject)["value"])
        // Chance rolls 0, so every randomize picks its first child, a grown cow, and it's in a warm biome.
        val state = EntityState(cow)
        val host = Host(mapOf("has_biome_tag" to true), rolls = List(8) { 0f })
        state.init(cow, EntityDefinition.SPAWNED, host)
        assertTrue(state.hasGroup(cow, "minecraft:cow_adult"))
        assertFalse(state.hasGroup(cow, "minecraft:cow_baby"))
        assertTrue(state.components(cow).any { it.first == "minecraft:breedable" }, "a grown cow breeds")
        assertEquals(PropValue.Enum(1), state.property(cow, "minecraft:climate_variant"), "warm")
    }
}
