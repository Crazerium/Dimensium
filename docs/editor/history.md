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

**Cancel action** is beside **Clear All**. The History window and status bar show the number of items processed and the total.

- During a **Distort** calculation, **Cancel action** or **Esc** discards the unfinished result.
- During a large server edit, **Cancel action** stops further writes once the server receives the request. Blocks already placed or removed stay changed. Use **Undo** to restore those blocks if the entry fits in history. The server still finishes updating affected chunks.
- Once the server starts updating chunks, cancellation is disabled. Install the updated mod on both client and server for progress and cancellation in multiplayer.

**Clear All** erases the saved history.

## Storage and Limits

History is persisted to disk (per world, gzip-compressed) and survives game restarts. The maximum size is configured by **Edit History Max MB** in the config file (`dimensium.cfg`). When the limit is reached, the oldest entries are dropped automatically.

## How It Works

When you apply a block edit, the server captures the before and after state of every affected block and sends an entry to the client. Undo replays the previous block IDs and metadata. Redo restores the new values.

## See also

- [Settings](/editor/settings) — change the max history size
