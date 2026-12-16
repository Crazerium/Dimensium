---
layout: docs
title: History
---

Every block edit sent to the server is recorded as a history entry. You can step backward and forward through your edits at any time.

## Keybinds

| Action | Default |
|---|---|
| Undo | **Ctrl+Z** |
| Redo | **Ctrl+Y** or **Ctrl+Shift+Z** |

These keybinds are remappable in [Settings](/editor/settings).

## History Window

Open the **History** window from the editor overlay. It lists the newest action first. The current position in history is highlighted.

- Entries above the current position are available to redo (shown in green).
- The current entry is shown in white.
- Entries below the current position have already been applied.

During a paste preview, **Ctrl+Z**, **Ctrl+Y** and **Ctrl+Shift+Z** only change the transforms in the amber list. The temporary list closes with the preview.

## Cancelling work

Use **Undo** and **Redo** in the sidebar for the same actions as the shortcuts. **Cancel action** is beside **Clear history**. The History window and status bar show the number of items processed and the total.

- During a **Distort** calculation, **Cancel action** or **Esc** discards the unfinished result.
- During a large server edit, **Cancel action** stops further writes once the server receives the request. Blocks already placed or removed stay changed. Use **Undo** to restore those blocks if the entry fits in history. The server still finishes updating affected chunks.
- During chunk updates, **Cancel action** schedules an undo after updates finish if the edit is still the latest entry. If the edit exceeded the history limit or another entry took its place, this option is unavailable. Install the updated mod on both client and server for progress and cancellation in multiplayer.

**Clear history** erases the saved history.

Selection changes are included by default. Turn off **Include selections in undo history** under General to opt out. Selection steps belong to the current session. Only block edits are saved to disk. Stack and Path use local undo while editing a preview.

## Storage and Limits

History is persisted to disk (per world, gzip-compressed) and survives game restarts. The maximum size is configured by **Edit History Max MB** in the config file (`dimensium.cfg`). When the limit is reached, the oldest entries are dropped automatically.

## How It Works

When you apply a block edit, the server captures the before and after state of every affected block and sends an entry to the client. Undo replays the previous block IDs and metadata. Redo restores the new values.

## See also

- [Settings](/editor/settings) — change the max history size
