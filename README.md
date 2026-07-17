# Rick and Morty: Butter Bot

> **Butter Bot has been upgraded. It can do considerably more than pass butter now.**

A Minecraft 1.20.1 Forge mod that adds an autonomous robotic worker capable of completing complex
jobs without constant player supervision.

Tell Butter Bot what you need and it works out how to get it. It searches for ores, digs its own
tunnels, mines resources, collects drops, crafts items using materials stored in your chests and
delivers everything directly to you.

There is no language model, cloud connection or external service behind it. Butter Bot runs on a
local priority based behaviour system, the same idea vanilla Minecraft mobs use. Every decision
happens locally, offline, instantly and entirely on the server. Need something more advanced?
Write your own programs for Butter Bot in Lua.

![Butter Bot in game](docs/images/bot_ingame.png)

## Table of contents

* [Requirements](#requirements)
* [Installation](#installation)
* [Building from source](#building-from-source)
* [Repository layout](#repository-layout)
* [Getting started](#getting-started)
* [Crafting recipes](#crafting-recipes)
* [The control panel](#the-control-panel)
* [Batteries](#batteries)
* [Lua programming](#lua-programming)
* [Commands](#commands)
* [How Butter Bot thinks](#how-butter-bot-thinks)
* [Troubleshooting](#troubleshooting)
* [Adding more screenshots](#adding-more-screenshots)
* [License and credits](#license-and-credits)

## Requirements

| Component | Version |
|---|---|
| Minecraft | 1.20.1 |
| Forge | 47.3.0 or newer on the 47.x branch |
| Java | 17 (required by Minecraft 1.20.1) |

The mod needs no other mods. The Lua interpreter (LuaJ) is bundled inside the jar.

For building from source you also need:

| Component | Notes |
|---|---|
| JDK 17 | Temurin 17 works, set `JAVA_HOME` to it |
| Gradle | do not install it, the project ships a wrapper (`gradlew.bat`) |
| Internet | the first build downloads and decompiles Minecraft, which takes a few minutes |

## Installation

1. Install Forge 1.20.1 using the official installer, option "Install client".
2. Copy `butterbot-0.1.0-all.jar` into your mods folder:
   ```
   %appdata%\.minecraft\mods
   ```
3. Launch the Forge 1.20.1 profile.

Install the file with `all` in its name. The plain `butterbot-0.1.0.jar` does not contain the Lua
interpreter and will fail when a bot program starts.

### Servers

Put the same jar in the `mods` folder on the server and on every client. The mod adds entities,
custom screens and network packets, so it has to be installed on both sides.

## Building from source

Point `JAVA_HOME` at a JDK 17 install, for example in PowerShell:

```powershell
$env:JAVA_HOME = "C:\dev\jdk17"
```

Then run in the project directory:

```powershell
.\gradlew.bat build           # builds the jar into build\libs
.\gradlew.bat runClient       # launches a test client with the mod
.\gradlew.bat genIntellijRuns # run configurations for IntelliJ IDEA
```

The first build takes a few minutes because ForgeGradle downloads and decompiles Minecraft.
Later builds take seconds.

Project settings live in `gradle.properties`:

| Key | Value |
|---|---|
| `mod_id` | `butterbot` |
| `mod_name` | Rick and Morty: Butter Bot |
| `mod_version` | 0.1.0 |
| `mapping_channel` | official |

## Repository layout

| Path | Contents |
|---|---|
| `src/main/java` | mod code |
| `src/main/resources` | textures, models, sounds, recipes, translations |
| `3Dmodels` | source FBX files for the bot and the base, kept for re exporting |
| `Sounds` | source mp3 files |
| `textures` | source item icons |
| `docs/images` | screenshots used in this README |
| `test_program.lua` | example Lua program to paste in game |
| `MODRINTH.md` | ready made project description for Modrinth |

## Getting started

1. Gather a comparator, redstone and iron, then craft a **CPU**.
2. Use the CPU to craft a **Butter Bot** and a **Bot Base**, then place both in the world.
3. Right click Butter Bot to claim it. It becomes linked to you, receives a name such as
   `Butter Bot-3F2A` and shows that name plus its remaining power above its head.
4. Place the base nearby. Every bot you own within 64 blocks gets linked to it.
5. Right click the base to open the control panel.
6. Open the **My Bots** tab and insert a few batteries (redstone blocks).
7. Assign a job from the **Mining**, **Crafting** or **Tunnel** tab, or write a Lua program in the
   **Program** tab.

## Crafting recipes

CPU is the core of the chain. Both the base and the bot are built from it.

### CPU

Iron ingots in the corners, redstone on the sides, a comparator in the middle.

![CPU crafting recipe](docs/images/recipe_cpu.png)

### Bot Base

Redstone blocks in the corners, netherite scrap on the sides, a CPU in the middle.

![Bot Base crafting recipe](docs/images/recipe_bot_base.png)

### Butter Bot

A CPU on top, a repeater in the middle, redstone blocks on the sides, iron blocks at the bottom.

![Butter Bot crafting recipe](docs/images/recipe_butter_bot.png)

## The control panel

Right click the Bot Base to open it. The panel has six sections.

![Bot Base control panel](docs/images/gui_control.png)

### Control

Summon the bot to the base, stop the current task, request a status report. The header shows which
bot the orders will go to.

### My Bots

Lists every bot you own within 128 blocks of the base, with its name, power level and current
activity.

| Control | Action |
|---|---|
| Click a row | select that bot, every panel command goes to it from then on |
| Battery button | insert one battery, which costs one redstone block from your inventory |
| Release button | release the bot, it loses its owner and anyone can claim it |

A bot owned by another player refuses your commands. Only its owner can release it.

### Mining

Choose a resource and an amount. Available resources:

`diamond`, `iron`, `gold`, `copper`, `coal`, `redstone`, `lapis`, `emerald`, `wood`

Butter Bot scans 20 blocks around itself. When nothing is nearby it behaves like a real player: it
digs a staircase down to the right depth for that ore and strip mines until it finds something. The
moment an ore comes into range, mining takes over.

| Resource | Mining behaviour |
|---|---|
| Diamond | digs toward Y minus 58 |
| Redstone | digs toward Y minus 58 |
| Gold | digs toward Y minus 16 |
| Lapis Lazuli | digs toward Y 0 |
| Iron | digs toward Y 15 |
| Coal | digs toward Y 45 |
| Copper | digs toward Y 48 |
| Emerald | digs toward Y 100 |
| Wood | searches the surface for logs |

Butter Bot cannot see through walls. A block must be in reach and actually visible, so buried ore
means it tunnels through the stone first. It only picks up drops that match the current job, so it
never comes home with a backpack full of cobblestone.

### Crafting

Type an item name, with autocomplete, and an amount. Butter Bot does not magically know what you
own. It walks to every container within 100 blocks, opens each one, and only then knows what is
inside. Once the checklist is complete it returns to the right chests, takes exactly what it needs,
crafts the item and delivers it.

When something is missing it reports exactly what:

```text
Missing for 4x Chest: 17x Oak Planks
```

It does not need to walk to a crafting table. Crafting is not recursive, so it will not turn logs
into planks in order to craft a chest. Missing planks are reported as missing.

### Tunnel

Give it a start and an end coordinate plus a size (2x2, 3x3 or 1x2). The Y level is wherever the
bot stands, so tunnels are always horizontal. The direction follows from the coordinates.

Butter Bot walks to the start, digs the tunnel one slice at a time and places a torch every 6
blocks. Lava means a safe stop with a report of how far it got, instead of flooding the tunnel.
Progress is saved, so an unfinished tunnel survives a world restart.

### Program

The Lua editor, described below.

## Batteries

* One battery is one **redstone block** and buys **one minute** of work. Plain redstone dust does nothing.
* There is no cap. Insert as many blocks as you like and the counter above the bot keeps climbing.
* Power drains only while the bot is working. An idle bot costs nothing.
* The counter above its head is green, yellow below 30 seconds, and red `NO FUEL` at zero.
* If power runs out in the middle of a job the bot dies and drops its backpack.
* A bot without power refuses new jobs.
* Charging requires the bot to be yours and within 5 blocks of the base.
* A freshly placed bot ships with one starter battery.

## Lua programming

The **Program** tab is an editor with a black background and white text, limited to 8000
characters, with `Save & Run` and `Stop program` buttons. The script is stored on the bot in NBT,
so it survives a world restart. After a restart the program does not resume by itself and has to be
started manually.

A running program has **priority 95**, higher than every other behaviour. While it runs it
overrides everything else.

Scripts run sandboxed on their own thread. `io`, `os`, `require`, `luajava` and file access are all
disabled. Every `bot.*` call blocks the script while the server executes it tick by tick. A broken
script reports the error in chat and never crashes the game.

### API

| Function | Description |
|---|---|
| `bot.say(text)` | speech bubble above the bot |
| `print(...)` | same as `bot.say` |
| `bot.pos()` | returns x, y, z |
| `bot.goTo(x, y, z)` | walk to a point, returns true or false |
| `bot.dig(x, y, z)` | break a block within roughly 6 blocks, returns true or false |
| `bot.scan("name", radius)` | find the nearest matching block, for example `"diamond_ore"`, radius up to 24, returns x, y, z or nil |
| `bot.deliver()` | walk to the owner and hand over the backpack |
| `bot.inventoryCount()` | how many items it carries |
| `bot.sleep(seconds)` | wait |

### Example

A complete test program lives in [test_program.lua](test_program.lua). Open it in a text editor,
copy it and paste it into the in game editor. It looks for diamond ore, tunnels to it, delivers the
loot, and digs down if it finds nothing.

```lua
bot.say("Program start!")

local ox, oy, oz = bot.scan("diamond_ore", 16)

if ox then
    bot.say("I see a diamond!")
    if bot.goTo(ox, oy, oz) then
        bot.dig(ox, oy, oz)
        bot.deliver()
    end
else
    bot.say("Nothing nearby, digging down.")
end
```

The in game editor is small, so longer programs are easier to write in a text editor and paste in.

## Commands

Commands work only in creative mode or with OP permissions (level 2). In survival everything is
done through the control panel.

| Command | Action |
|---|---|
| `/butterbot mine <resource> [amount]` | gather a resource, 64 by default |
| `/butterbot craft <item> [amount]` | craft an item, 1 by default |
| `/butterbot tunnel <fromX> <fromZ> <toX> <toZ> [width] [height]` | dig a tunnel, 2x2 by default |
| `/butterbot base` | send the bot to its base |
| `/butterbot stop` | stop the current task |
| `/butterbot status` | print the bot state |

Commands act on the nearest bot you own within 32 blocks.

## How Butter Bot thinks

Every bot has a brain (`WorkerBrain`) which asks all behaviours for their priority each tick and
runs the most important one that can act right now. A higher priority behaviour preempts the
current one.

| Priority | Behaviour | When |
|---|---|---|
| 95 | Lua program | a player script is running |
| 90 | Return to owner | backpack full while mining |
| 80 | Return to owner | carrying loot and the job is done |
| 60 | Mine the target block | an ore block is targeted |
| 55 | Tunnel, craft, walk to base | such a job is active |
| 20 | Expand the search | the job is active but nothing is in range |

Extra rules baked into the behaviours:

* The bot cannot mine through walls. The block must be in reach and visible, checked with a raycast
  from its eyes.
* When no normal path to the target, the base or the player exists, it starts digging its way
  through after roughly 3 seconds without progress.
* Lava stops digging. The bot checks the neighbours of every block before breaking it.
* An idle bot stands still and never wanders off.
* Bots never despawn and drop their backpack on death.
* Routine messages appear as a speech bubble above the head and fade away. Only important things
  reach the chat log: deliveries, task completion, missing ingredients, errors and failures.

## Troubleshooting

**The game crashes when a Lua program starts**
You are using the plain `butterbot-0.1.0.jar` instead of `butterbot-0.1.0-all.jar`. The plain one
does not bundle LuaJ.

**The bot refuses a job and complains about power**
Insert a battery (a redstone block) in the My Bots tab. The bot has to stand within 5 blocks of the
base.

**The bot will not let me claim it and I get a red message**
It belongs to another player. Its owner has to release it first.

**The `/butterbot` commands do not work**
They are available only in creative mode or with OP. In survival use the control panel.

**The bot digs in place or stopped moving**
Check whether it ran out of power and whether there is lava in front of it. When it finally gives
up it reports in chat how much it managed to do.

## Adding more screenshots

Drop PNG files into `docs/images` and reference them like this:

```markdown
![Description](docs/images/file_name.png)
```

Screenshots that would still be useful:

| Suggested name | What to show |
|---|---|
| `base_ingame.png` | a placed Bot Base |
| `gui_bots.png` | the My Bots tab with a list of bots |
| `gui_mining.png` | the Mining tab |
| `gui_crafting.png` | the Crafting tab with item autocomplete |
| `gui_tunnel.png` | the Tunnel tab |
| `gui_program.png` | the Program tab with Lua code |

## License and credits

* Code and assets: see `LICENSE` (All Rights Reserved).
* 3D models of the bot and the base: generated with Meshy AI, converted to OBJ.
* Sounds: `whatismypurpose` plays when a bot is created and when a task completes, `robotsounds`
  plays every 10 to 15 seconds.
* Lua interpreter: LuaJ 3.0.1, bundled inside the jar.

## Disclaimer

This is an unofficial fan made Minecraft mod. It is not affiliated with or endorsed by Adult Swim,
Warner Bros. Discovery or the creators of Rick and Morty.
