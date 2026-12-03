package com.milknote.ink.input

/** The geometry a stationary stylus can fit to the current stroke. IDs are stored in preferences. */
enum class PenHoldAction(val id: String) {
    LINE("line"), ARC("arc"), ARROW("arrow"), OVAL("oval"), RECTANGLE("rectangle"), TRIANGLE("triangle");

    companion object {
        val defaults: Set<PenHoldAction> = entries.toSet()
    }
}
