/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.utils

import java.text.DecimalFormat

fun numberFormatter(n: Number) =
    DecimalFormat("#,###")
        .format(n)
        .replace(",", ".")
