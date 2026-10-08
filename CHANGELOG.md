# Changelog

## 0.6 — 2026-10-08

- Laser grid: new `maxBeamLength` field (default 64 blocks; 0 or less means the default, never unlimited).
  A beam used to run on through air until it hit a solid block. It also never reads a block of an
  unloaded chunk any more (it stopped by loading it before): the beam ends at the edge of the loaded world.
  A board whose beam is longer than 64 blocks must raise this field.
- Fixed: the laser grid beam is now drawn through the centre of the blocks, from the emitter to the
  receiver, and its corners sit on the centre of each mirror, whatever the (possibly fractional) positions
  stored on the page. Corners are always drawn, so a turn is no longer cut short. Gameplay is unchanged.
- Fixed: a player who disconnected right after a click (or right after the board was drawn) could keep
  an invisible board after reconnecting, because the pending replay was cancelled with the player and
  its latch was never released. Quitting now releases both latches.
- `isShared` is now read. When it is on and the puzzle's `fact` has a group (a party, a team), every
  step, mistake, cooldown and the solve of one player is copied to the online players of that group,
  and the others get the completion message. Statistics and per-player boards stay personal.
  Without a fact group nothing is shared. Coop Pressure is unchanged (it already completes for every participant).
- A shared puzzle is solved **by the group**, and the extension remembers it per (puzzle, group), in the Puzzle
  artifact. The first member to finish reserves the solve (two members finishing at the same instant count once),
  raises the fact by `amount` once, and every member receives the completion message, `onComplete` and the chain
  step exactly once: online mates right away, a member who was away when they come back. Disconnecting, dying or
  reconnecting never delivers it again, and the puzzle shows as solved for the whole group. Two shared puzzles on
  the same fact no longer interfere. To make a shared puzzle playable again, reset it with
  `/typewriter puzzle admin reset <player> <id>`: it reopens it for that player's group, and the next solve is
  credited and rewarded once more.
- A player receives the completion of a shared puzzle **at most once per puzzle, whatever the group**: leaving a
  group to join another one that already solved it delivers nothing more (the new group still credits its own
  fact). A player never served that puzzle who joins a group that solved it gets it once. An admin reset that
  concerns the player (their group, or a group that recorded them) lets them receive the next completion again.
  Stored in the same artifact, no schema change; an older artifact counts as served whoever it shows as delivered to.

- **Fixed: a client-side block vanished when its click was cancelled.** The server answers a cancelled
  click with the real (empty) state of the clicked block, which erased the drawn block until something
  else replayed the board. The board is now replayed one tick after every cancelled click. This is why
  a Laser Grid mirror disappeared on right click instead of turning, and why a pushed block vanished when
  the push was refused. Hitting a drawn mirror or lever (left click) replays the board too.
- **Fixed (Block Push): a block pushed back onto its starting cell bounced and vanished** when the builder
  had left a real block there; a starting cell now always accepts its own block. A target hole is drawn
  again once a block has been pushed over it and away. Leave the starting cells empty (air) in the world:
  a real block there is hidden on the client but stays solid for the server, so nobody can stand on it.
- **Fixed (Lever Order): levers that rest powered did not return to their original position** after a wrong
  order, and flipping them showed nothing. A lever now rests in the state it has in the world when the
  player reaches the board, flips from there and is restored to it by a reset. A click during the failure
  cooldown no longer reaches a real lever either.
- **Fixed: a solved puzzle swallowed the clicks of its levers and buttons** whenever the player was back in
  its audience (a filter that flapped, a rejoin). A solved Block Push, Combination Lock, Lever Order or
  Laser Grid is now inert: no board, no cancelled interaction.
- **Fixed (Memory, Pattern, Item Frame, Pedestal):** the same board replay after a cancelled click (Memory
  buttons, Pattern grid, rejected placements) and the same inert-once-solved rule. A solved Pedestal no longer
  swallows the pickup of its item.
- **Fixed (Block Push): a refused push counted a wrong attempt on every click.** It now counts once per block
  and target cell until a push succeeds, so holding the click on a wall no longer burns `maxAttempts`.
- **Block Push `allowPull`** has no effect (pulling is not implemented); its help now says so.
- **Combination Lock:** the numbering was already from 0 (the first listed position is digit 0) and still
  is; the help of `digits` and `code` now says so with an example. A code value outside the digits made
  the lock ignore every press without a word; the server log now names it.

## 0.5 — 2026-09-09

Fix release.

- **Fixed: `NoClassDefFoundError: btcrenaud/puzzle/render/PuzzleRenderers` after an extension
  reload.** The extension registered its two Bukkit listeners on the engine plugin and never
  removed them. The engine plugin outlives a reload, so the old listener instances stayed in the
  handler lists and kept firing against a classloader that had already been closed — every class
  they had not touched before the reload then failed to load. Both listeners are now unregistered
  in `shutdown()`, which also stops them from piling up one extra copy per reload.
- `PuzzleVisualRefreshListener` resolves the renderer once, at construction, so a callback already
  scheduled when the extension goes down can no longer trigger a class load on a dead loader.

## 0.2 — 2026-08-20

Puzzles are now bound to the place they were built.

- **New field on every puzzle: `activationRadius`** (default `16` blocks). A puzzle only renders
  and runs for a player standing in the world of its own positions, within that radius of one of
  them. `0` disables the distance check only — the world check always applies.
- **Fixed: a puzzle was drawn in every dimension.** Client-side blocks and particles carry
  coordinates but no world, so a laser grid configured in the Overworld was painted in front of the
  player in the Nether, the End, or any other world they visited. The laser trace now stops
  outright when the player is not in the world of the emitters.
- **Fixed: a puzzle started as soon as the player joined its audience**, whatever the distance.
  A memory sequence could play its whole pattern to someone thousands of blocks away, or in
  another world. The sequence now starts when the player reaches the board.
- Walking away from a puzzle clears its board on the client and cancels its pending animations;
  coming back starts a fresh session. The attempt budget, the failure cooldown, `timeLimit` and
  `lifespan` are now armed on arrival instead of on audience join.

## 0.1 — 2026-08-12

First release.

- **Nine puzzle types**, each a Typewriter objective with its own audience, progress and triggers:
  `puzzle_block_push`, `puzzle_pedestal`, `puzzle_memory`, `puzzle_lever_order`, `puzzle_pattern`,
  `puzzle_item_frame`, `puzzle_combination_lock`, `puzzle_laser_grid`, `puzzle_coop_pressure`.
- Everything a puzzle draws is **client-side** — blocks, ghost previews, highlights and laser
  beams are sent to the player solving it. Two players can work the same board without seeing each
  other's progress, and the world is never modified.
- Shared lifecycle on every puzzle: `timeLimit`, `maxAttempts`, `cooldownOnFail`, `resetOnWrong`,
  `lifespan`, hints, and `onStart` / `onComplete` / `onFail` / `onTimeout` / `onLifespanExpire`.
- `isShared` switches a puzzle from private progress to one board the whole group advances
  together.
- `puzzle_chain` runs several puzzles in order and fires once the sequence is solved; `resetOnFail`
  decides whether a mistake sends the player back to the start.
- `puzzle_artifact` persists puzzle state, so a restart mid-attempt does not erase progress.
- `puzzle_solved_fact` and `puzzle_active_fact` expose progress to the rest of your content;
  `puzzle_menu` lists puzzles and their state in chat.
- Folia-safe: every world read and write runs on the region owning the puzzle.
