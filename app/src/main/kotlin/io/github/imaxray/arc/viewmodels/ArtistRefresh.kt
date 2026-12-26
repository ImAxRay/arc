package io.github.imaxray.arc.viewmodels

import io.github.imaxray.arc.db.entities.ArtistEntity
import java.time.Duration
import java.time.LocalDateTime

/**
 * The artists whose page is worth fetching: no picture yet, or not looked at for ten days. Saving a page makes the
 * list emit again, so an artist YouTube has no picture for would be fetched over and over; [asked] keeps it to once.
 */
internal fun artistsToRefresh(
    artists: List<ArtistEntity>,
    asked: MutableSet<String>,
    now: LocalDateTime = LocalDateTime.now(),
    limit: Int = Int.MAX_VALUE,
): List<ArtistEntity> =
    artists // "LA" ids are made up on the phone
        .filter { !it.id.startsWith("LA") && it.id !in asked }
        .filter { it.thumbnailUrl == null || Duration.between(it.lastUpdateTime, now) > Duration.ofDays(10) }
        .take(limit)
        .onEach { asked += it.id }
