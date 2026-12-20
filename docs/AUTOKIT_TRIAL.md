# AutoKit private trial 10145

Base: 10144 (51f3b65e518a2d6597abec15e50a7e6f077c4897). No change to the ADB USB permission grant, USB AOA, iPhone transport, existing wireless paths or existing keepalive logic. The signed private package remains com.carlink.app.aiboxtest.

The standalone box protocol (frame codec, message builders, link reducer, audio format, touch/key maps, manager) is adapted from [Open Headunit](https://github.com/andreknieriem/open-headunit/tree/2b223f12fedef6498996c09b33b2d2bf1cc87739/app/src/main/java/com/andrerinas/openheadunit/connection/carplaybox), AGPL-3.0. Original project attribution and license retained. CarLink adaptations use an independent USB transport and dedicated Android media resources.

Only a confirmed 1314:1520/1521 single vendor bulk pair with the known stock/bare profile goes to this route. Ambiguous bare 1521 is left to existing routing unless USB strings explicitly identify Magic Communication / Auto Box. The dongle doesn't displace a live phone projection. Normal sessions are refused while the separate AutoKit screen owns the projection; exit the screen first. USB disconnect affects only the matching dongle. USB recognition, permission, open/close, phone-type, link events and media errors are logged under AutoKit.

The upstream protocol opens in CarPlay work mode; Android Auto via dongle and other firmware/modes require physical testing. No firmware upload, no encrypted-frame support. This is NOT a claim of compatibility with every AutoKit or AI Box model. Test on parked vehicle: 10144 TBox reconnect, direct wireless CP/AA, AutoKit USB permission and attach, iPhone pairing, picture, touch, audio, disconnect and return to normal app; Android handset if dongle supports it. No physical box was available for this implementation.


## 10146 follow-up
The 10145 physical test showed eight AutoKit sessions, seven first video frames, four USB disconnects, three surface destroys and one USB write failure. It sent 1280x720 to a 1920x720 screen. Configure the isolated codec with the actual video header and fit the SurfaceView preserving aspect ratio, including touch coordinates. Upon recoverable USB loss, keep the foreground AutoKit screen alive for up to 25 seconds and up to four fresh session attempts, using only a unique matching device and a new transport; do not replay ambiguous partial writes. User exit remains final. Physical detach/power faults cannot be repaired by app software. Prior Android Auto/CarPlay/AI Box permissions and engines are unchanged.


## 10147 rollback
Customer reported that 10144 no longer recognized the AI Box. Restore all 10144 connection/keepalive changes and their tests to the exact 10143 baseline, except retain the isolated AutoKit projection gate introduced in 10145. Keep 10146 AutoKit recovery, aspect fit and actual video dimensions unchanged. No edits to the existing 10143 USB permission/ADB helper. Physical validation on the customer device is pending.


## 10148 video codec and touch
Private direct iPhone CarPlay prefers hardware HEVC across wired and wireless paths; H.264 remains the fallback with the existing no-picture memory, including CS75. Android Auto policy is unchanged. AutoKit retains its verified Open message (no undocumented forced codec setting). Detect AVC SPS or HEVC VPS in the actual Annex-B stream and select the matching decoder, preserving H.264 compatibility. An adapter firmware that only sends AVC cannot be forced to output HEVC by the host decoder. Touch is mapped within the fitted view, tracks the primary pointer, coalesces pending moves, and uses fair USB writes with microphone frames yielding to queued control traffic, plus a shorter idle USB read wait. Test on the actual dongle for video codec, touch latency and call audio; the latter can drop microphone frames during contention. All original 10143 AI Box transport/permission files remain unchanged.

## 10152 – based on 10151
AutoKit only: send BoxSettings native Android Auto size and autoConn after Open echo, followed by a single Wi-Fi connect command (1002) if no phone is connected. Log numeric connection phases and settings packet lengths, not pairing data. Keep aspect-fit if the firmware returns a different size. Reset the USB write-failure latch and detected initial codec on a fresh link. No change to the AI Box permission path.

## 10157: Android Auto fills the screen (branch claude/autokit-aa-fill-10157, from 10156)
Car log 2026-12-20 (CS75 Plus 1920x720, box firmware 2025.02.25.1521CAY): the box was asked for a 1920x720 Android Auto viewport (`androidAutoSizeW/H`) and sent a 1920x1080 stream, the viewport with black bars above and below, because Android Auto only sends 800x480, 1280x720 and 1920x1080. CarLink aspect-fitted the whole frame (`view=1280x720`), so the picture was small and touch covered a small part of the screen.
Now, only when the box reports phone type 5 (Android Auto) and the stream is one of those tier sizes with a shape other than the screen's, the view is made larger than the screen and centred so the bars fall off-screen and the viewport fills it (the AutoKit app's own oversizing, CPC200 `video_protocol.md` "AA Oversizing"). Nothing of the picture is cut. Touch is still scaled over the whole view, so it stays aligned with the picture. CarPlay through AutoKit, other sizes and the AI Box/direct paths keep aspect-fit and are unchanged. The log line is `AutoKit: android-auto-fill source=... phoneType=... screen=... view=...`. Not yet tried in the car.

## 10158: a switch per box (branch claude/box-switch-10158, from 10157)
Settings → Connection shows two groups, AI Box and AutoKit, each with its own switch (off by default). Off: the box is ignored. On: that box's settings appear under the switch. After turning a switch on, unplug and replug the box. Not tried in the car.

## 10159: the box switches start on (branch claude/box-switch-10159, from 10158)
Same as 10158, but both switches are on until the driver turns one off. Not tried in the car.

## 10164: Android Auto touch over the visible screen (branch claude/box-official-10164, from 10163)
Car report 2026-12-20 (10163 log: `android-auto-fill source=1920x1080 phoneType=5 screen=1920x720 view=1920x1080`): touch not right in Android Auto through AutoKit; it was also reported with 10156 (aspect fit). Both scaled the touch over the whole 1920x1080 frame, while the box opened Android Auto on a 1920x720 viewport (`TX wireless profile AA viewport=1920x720`). With Android Auto filled, the touch is now taken over the visible screen (= that viewport). CarPlay and aspect fit are unchanged. The first three touches of each stream are logged (`touch down view=… offset=… sent=… mode=…`). A hypothesis from the protocol and the two reports; not tried in the car.

## 10165: AutoKit does not pull the driver back (branch claude/box-official-10165, from 10164)
Car log 2026-12-20 (10163): leaving the AutoKit screen closes the session (`recovering: screen destroyed`), the dongle restarts (`USB dongle detached` about 9 s later) and its re-attach reopened AutoKit over whatever the driver had opened: left 14:33:01, back 14:33:14; left 14:33:27, back 14:33:41; left 14:37:41, back 14:37:53 with touches dropped on Home (`no window focus`). Now, after the driver leaves (`driver left the AutoKit screen`), a re-attach within 60 s is logged (`not opened: the driver left AutoKit … s ago`) and does not open the screen; Settings → AutoKit → "Open AutoKit" opens it at any time. A plug-in after a minute opens as before. Not tried in the car.
Seen in the same log, not changed: one USB write failure mid-session (14:34:48; the dongle dropped off the bus and the recovery reconnected it in 29 s).

## 10166: AutoKit keeps running in the background (branch claude/box-official-10166, from 10165)
Owner's request after the 2026-12-20 log (each time the AutoKit screen was hidden the session closed and the dongle restarted). Now hiding the screen (Home, another app, CarLink) only pauses the picture: the decoder is released and frames are dropped while sound, microphone, touch link and the box session continue (`screen hidden; session continues in the background`). Showing the screen again gives a fresh decoder and asks the box for a keyframe (`screen shown; session continues`). AutoKitActivity is singleTask in its own task, so Settings → AutoKit → Open AutoKit (or the dongle's attach) brings the same session back. Back, the box's own exit request, or a link drop in the background end the session; the dongle's restart after that does not reopen the screen for 60 s (10165). While AutoKit runs, phone sessions stay blocked as before ("AutoKit screen owns the projection"). Not tried in the car.

## 10167: one trial line for the app and the boxes (release/cs75-2.5.1, from 10166)
Owner's request: the app trial (release/cs75-2.5.1, 10151) and the box trial (10152 to 10166) become one trial line. The box line already held every commit of 10151, so no code changes: release/cs75-2.5.1 moves to 10166, the separate box workflow is removed, and trial builds come from `build.yml` (manual run, release mode, upload test APK) under com.carlink.app.hudtest. The AI Box and AutoKit switches stay on by default. Nothing is published.
