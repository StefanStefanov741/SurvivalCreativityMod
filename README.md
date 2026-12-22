# SurvivalCreativityMod

Client-side Fabric / NeoForge mod for Minecraft **26.4**. Enter a local creative-like imagination, save your build, then preview it as a hologram in survival while you place the real blocks.

## Controls

Defaults (changeable under **Options → Controls → Survival Creativity**):

| Key | Action |
|-----|--------|
| **I** | Toggle imagination edit (local creative). Exit snaps you back to your body. |
| **K** | Save current imagination and return to survival |
| **H** | Open saved imaginations — **click one to load its hologram** |
| **U** | Hide active hologram preview |
| **B** | Prefab builder only: summon a bedrock block in front of you |

In the prefab builder, **K** saves the prefab and **U** discards the build (with a confirmation). While placing a prefab, **K** saves it as an imagination once it is set in place and **U** puts it away.

## How it works

1. Press **I** — local creative. Your body position is remembered. If you were in survival, your hearts and hunger stay shown above the hotbar.
2. Build as usual. Press **K** to save (or **I** to discard) — you snap back and the imagined blocks disappear. Only your own work is saved, with whatever it set off (flowing water, falling sand, a growing tree) — not what the world around you did meanwhile.
3. Press **H** and **click an imagination** — hologram appears in survival.
4. Place real blocks to clear hologram pieces. Press **U** to hide.

### On servers

On someone else's server, imagination opens a **private copy** of the area around you. It runs entirely on your computer as a real world, so everything works in it: item frames, armor stands, paintings, redstone, water, mobs, commands. Nothing you do there reaches the server.

Meanwhile you stay connected: your body stands where you left it, others can see and hit it, and chat keeps working. The hearts, hunger, armor and air above the hotbar are those of your real body, and you hear it when it gets hurt, so you can return in time. The same goes for the prefab builder. If you die, change dimension or get disconnected, the private world closes and unsaved work is kept.

- The copy is a snapshot. Changes others make while you're inside show up when you return, and beyond the chunks you had loaded there is only void.
- Chat and message commands go to the real server; other commands apply to the private world.
- Blocks, items and biomes that only exist in the server's own datapacks may be missing in the copy.

## Prefabs

Press **H** → **Prefabs** to manage reusable builds. **New Prefab → Start from Scratch** takes you to a private sky world: a 3×3 bedrock platform, creative mode, and nothing you do there touches your real world. It is a full world of its own, also while connected to a server, so item frames, armor stands, paintings and redstone all work and are saved with the prefab (mobs aren't). Your body stays in place on the server (in singleplayer the world is paused). The green figure marks where you'll stand when you place the prefab later, and which way you'll face. **Sneak + right click** the ground with an empty hand to move it there, facing the way you look. Prefabs can be edited, copied (**Start from Existing Prefab**) and deleted from the same menu. **Start from Existing Hologram** turns one of the current world's holograms into a prefab; the side you are facing at that moment becomes its front.

**Start from Existing Build** turns anything already standing in the world you're in (a house, a tree, a piece of terrain; singleplayer or server) into a prefab. You enter a frozen private copy of your surroundings as a ghost: you fly, can't be hurt, and can't change or open anything. Instead you get two green **corner blocks**. **Right click** places one, **left click** takes it back. Put them at two opposite corners of what you want to keep (for example bottom left and top right). A corner takes the place of the block you click, so it can go into the ground and the floor comes along; the block itself is still saved. Look away from all blocks and it goes into the air in front of you instead, for the top corners. A faint cube shows where it will go, and a green box shows what's marked. Then press **K** to name and save it: the side you're facing becomes its front. Press **U** to go back without saving. Everything inside the box is kept, including item frames, paintings and armor stands (not mobs), and the real world is never touched. In singleplayer, chests keep their contents. On a server, the copy only knows what your game was sent, so containers come along empty. The copy reaches as far as the chunks you had loaded.

A prefab can be up to 1000×1000 blocks, and as high as the world. Each one shows a small picture of the build, and **Blocks** lists everything needed to build it, including item frames, paintings and armor stands.

Click a prefab to place it: its hologram appears in your world, as far from you as it was from the green figure, and follows you. Turn to another direction and the build turns with you. **Sneak + scroll** moves it up and down, **Control + scroll** further away and closer (down to right in front of you). **Right click** sets it in place, ready to fill in survival. **Right click with an empty hand** picks it up again: it stays where it is and is carried along from there, keeping its place beside you as you walk and turn (doors, chests and the like still open as usual). **K** saves it as an imagination, so it joins this world's holograms under **H**; until then it is gone once you leave the world, start imagining or show another hologram. **U** puts it away.

Imaginations are stored under `survivalcreativitymod/imaginations/<world>/` in your game directory; prefabs under `survivalcreativitymod/prefabs/` (shared across all worlds).

### Sharing prefabs

Each prefab is one self-contained file, named after the prefab (`Little House.nbt`). The **folder button** at the bottom left of the prefabs menu opens the folder they are kept in. Send a file from there to a friend to share that prefab. To use one you were given, put its file into that folder, or drag it onto the prefabs menu; it shows up at the top of the list right away. Files can be renamed and copied freely: a renamed file renames the prefab, and nothing you add ever replaces a prefab you already have.

## Setup

```powershell
.\gradlew.bat clientClasses
```

Then run **Minecraft Client** from the debugger.

## License

MIT License — © 2026 Ortero. Free to use and modify; keep the copyright notice if you redistribute.
