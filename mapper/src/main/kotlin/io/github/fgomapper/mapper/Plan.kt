package io.github.fgomapper.mapper

import io.github.lib_automata.Location

/**
 * One press with its refs resolved, in script space. The worker executes it and the label layer
 * draws it, so a keycap always sits where its key taps.
 */
sealed interface Plan {
    /** Run in order, FGA's 300 ms apart; never more than [MAX_TAPS] (ADR-007). */
    data class Taps(val at: List<Pair<Point, Anchor>>) : Plan
    data class Swipe(val from: Point, val to: Point, val anchor: Anchor) : Plan
    data object Back : Plan
    data class Command(val command: MapperCommand) : Plan

    companion object {
        const val MAX_TAPS = 4

        /**
         * All or nothing: null if any ref fails ([ref] returns null: unknown, or `master.*` without
         * a `battle_menu` match) or the taps exceed [MAX_TAPS], so a half sequence never runs.
         */
        fun of(action: Action, ref: (String) -> RefTarget?): Plan? {
            val plan = when (action) {
                is Action.Tap -> Taps(listOf(action.at to action.anchor))
                is Action.Swipe -> Swipe(action.from, action.to, action.anchor)
                is Action.Taps -> Taps(
                    action.steps.flatMap { step ->
                        when (step) {
                            is Action.Tap -> listOf(step.at to step.anchor)
                            is Action.Ref -> (ref(step.name) as? RefTarget.Taps)?.at?.map { it.left() } ?: return null
                            else -> return null
                        }
                    },
                )
                is Action.Ref -> when (val target = ref(action.name)) {
                    null -> null
                    is RefTarget.Taps -> Taps(target.at.map { it.left() })
                    is RefTarget.Swipe -> Swipe(Point(target.from.x, target.from.y), Point(target.to.x, target.to.y), Anchor.LEFT)
                }
                is Action.Back -> Back
                is Action.Mapper -> Command(action.command)
            }
            return plan.takeUnless { it is Taps && it.at.size > MAX_TAPS }
        }

        // FGA locations are already absolute script space.
        private fun Location.left() = Point(x, y) to Anchor.LEFT
    }
}
