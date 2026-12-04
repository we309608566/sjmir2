# Legacy client flow analysis and Android implementation plan

## Scope and source reliability

The primary flow reference is `lzxsz/MIR2` (Delphi 6 client, explicitly documented as client data version 1.5 / 1.7.6). It is useful for scene lifecycle, protocol hand-offs, and user interaction semantics. It is not the 10th-anniversary client source, so its WIL/WIX indexes and image dimensions must not be copied into the anniversary resource map.

A second C++ source line in `tensafe/LegendOfMir3_Src` was inspected for server-selection UI mechanics. It is a Mir3-derived reference only. It demonstrates button-down/hover/up feedback and that selecting a server dispatches a server-selection callback; it does not establish the exact anniversary-client scene art.

## Verified legacy sequence

1. **Server / realm selection** — choose one listed realm; selection is an action, not the login form itself.
2. **Login** — submit account credentials. Registration is a branch from the login form.
3. **Gate opening** — after the login-side connection enters the character-selection connection phase, hide the login panel, play the stone-door sound and animate the door. The old Delphi source sets a 10-frame maximum and advances on a timer; exact legacy indexes are release-specific.
4. **Character select / create** — enter only after both the gate animation and the character-list response are ready. Character creation is a sub-flow of character selection. Submitting a new character sends a request; the UI must wait for the server's character-created response before treating the character as available.
5. **Start game** — selecting a valid character sends the start-character request. It does not immediately enter the map.
6. **Game-server connection** — the server response supplies the game server address and port; the client changes connection phase and connects to that server.
7. **Login notice** — after the game-server connection, wait for the server notice. Render the notice using the original client board assets. Only the user's confirmation sends `CM_LOGINNOTICEOK`.
8. **Enter game** — wait for the subsequent game/map/player initialization messages before switching to the gameplay scene.

## Source anchors

- `IntroScn.pas`: `TLoginScene.OpenLoginDoor`, `TLoginScene.PlayScene`, `TSelectChrScene.SelChrStartClick`, `SelChrNewChrClick`, `MakeNewChar`, `SelChrNewOk`, `AddChr`.
- `ClMain.pas`: `CSocketConnect` connection phases `cnsLogin`, `cnsSelChr`, `cnsPlay`; `ClientGetStartPlay`; `ClientGetSendNotice`.
- Mir3-derived `SelectSrv.cpp`: server button hover/pressed/released feedback and callback on selection.

## Android findings

- `SceneCanvasView.kt` already provides a centered 800x450 logical canvas, a `GameScene` lifecycle, pointer routing, sprite helpers and a basic `SceneManager`.
- `GameFlowActivity.kt` still builds the visible flow from Android `LinearLayout`, `Button`, `ImageView` and `TextView`. It currently skips login and notice, places character selection immediately after server selection, and uses a timed 10-step text counter as a fake gate animation. This is not suitable for visual acceptance.
- The corrected `LegacyClientFlowController` now models the verified sequence and prevents the gate/list race: character selection begins only when both the animation and character-list response are complete. It also distinguishes character creation pending, game-server connection, notice confirmation and final game-data arrival.
- Resource role discovery remains semantic. No frame number from Mir2 1.5/1.7.6 or Mir3 is treated as a 10th-anniversary index.

## Implementation plan

### Phase A — flow and protocol boundary
- Replace the old placeholder flow in `GameFlowActivity` with a scene controller driven by explicit server/protocol events.
- Keep realm selection, login, registration, gate, character select/create, notice and game as separate scene states on the shared canvas.
- Keep registration as a login-scene branch; do not add a password-change screen.
- Make failure and back-navigation transitions explicit. Never advance a network stage from a timer or a generic “continue” button.

### Phase B — original resource mapping
- Inspect the user's local `/storage/emulated/0/mir2/Data` set and identify the exact anniversary libraries and frame ranges for the stone-gate background, server-selection stone slab and buttons, login panel, registration panel, gate animation (10 actual frames), character-select art and notice board/confirm button.
- Store verified mappings as named semantic roles plus evidence; do not guess frame IDs.
- Preserve the gate background while switching only the foreground login/registration panel, matching the user's approved reference.

### Phase C — visual and interaction implementation
- Render all scenes through `SceneCanvasView` / `SceneManager`; remove Android widget-based imitation from the game flow.
- Implement pointer down / hover / release feedback using actual normal and pressed sprite frames.
- Use the same canvas coordinate transform for all scene hit testing and drawing.

### Phase D — verification
- Build an APK after each functional iteration.
- Verify on emulator with screenshots for each flow stage and confirm touch hit regions.
- Real-device acceptance remains required for the user's anniversary data set.
- A successful APK build alone is not a visual pass. Verify the actual 10-frame gate, native notice board, and server-driven transitions before claiming acceptance.

## Current iteration

- Version: 0.3.10 (versionCode 22).
- Implemented: corrected protocol-driven flow model and explicit wait states.
- Not yet implemented: replacement of the current widget-based `GameFlowActivity`, 10th-anniversary scene asset mapping, native notice-board rendering, and screenshot acceptance.
