# Arc changelog

## 0.9.7

### PLAYER GOT BIG VISUAL CHANGES

- NEW home backgrounds.
- NEW visual style of panels.
- Basically everything should be more uniform in style.
- Added a bit of support to devices with different screen resolutions.

### LIBRARY AND SEARCH

- **NEW slider**: jump through a list by day, letter, artist or play time, depending on how it is sorted.
- Library shows how many songs, albums, artists and playlists you have, with search next to the number.
- Songs without a cover get one made for them.
- Playlists and albums share one new header. Tap the covers to change their style.
- Search opens on songs. An artist or album you type by name goes on top.

### LYRICS

- **NEW source**: Lastwave, it has an amazing vast library of lyrics, timed word by word. Find them on the [clashgram.org](https://clashgram.org/)

### GENERAL

- **NEW Corner style**: from sharp to pebble.
- Titles and small text are easier to read.
- New notification sounds
- New settings can be switched right from the “New in” list.
- Sign-in reminders show once a day at most.
- Discord status is gone until Arc has its own Discord app.
- Removed the music alarm.

### PERFORMANCE

- Home needs about half the time to draw each frame.
- Smoother cover switches and synced lyrics.
- Vinyl runs at 60 Hz until you touch it, and lets the screen turn off while paused.

### FIXES

- YouTube songs that stopped with “No playable stream found” play again.
- 0.9.6 said the tablet layout was fixed. Held sideways, the player had a cover and no buttons.
- Tapping the bottom edge of the open player hit the hidden navigation bar and switched the player to the other hand.
- Downloaded songs keep their covers offline.
- Songs from YouTube mixes and other people’s playlists no longer add themselves to Library. The ones already there stay.
- Music video covers lose their black bars, and the VEVO logo in them.
- Queue titles and the player menu are readable in the light theme.
- An Untitled track with replaced audio kept playing the old file for up to 3 hours.
- The vinyl view no longer shows the cover player behind the record.
- Fixed a bug where changing “Quality on Wi-Fi” while a downloaded song was in the player, deleted that song’s file.
- Fixed a bug where scanning the phone for music while Android was rebuilding its media index found 0 songs, which removed every phone song from Library along with its likes, history and playlist places. The files were fine.
- Fixed swiping up to leave the app pausing the song, or moving it to the start if the swipe began on the progress line.
- Fixed deleted downloads still being marked as downloaded after clearing all downloads, which also made them impossible to download again.
- Fixed radio never loading more songs again after a short network drop.
- Fixed queue changes made in the last 20 seconds before a crossfade being undone by the crossfade.
- Fixed songs getting the lyrics of a different song that was just as long.
- Fixed playing a song without a network saving it as having no lyrics, permanently.
- Fixed “Backup created” being shown when no backup was created.

## 0.9.6a

- Added missing keywords to new settings.
- Debug is now a keyword

## 0.9.6

### PLAYER

- **NEW A–B loop**: loop any particular part of the song. Put 2 dots on the progress line by holding it or holding the repeat symbol.
- **IMPROVED Lyrics Studio**: now adding your own lyrics should be way more comfortable
- **IMPROVED** some visuals of the top player icons.

### General

- Albums can now have their own crossfade options
- Set artist on songs and selections.
- Widget is now spinning a cool vinyl record.

### ADDONS (BETA)

- Addons only mode.
- The player shows where each song plays from.
- Share addons by link or file, and limit credits.

### PERFORMANCE

- Songs start faster, and skipping to the next song is close to instant.
- Smoother lyrics, player opening and cover switches.
- Less battery use while paused.

### FIXES

- A radio started from a music video plays more than one song.
- A blank pause line under a second long made the lyrics think the song had started over, so they flew back to the top.
- Artists without a YouTube Music page keep their name.
- YouTube Music links open the new song while Arc is running.
- Tablet layout fixed. Hopefully.
- Pages that fail to load show Retry instead of loading forever.
- Release Radar keeps last year's releases in January.
- A song added through "Add to playlist" -> new playlist lands in it.
- Sharing a local playlist exports it.

## 0.9.5

### SETTINGS OVERHAULED

- **Visual mode** at the top: Saver, Normal or Full. Saver turns off every heavy effect, caps the screen at 60 Hz and follows the phone's Battery Saver.
- **One Appearance page** with Home's background live behind it, and what each effect costs.
- Every page regrouped: values on the rows, fewer rows, fewer taps.
- **Group bar on the edge**, niagara style. Hold the sidebar to scroll thru settings.
- Storage shows what Arc keeps on your phone.
- **NEW tags** and a "New in" list point at new settings.
- New option: either the Song Repeat resets on new tracks or it does not, u choose
- Android Auto: choose and order the tabs in the car.

### Import

- **Spotify data export**: whole playlists and Liked Songs.
- Better song matching for Spotify, CSV and M3U imports.
- One Playlist file row for M3U and CSV.

### Fixes

- Songs play after a reboot on Android 17.
- No crash when the phone starts locked.
- Settings search lands on rows further down the page.
- Restoring a backup refreshes the speed dial.

## 0.9.4a

- Improved telemetry (it never leaves your phone).

## 0.9.4: Welcome home. Part 1

Everything since 0.9.3.

### Home screen got a big update!

- Changed visuals of Speed Dial
- Added modules for home screen. You can add them, rearrange and hide!
- Speed dial now can be modified as well.
- Added some extra panels to Speed Dial that you can select from editing mode
- Improved the dice button...

### Player

- **Tap the next song** to open the queue.
- Strongly coloured covers on a pale ground keep their own colour.

### Library and search

- One selected song gets **Radio** in place of Shuffle.

### Android Auto

- Covers of your own files show up.

### General

- **Updates download and install inside Arc.** Changelogs look like they do on GitHub.
- Settings search finds Tilt covers by "parallax".

## 0.9.3

Everything since 0.9.0. Some features are marked Beta: they can break and each has its own off switch.

### Home

- **Home is built from modules now**, stacked in one list: Speed dial, New releases, Recents, Quick picks, Forgotten favourites and Your playlists (when you're signed in).
- **The day and a greeting sit at the top.**
- **The speed dial got reworked:** it has its own panels now, and panels can be 2 by 2 or 3 by 3.
- **Glow animations.**
- **Tilt covers.** Parallax option for covers.
- **New releases:** the Single / EP / Album tag now sits on the cover's corner in the cover's own colours.

### Player

- **Music videos (Beta).**
  - When a song has a music video, it can play in the cover spot over the song's own audio. Album tracks get swapped for their video at the same position.
  - A full-screen watch view with gestures.
  - Separate quality for Wi-Fi and mobile data. Hold the watch button, or tap the quality pill in full screen, to pick from what that video actually has.
- **Cover colours got reworked a bit.**
- **A minimise arrow** in the top-left corner rolls the player down.
- **The player layout switch** (Thumb arc / Mini) lives in the player menu.
- **Skip non-music parts with SponsorBlock (Beta).** Talk, skits and long intros marked as off-topic get jumped over. Only a 4-character hash prefix of the video id is sent. On by default; the switch is in Sound and playback.

### Lyrics

- Scrolling follows seeks and resyncs, and ad-libs fade in place.

### Library, search and playlists

- **Hold to select in more places:** search results, library search, charts and now your own playlists. Hold a song, then drag up or down to pick more.
- **Painting hearts** (hold a heart and drag) scrolls the list when you reach its edge.
- **Arc's own slider everywhere**: settings, lyrics offset, sleep timer, volume, EQ, length rules and the snippet editor. It swells under your thumb, ticks on steps and jumps to where you tap.

### Google Drive

- **Pick folders or songs in Google's own picker.**
- Whole folders for testers next to picked songs, with a reminder before sign-in runs out.

### Look and settings

- **First start asks "smoother or prettier?"** and sets the effects to match.
- **Beta labels** on Snippets and Spotify import.
- Settings search points at the rows that exist now, alarms included (they live on the Queue page).

### Fixes

- No crash when Home shows up before the music service has finished starting (seen on a phone's first launch after boot).
- No crash when Home asks to read songs ahead before the service is up.
- No crash when a song is queued twice and the cover carousel scrolls.
- Playback stats no longer crash the app on a song swap.
- Hearts no longer buzz when a finger just lands on them.
- The cover glow ends unevenly per cover instead of along a straight line.
