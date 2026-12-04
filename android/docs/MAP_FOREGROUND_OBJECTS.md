# MAP foreground Objects rendering notes

Status: **implemented in Android preview, pending build/device verification**.

## Confirmed from the original Delphi client

Source: [lzxsz/MIR2 GameOfMir/Client/MapUnit.pas](https://github.com/lzxsz/MIR2/blob/master/GameOfMir/Client/MapUnit.pas)
- The packed map cell stores `wBkImg`, `wMidImg`, `wFrImg`, `btDoorIndex`, `btDoorOffset`, `btAniFrame`, `btAniTick`, `btArea`, and `btLight`.
- `wFrImg` is the foreground object reference. Its high bit is a movement/blocking flag; the image number is the low 15 bits and is 1-based.
- `btArea` selects the Objects library group.
- `btAniFrame` high bit routes the object through the special alpha/cache path. Its low 7 bits participate in frame stepping.
- An opened door uses the high bit of `btDoorOffset`; the low 7 bits are added to the foreground image index when `btDoorIndex & 0x7f` is nonzero.

Source: [lzxsz/MIR2 GameOfMir/Client/MShare.pas](https://github.com/lzxsz/MIR2/blob/master/GameOfMir/Client/MShare.pas)
- `GetObjs(area, index)` clamps an out-of-range area to group 0.
- Group 0 loads `Data/Objects.wil`; group N>0 loads `Data/Objects(N+1).wil`.
- The original array is declared `g_WObjectArr: array[0..14]`, so valid groups are 0 through 14.

Source: [lzxsz/MIR2 GameOfMir/Client/Share.pas](https://github.com/lzxsz/MIR2/blob/master/GameOfMir/Client/Share.pas)
- Confirms `Objects.wil` and `Objects%d.wil` naming templates.

Source: [lzxsz/MIR2 GameOfMir/Client/PlayScn.pas](https://github.com/lzxsz/MIR2/blob/master/GameOfMir/Client/PlayScn.pas)
- Foreground image index is converted from 1-based to 0-based after animation/door offsets.
- Static 48x32 foreground tiles are drawn at the map-cell origin.
- Larger objects are bottom-aligned: destination Y = map-cell Y + 32 - image height.
- The alpha-special path calls `GetObjsEx` and uses additional cached offsets; a plain WIL frame is not enough to reproduce that path exactly.

## Android implementation in this revision

- The map preview now resolves `Objects.wil/.wix` for area 0 and `Objects2.wil/.wix` through `Objects15.wil/.wix` for areas 1..14.
- It strips the foreground blocking bit, converts the 1-based image ID to a WIL index, and applies the opened-door offset.
- It draws 48x32 objects at the cell origin and larger scenery bottom-aligned to the cell.
- It scans surrounding rows/columns so tall/wide objects anchored just outside the preview can still overlap the visible region.
- The preview reports missing Objects groups, invalid frames, and alpha-special frames skipped.

## Not yet implemented / not yet verified

- The Delphi `GetObjsEx` cached crop offsets and exact alpha blending path.
- Continuous foreground animation timing. The preview currently shows the base frame for non-alpha animated entries.
- Live doors and synchronized multi-cell door state.
- Occlusion ordering against moving characters and monsters.
- Real-device visual acceptance on the user's 10th Anniversary resource set.

Do not mark this layer accepted until the new APK is built and the user supplies a device screenshot/test result.
