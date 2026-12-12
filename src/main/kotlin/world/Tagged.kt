package org.koremc.world

/** Something in the world that has tags, as every entity does. */
interface Tagged {
    /** Its tags, in the order they were given. */
    val tags: MutableSet<String>
}
