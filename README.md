# Safe Level Ups
Shows the real level up box without the game stalling you.

- Turn off *Level-up pop-up notifications* in Settings > Interfaces first, or the game keeps sending its own.
- The plugin opens the game's own interface from the client instead, so you will not get stalled or have actions cancelled.
- Continuing past a box hands over to the next level after the close delay, so the chatbox never goes empty in between.

### Settings
- **Close delay** how long a box you continued past stays up, 0 to 10 ticks. One tick is the beat the game leaves while it answers a continue. Set it to 0 for an instant close.
- **Continue on space** space takes the box down, the way the game's own boxes answer it. Off leaves space to the game.
- **Close on any click** clicking anything else gets the box out of the way, so walking off or starting a new action clears the rest of the levels too. Off leaves a box up until you continue past it, so a misclick cannot cost you a level.
- **Click grace** how long a box ignores a click that was not aimed at it, so a click you had already lined up does not dismiss a level you have not read. The click still counts, it just lands once the grace has passed. Set it to 0 for an instant close.
