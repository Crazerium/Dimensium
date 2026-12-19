---
navigation:
  title: History and special blocks
  parent: index.md
  position: 30
---

# History and special blocks

Back up the world before a large edit. If an operation is still running, stop it in the history panel and check how many blocks changed. When undo reports a conflict, inspect the area first. Forcing undo can overwrite newer blocks.

**Cut** saves a recovery copy before removing blocks. Wait for the server to confirm any special blocks. Load the latest cut in the same world and dimension.

## Special blocks

Use matching client and server builds. Select the entire LittleTiles structure, including the main tile. The editor checks links for fixed structures, chairs, beds, doors and ladders made of ordinary or coloured microblocks. Exclude embedded tile entities and unknown structures.

Copy, Stack, Move and Paste preserve supported LittleTiles data, ArchitectureCraft shapes, GregTech cables and electric floodlight settings. Use 90-degree turns or mirrors at the original size. Copy LittleTiles cutouts without rotating or mirroring them. Check asymmetrical ArchitectureCraft shapes after mirroring.

Copying a lamp copies its settings. Empty it and turn it off before cutting it. Remove cable covers before cutting. The editor skips tile entities when generating a colour field.

Blueprints and cut backups with special blocks require the original server or single-player installation. Back up the private file `dimensium/tile-archive.key` with that installation. Never share the key. Ordinary blueprints work independently of it.
