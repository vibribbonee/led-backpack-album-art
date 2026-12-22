package dev.vibribbonee.backpackart

/**
 * Named sets of saved programs that loop together, as LOY PLAY's play groups: one tap plays a group. Program numbers
 * belong to one backpack, so each group keeps the address it was made for. Kept as text, a line a group.
 */
object PlayGroups {
    data class Group(val name: String, val programs: List<Int>)

    /** [backpack]'s groups, in the order they were made. */
    fun of(text: String, backpack: String): List<Group> = lines(text).filter { it.first == backpack }.map { it.second }

    /** [text] with [group] kept for [backpack], replacing one of the same name. */
    fun with(text: String, backpack: String, group: Group): String {
        val name = clean(group.name)
        if (name.isEmpty() || group.programs.isEmpty()) return text
        return join(lines(text).filterNot { it.first == backpack && it.second.name.equals(name, ignoreCase = true) } + (backpack to Group(name, group.programs.distinct())))
    }

    fun without(text: String, backpack: String, name: String): String = join(lines(text).filterNot { it.first == backpack && it.second.name == name })

    /** The group's programs still on the backpack, in its order. */
    fun playable(group: Group, saved: Collection<Int>) = group.programs.filter { it in saved }

    private fun clean(name: String) = name.replace(Regex("[\\t\\n]"), " ").trim().take(30)

    private fun lines(text: String) = text.lineSequence().mapNotNull { l ->
        val parts = l.split('\t')
        if (parts.size != 3) return@mapNotNull null
        val programs = parts[2].split(',').mapNotNull { it.toIntOrNull() }
        if (parts[1].isBlank() || programs.isEmpty()) null else parts[0] to Group(parts[1], programs)
    }.toList()

    private fun join(all: List<Pair<String, Group>>) = all.joinToString("\n") { (b, g) -> "$b\t${g.name}\t${g.programs.joinToString(",")}" }
}
