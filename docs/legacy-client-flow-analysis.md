# Legacy client flow analysis and phase-one acceptance

## Phase-one acceptance boundary

Phase one is complete only when the Android client can:

1. Connect to the configured JootM2 WebSocket server and receive a real server response.
2. Log in with credentials and accept only the server's `loginResult`.
3. Load the original 10th-anniversary WIL/WIX assets from `/storage/emulated/0/mir2/Data`.
4. Complete the server-driven character and notice sequence, including the original stone-gate animation and notice-board assets.
5. Receive the server's `enterGame` snapshot and render the corresponding original local MAP, tiles, and player character.

Combat, inventory, skills, shop, joystick refinement, and full UI polish are explicitly outside this first acceptance gate. A ping/pong or a successful APK build alone is not enough.

## Source reliability and protocol distinction

The Delphi reference `lzxsz/MIR2` documents a client data version 1.5 / 1.7.6. It is useful for scene lifecycle, user interaction semantics, and the historical gate animation, but it is not the 10th-anniversary client source. Its WIL/WIX indexes must be checked against the actual local anniversary files before being accepted.

The active Termux server is `jootm2/jootm2`, whose native protocol is JSON over a single WebSocket endpoint `/ws`. Its own HTML5 client and server implementation are the authoritative protocol references for this Android integration. Unlike the old Delphi client, this JootM2 flow does not return a second game-server address/port or require a second socket connection.

## Verified JootM2 protocol sequence

1. Connect to `/ws`; send `ping`; require `pong` before showing the server as ready.
2. Send `login {username,password}`; wait for `loginResult` and require `ok=true`.
3. Send `listCharacters`; wait for `characterList`. The Android flow may play the gate animation while this response is in flight; character selection is shown only after both the animation and the list are ready.
4. If no character exists, send `createCharacter {name,job,sex,hair}`; wait for `createCharacterResult`, then request `listCharacters` again. Never mark a character created before the server response.
5. Send `enterGame {name}`; wait for `notice {lines}`.
6. Render the original notice board and its confirm control. On user confirmation send `noticeOk {name}`.
7. Wait for `enterGame {map,player,nearby,groundItems}`; only then enter the gameplay/map view.

Relevant source files in the JootM2 submodule:
- `frontend/net/Connection.mjs`: JSON WebSocket transport and message dispatch.
- `frontend/ui/LoginScene.mjs`: login/register messages and `loginResult`.
- `frontend/ui/SelectCharScene.mjs`: `listCharacters`, `createCharacter`, `enterGame`, and `notice` handling.
- `frontend/ui/NoticeScene.mjs`: original notice assets and `noticeOk`.
- `src/main/java/com/jootm2/server/service/GameService.java`: server-side login, character, notice, and final enter-game handlers.
- `src/main/java/com/jootm2/server/game/GameWorld.java`: final map/player snapshot schema.

## Legacy Delphi flow findings

- `IntroScn.pas`: `TLoginScene.OpenLoginDoor` hides the login box, starts the stone-door sound/animation; `TSelectChrScene` contains character selection and create-character branches.
- `ClMain.pas`: connection phases `cnsLogin`, `cnsSelChr`, `cnsPlay`; `ClientGetStartPlay`; `ClientGetSendNotice`.
- The old source draws the login background from `ChrSel[22]` and gate frames from `ChrSel[23 + frame]` in its own client build. This is a source-derived candidate mapping, not yet an independent 10th-anniversary validation. The current Android implementation deliberately fails visibly if a requested frame is empty or missing rather than silently replacing it with a fake animation.

## Current Android implementation

- `NativeGameConnection.kt` implements native JSON-over-WebSocket transport.
- `LegacyClientFlow.kt` models server selection, login, gate/list synchronization, character creation, notice, and final game-data arrival.
- `GameFlowActivity.kt` now uses actual server messages for login, character list/create, notice confirmation, and final entry. It decodes local WIL/WIX frames for the login, gate, character, and notice stages and uses the server's map name/coordinates to select the local MAP file.
- The previous implementation skipped login and notice, allowed a local button to bypass authentication, and used a text counter as a fake gate animation. That path has been replaced.
- MainActivity still opens the phase-one flow from its resource diagnostics screen; storage permission remains the first launch gate.

## Remaining work before phase-one acceptance

1. Build and fix compile/runtime failures from the new native protocol flow.
2. Verify the actual local 10th-anniversary `ChrSel[22..32]`, `Prguse[60,63,65,361,380]`, and character frame slots. If an index is empty or visually wrong, inspect the local library rather than assuming another release's index is valid.
3. Verify the local MAP filename matches the server snapshot's map name and that Tiles/SmTiles/Objects groups required by that map exist.
4. Run an emulator screenshot pass for server connection, login, gate, character selection/create, notice, and final map entry. Then ask the user to verify on the real device/server.
5. Only report phase one complete after a real successful login and final `enterGame` snapshot have both been observed.

## Current iteration

- Version: 0.3.11 (versionCode 23).
- Implemented in source: corrected JootM2 protocol-driven flow and actual local WIL/MAP rendering path through the login-to-game sequence.
- Not yet verified: GitHub Actions build, actual device/server login, exact anniversary gate/notice frame appearance, and final map entry.
