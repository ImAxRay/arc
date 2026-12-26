/**
 * Arc (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.playback

import java.io.InputStream
import java.io.ObjectInputStream
import java.io.ObjectStreamClass

/** Reads a saved queue, including one from 0.9.6.1 or older, which has the classes under their old package. */
class SavedQueueInputStream(input: InputStream) : ObjectInputStream(input) {
    override fun readClassDescriptor(): ObjectStreamClass {
        val saved = super.readClassDescriptor()
        if (OLD_PACKAGE !in saved.name) return saved
        return ObjectStreamClass.lookup(Class.forName(saved.name.replace(OLD_PACKAGE, PACKAGE)))
    }

    private companion object {
        const val OLD_PACKAGE = "com.metrolist.music.models."
        const val PACKAGE = "io.github.imaxray.arc.models."
    }
}
