#!/usr/bin/env bash
# Where frame time goes while scrolling: median ms per stage (UI thread steps, draw issue, GPU), from gfxinfo framestats.
# Usage (from android/, app open on the screen to scroll): bash tools/framestats.sh <label>   (PKG=... for another app, as a baseline)
export MSYS_NO_PATHCONV=1
ADB="${ANDROID_SDK_ROOT:-$LOCALAPPDATA/Android/Sdk}/platform-tools/adb"
PKG=${PKG:-id.smartagro.app}
$ADB shell dumpsys gfxinfo $PKG reset >/dev/null
for i in 1 2 3; do $ADB shell input swipe 540 1700 540 700 300; sleep 0.6; $ADB shell input swipe 540 700 540 1700 300; sleep 0.6; done
$ADB shell dumpsys gfxinfo $PKG framestats | python -I -c "
import sys, statistics as st
rows = []; head = None
for line in sys.stdin:
    line = line.strip()
    if line.startswith('Flags,'): head = line.rstrip(',').split(','); continue
    if head and line and line[0].isdigit():
        v = line.rstrip(',').split(',')
        if len(v) >= len(head): rows.append(dict(zip(head, map(int, v[:len(head)]))))
    elif head and line.startswith('---'): head = None
ok = [r for r in rows if r['Flags'] == 0]
ms = lambda a, b: [ (r[b] - r[a]) / 1e6 for r in ok ]
def med(x): return round(st.median(x), 1) if x else None
print(sys.argv[1], 'frame', len(ok),
      '| total', med(ms('IntendedVsync', 'FrameCompleted')),
      '| input', med(ms('HandleInputStart', 'AnimationStart')), '| anim', med(ms('AnimationStart', 'PerformTraversalsStart')), '| layout', med(ms('PerformTraversalsStart', 'DrawStart')), '| sync', med(ms('SyncStart', 'IssueDrawCommandsStart')),
      '| draw', med(ms('DrawStart', 'SyncQueued')),
      '| issue', med(ms('IssueDrawCommandsStart', 'SwapBuffers')),
      '| gpu', med(ms('SwapBuffers', 'FrameCompleted')))
" "$1"
