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

## 10157: Android Auto fills the screen (from 10156)
Car log 2026-12-20 (CS75 Plus 1920x720, box firmware 2025.02.25.1521CAY): the box was asked for a 1920x720 Android Auto viewport (`androidAutoSizeW/H`) and sent a 1920x1080 stream, the viewport with black bars above and below, because Android Auto only sends 800x480, 1280x720 and 1920x1080. CarLink aspect-fitted the whole frame (`view=1280x720`), so the picture was small and touch covered a small part of the screen.
Now, only when the box reports phone type 5 (Android Auto) and the stream is one of those tier sizes with a shape other than the screen's, the view is made larger than the screen and centred so the bars fall off-screen and the viewport fills it (the AutoKit app's own oversizing, CPC200 `video_protocol.md` "AA Oversizing"). Nothing of the picture is cut. Touch is still scaled over the whole view, so it stays aligned with the picture. CarPlay through AutoKit, other sizes and the AI Box/direct paths keep aspect-fit and are unchanged. The log line is `AutoKit: android-auto-fill source=... phoneType=... screen=... view=...`. Not yet tried in the car.

## 10158: a switch per box (from 10157)
Settings → Connection shows two groups, AI Box and AutoKit, each with its own switch (off by default). Off: the box is ignored. On: that box's settings appear under the switch. After turning a switch on, unplug and replug the box. Not tried in the car.

## 10159: the box switches start on (from 10158)
Same as 10158, but both switches are on until the driver turns one off. Not tried in the car.

## 10164: Android Auto touch over the visible screen (from 10163)
Car report 2026-12-20 (10163 log: `android-auto-fill source=1920x1080 phoneType=5 screen=1920x720 view=1920x1080`): touch not right in Android Auto through AutoKit; it was also reported with 10156 (aspect fit). Both scaled the touch over the whole 1920x1080 frame, while the box opened Android Auto on a 1920x720 viewport (`TX wireless profile AA viewport=1920x720`). With Android Auto filled, the touch is now taken over the visible screen (= that viewport). CarPlay and aspect fit are unchanged. The first three touches of each stream are logged (`touch down view=… offset=… sent=… mode=…`). A hypothesis from the protocol and the two reports; not tried in the car.

## 10165: AutoKit does not pull the driver back (from 10164)
Car log 2026-12-20 (10163): leaving the AutoKit screen closes the session (`recovering: screen destroyed`), the dongle restarts (`USB dongle detached` about 9 s later) and its re-attach reopened AutoKit over whatever the driver had opened: left 14:33:01, back 14:33:14; left 14:33:27, back 14:33:41; left 14:37:41, back 14:37:53 with touches dropped on Home (`no window focus`). Now, after the driver leaves (`driver left the AutoKit screen`), a re-attach within 60 s is logged (`not opened: the driver left AutoKit … s ago`) and does not open the screen; Settings → AutoKit → "Open AutoKit" opens it at any time. A plug-in after a minute opens as before. Not tried in the car.
Seen in the same log, not changed: one USB write failure mid-session (14:34:48; the dongle dropped off the bus and the recovery reconnected it in 29 s).

## 10166: AutoKit keeps running in the background (from 10165)
Owner's request after the 2026-12-20 log (each time the AutoKit screen was hidden the session closed and the dongle restarted). Now hiding the screen (Home, another app, CarLink) only pauses the picture: the decoder is released and frames are dropped while sound, microphone, touch link and the box session continue (`screen hidden; session continues in the background`). Showing the screen again gives a fresh decoder and asks the box for a keyframe (`screen shown; session continues`). AutoKitActivity is singleTask in its own task, so Settings → AutoKit → Open AutoKit (or the dongle's attach) brings the same session back. Back, the box's own exit request, or a link drop in the background end the session; the dongle's restart after that does not reopen the screen for 60 s (10165). While AutoKit runs, phone sessions stay blocked as before ("AutoKit screen owns the projection"). Not tried in the car.

## 10167: one trial line for the app and the boxes (release/cs75-2.5.1, from 10166)
Owner's request: the app trial (release/cs75-2.5.1, 10151) and the box trial (10152 to 10166) become one trial line. The box line already held every commit of 10151, so no code changes: release/cs75-2.5.1 moves to 10166, the separate box workflow is removed, and trial builds come from `build.yml` (manual run, release mode, upload test APK) under com.carlink.app.hudtest. The AI Box and AutoKit switches stay on by default. Nothing is published.

## 10168: the box on Home (release/cs75-2.5.1, from 10167)
Owner's request: a box connects from Home like the other ways to connect, with the same connection animation, and no black screen with text while connecting. `BoxLink` (carlink-core) holds the plugged-in box (AutoKit, or an AI Box in CarPlay mode) and its progress. Home shows a "Box" cell in the status bar and, while nothing connects, "Box plugged in" with a Connect box button (AutoKit opens its screen; an AI Box starts like a wired iPhone). AutoKit's progress drives Home's dial with four steps: reaching the box (USB open), the box answered (Open echo, waiting for the phone), linked (the phone is on the box), the picture (first frame). AutoKit's screen now shows Home's own connecting screen over the picture until the first frame instead of the black status text (it became a ComponentActivity to host it). Cancel/Disconnect on Home end the box session. An AI Box in Android mode (18d1:4ee1) cannot be told apart from an Android phone by its USB identity, so it still shows as an Android phone. Not tried in the car.

## 10169: the Android-mode AI Box is named on Home (release/cs75-2.5.1, from 10168)
Owner's choice: an AI Box in Android mode (18d1:4ee1, and 18d1:2d00/2d01 after its accessory switch) shows on Home as "Box · AI Box" with the box steps, while the AI Box switch is on. Display only: Home reads the USB device list on attach/detach and on resume; nothing is opened or claimed, and USB recognition, the ADB grant and the Android Auto session are unchanged. Its Connect box button is the existing wired Android Auto start. A Pixel phone has the same USB identity and is named the box too while the switch is on (connection unaffected). Not tried in the car.

## 10170: advanced diagnostics start on (release/cs75-2.5.1, from 10169)
Owner's request: the trial's first car log should carry the extra checks. Advanced diagnostics (Diagnostics › Advanced diagnostics) is on when the setting was never written; a driver who turned it off keeps it off. Its probes run once per activation, as before (they may slow that first connection slightly). Not tried in the car.

## 10171: Android Auto touch over the whole frame again (release/cs75-2.5.1, from 10170)
Car report 2026-12-20 (10170 log: `android-auto-fill source=1920x1080 phoneType=5 screen=1920x720 view=1920x1080`, `touch down view=1890,656 offset=0,-180 sent=9843,6611 mode=screen`): the settings gear on the left presses the guidance-sound button under it, and the map's re-centre button at the bottom does not answer. That fits the box reading the 0..10000 range over the whole 1920x1080 frame: with 10164's screen-based value a touch landed lower the further down it was, and off the picture near the bottom. The touch is again taken over the whole frame (the view) when Android Auto is filled; CarPlay and aspect fit are unchanged. 10163 used the same mapping and was also reported as wrong, without the direction, so this is to be confirmed in the car: the first 40 touch-downs of each stream are now logged (`mode=fill-frame`). Not tried in the car.

## 10172: Android Auto touch from the screen, scaled by the frame (release/cs75-2.5.1, from 10171)
Car report 2026-12-20 (10171 log, 40 touches with `mode=fill-frame`, and a photo): Android Auto is complete on the 1920x720 screen (clock at the top, the dock and the re-centre button at the bottom), yet with 10171 the re-centre button, the top-left buttons and the screen edges do not answer, and with 10170 the gear pressed the guidance-sound button under it, list rows pressed the row under them and the last row did not answer. One reading fits all of these and 10156/10163/10164: the box takes the 0..10000 value over the 1080-high frame but Android Auto reads it from the top of its 720-high picture. So with Android Auto filled the touch is now measured from the visible screen's top-left and scaled by the whole frame (screen bottom = 6666). CarPlay and aspect fit are unchanged (an aspect-fit Android Auto session, when the picture comes before the phone type, is not corrected here). Logged as `mode=fill-screen-over-frame`. Not tried in the car.
Car result 2026-12-20 (10172 log, owner): touch in Android Auto through AutoKit is right now.

## 10173: review fixes, permission message and box naming (release/cs75-2.5.1, from 10172)
From the 10172 code review, confirmed in the code (not seen in a car log):
- AutoKit: a refused or unavailable USB permission only changed the box screen's text, which Home's waiting screen (10168) covers, so the driver kept seeing "connecting". The box session now carries the refusal and Home says it, with Cancel; the next attempt clears it. No permission is asked again on its own.
- Home: 18d1:2d00/2d01 is any Android phone in accessory mode, so a wired Android Auto phone showed as "AI Box" while the AI Box switch was on. It now counts as the box only when the box's 18d1:4ee1 was on USB within 30 s before. A Pixel (also 4ee1) is still shown as the box: no reliable way to tell them apart before access. Display only.
- AutoKit (owner's report, car log 2026-12-20 20:00:40 with 10170): reopened while the box still held its phone, the box sent the picture but no new phone type (`aspect fit source=1920x1080 phoneType=null view=1280x720`), so Android Auto was small and centred with fit touch until the screen was closed. The last phone type the box reported is now used for 5 minutes unless the box said the phone left (`phoneType=5 (remembered)` in the log); a type the box sends wins.
- Home (owner's request): while a box is plugged in and no session runs, "Connect box" is the only connect button; the phone's Connect, Pair, cable help, Bluetooth-off action and "Android Auto on this screen" are hidden until the box is unplugged. Buttons only: automatic connection is unchanged.
- AutoKit sound and wheel keys (owner's report: the box's sound and Next/Previous worked only over the phone's Bluetooth): on the FCE car the box session never took the car's app source, so the car kept its Bluetooth source and the wheel keys. From the first picture the box session now takes the car's source exactly as the box's engine does (FceWheelKeys: the app source, and for Android Auto the car's Bluetooth when the app source does not take; the owner heard the box only after pressing the wheel's Bluetooth key, which is that fallback), sends the wheel's Next/Previous/play-pause to the box (commands 204/205/203, already used by the box screen) and gives the source back at the end. With Settings › Sound on the car's Bluetooth nothing changes. Engine sessions are unchanged.
- Automatic connection (owner's choice): while a box is plugged in, automatic wireless starts of the phone are skipped (`start … ignored: a box is plugged in`); the driver's starts and the AI Box's own USB start are unchanged.
- Settings (owner's request): the AutoKit and AI Box settings moved from Connection to the top of the last tab (the CS75 Plus settings on that car, Added features elsewhere); the settings themselves are unchanged.
Touch (10172), the connection paths, the USB scan and the permission grant are unchanged. Not tried in the car.

## 10174: one key press, and the phone type kept (release/cs75-2.5.1, from 10173)
From the 10173 car log (2026-12-21; box sound, wheel keys, touch and the screen reopened mid-session worked):
- AutoKit keys: with the box screen in front, one wheel press of Next reached the box twice, from the car's key service (10173) and from the screen's own key event (two `TX key 87 -> command 204` 1-10 ms apart), so Next could skip two tracks. The same command within 150 ms is now sent once (`key … same press, not sent again`). Play-pause arrived once and is unchanged.
- AutoKit picture: after "Cancel" on Home and reopening 8.5 min after the box last sent the phone type, past the 10173 limit of 5 min, Android Auto was small and centred again (`aspect fit … phoneType=null view=1280x720`). The last type is now kept with no time limit and forgotten only when the box says the phone left or the box leaves the USB bus.
Touch, sound, the connection paths and the USB commands are unchanged. Not tried in the car.

## 10175: the box's version and how to update it (release/cs75-2.5.1, from 10174)
- Settings (owner's request): the AutoKit box's software version, which the box sends at every connection (`box version 2025.02.25.1521CAY`), is kept and shown in the box settings ("Box software and update"; "After the first connection" until then). The row opens the steps to update the box from its own page on its Wi-Fi (192.168.50.2 on Carlinkit boxes; not checked against the maker's page, which this environment cannot reach). AI Box: the steps to update from the box's own settings.
- Display only: CarLink sends nothing new to the box and does not update it (the box's update commands are not documented, and a broken update can leave the box unusable).
Touch, sound, keys, the connection paths and the USB commands are unchanged. Not tried in the car.

## 10176: Home shows the running box over a blocked phone session; fewer dropped AutoKit frames (release/cs75-2.5.1, from 10175)
- Home (owner's report, car log 2026-12-21 14:23-14:44): wireless Android Auto was blocked on Same Wi-Fi when the AutoKit session started, so Home kept the phone's failure with only its Connect button and the box could be reached only from Settings. A blocked or failed phone session now gives way to the running box (its state, "Open AutoKit" and Disconnect); a phone session that is connecting or connected keeps Home as before.
- AutoKit video (owner's report: the map pixelates for a moment after connecting; car log 2026-12-21: two `keyframe requested (input busy)` after every connection, more while driving): a frame was dropped when the decoder had no input buffer within 5 ms, which breaks the frames after it until the next keyframe. The decoder now gets up to 10 x 5 ms (longer than one frame at 30 fps), draining its output between tries; frames still dropped are counted in the log (`input busy, dropped N`).
The sessions, the connection paths and the USB commands are unchanged. Not tried in the car.

## 10177: both directions of AutoKit calls, in the log (release/cs75-2.5.1, from 10176)
- Diagnostic only (owner's report: on calls through the box neither side hears the other with the car's Bluetooth off; the assistant through the box hears him; car log 2026-12-21 17:14-17:29: box command 503, then 1 "start recording", call audio 8000Hz/1, then 2). CarLink sends the microphone at 16000Hz (decodeType 5) the whole session, as open CPC200 implementations do on calls too, and does not act on 1 and 2.
- Now logged: each audio command from the box (`audio command N decodeType= audioType=`), which were dropped unlogged, and from record start (box command 1, or audio command 4) to stop (2, or 5) `call audio:` lines every 5 s: the microphone (state at the start, frames sent and skipped, level) and the box's sound (channel and format, frames, frames the speaker did not take or took in part, level), with a summary at the stop.
Nothing sent to the box or played changes. Not tried in the car.

## 10178: the call microphone in the format the box asks for (release/cs75-2.5.1, from 10177)
- AutoKit calls (owner's report: the caller does not hear the driver; car log 2026-12-21 20:50-20:51 on 10177): at the call the box sent audio command 3 (input config) with decodeType 3, 8000Hz mono, while CarLink kept sending 16000Hz (decodeType 5); the microphone's level showed speech reaching the box. CarLink now follows the input config: at decodeType 3 the 16000Hz recording is halved to 8000Hz ([1 2 1]/4 filter) and sent as decodeType 3; the call's stop (audio command 5) and a new session go back to 16000Hz, where the assistant is heard. The log shows `microphone format 8000Hz/1 decodeType=3 (box input config)`.
- Not changed, the car's side: the same log shows the box's call sound reaching CarLink and played in full, but 2.5 s into the call the car took the sound (focus lost, source app -> btphone) because the phone is also connected to the car's Bluetooth. With the phone connected to the box only, the car has no call to take. Taking the source back during a call is not done (2.0.25 rule: nothing during a call).
- Tried in the car (logs 2026-12-21 21:58-22:13, owner's report): with the car's Bluetooth off both sides hear each other (22:05, 82 s, speech both ways); `microphone format 8000Hz/1 decodeType=3` at every call and back to 16000Hz after it. With the phone also on the car's Bluetooth the car took the sound (21:58, 22:11) or the whole call (22:13, no sound from the box).
- Setup that works with the car's Bluetooth on (owner, in the car): on the phone, the car's Bluetooth entry with "Phone calls" turned off; the phone stays connected to the car and calls go through the box both ways. No app change needed, so the source is not taken back during calls.
- The assistant still hears the driver on 10178 after calls (owner, in the car): the microphone goes back to 16000Hz at the call's stop.

## 10179: the Calls and Microphone levels reach the box (release/cs75-2.5.1, from 10178)
- Owner, in the car on 10178: calls through the box work both ways but the caller is a bit quiet, and his own voice may be too (10177/10178 reports: speech at -37 to -47 dBFS from the microphone). The Calls and Microphone levels in CarLink's settings reached CarPlay and Android Auto, not the box.
- Calls level: scales the box's call stream only (decodeType 3, 8000Hz mono); music, directions and the assistant are not touched. Microphone level: scales the box's microphone, for calls and the assistant. Both are read at each session start and logged when not 0 dB (`call level NdB`, `microphone level NdB`); at 0 dB nothing changes. The `call audio:` report's levels are now the ones played and sent, after these levels.
Not tried in the car.

## 10180: what the box says before an iPhone drops, in the log (release/cs75-2.5.1, from 10179)
- Diagnostic only (owner: the iPhone worked with this box before, with the maker's app; car logs 2026-12-21 22:43-22:56 on 10178: Bluetooth connects, the box reports phone type 3 and phase 7, then phase 13 about 2 s later and drops the phone, every try; the phone never joins the box's Wi-Fi). The box's settings messages (544 bytes at the start, 133 before each iPhone try, 148/168 for Android Auto) were logged by size only.
- Now the first four of each size per session list their keys: numbers and true/false shown, text only under keys that name a type, mode or version and only when plain, otherwise its length. Names, addresses and serial numbers stay out of the log.
Nothing sent to the box changes. Not tried in the car.

## 10181: the box's own call and microphone levels; CarPlay start as node-carplay (release/cs75-2.5.1, from 10180)
- Correction to 10180 (owner): the iPhone does join the box's Wi-Fi (box command 1009), then drops at the picture stage; Bluetooth then reconnects, several times. The same iPhone and box work with the maker's app set to HD and 30 fps.
- Box levels (owner's request): the AutoKit box has its own "Calls level" and "Microphone level" in Settings, box card, AutoKit (stored per device, read at the next box connection). The shared Calls and Microphone levels no longer change the box.
- CarPlay start, as node-carplay sends it: the box settings message carries the phone's clock (`syncTime`, seconds) and `mediaDelay` 300; the start messages add `/tmp/hand_drive_mode` 0 (left-hand drive).
- CarPlay at HD: the open message asks for 1280 wide with the screen's shape kept (1280x480 on 1920x720), not the full screen; 30 fps as before. Android Auto's size comes from the box settings (full screen, unchanged), but the open message is shared: Android Auto through the box needs checking on this version.
- While an iPhone is connected (phone type 3) CarLink asks for a picture every 5 s, as node-carplay; none for Android Auto. Logged once per connection (`CarPlay picture requests every 5 s`).
- Not sent on purpose: node-carplay's box name (renames the box's Bluetooth and Wi-Fi, breaking the phones' pairing), night mode (could force CarPlay's theme), Wi-Fi band and enable commands (the Wi-Fi already works), charge mode.
Not tried in the car.

## 10182: the box's CarPlay setup as the maker's app sends it (release/cs75-2.5.1, from 10181)
- Source: the maker's AutoKit app (2024.04.29.1049, the owner's copy), read for what it sends the box at every connection. The iPhone that works with it drops with CarLink at phase 13 during Bluetooth, 2 to 5 s after phone type 3, before Wi-Fi (car logs 2026-12-21 22:43-22:44).
- CarPlay picture: back to the full screen (1920x720), the maker's app's default and what direct CarPlay in CarLink uses; 10181's 1280x480 came from an approximate "HD". Android Auto through the box worked at both (car log 2026-12-22 07:49-07:56 on 10181).
- After the open echo, before the box settings, in the maker's app's order: car maker info (0, 0), CarPlay logo type 1, `/etc/airplay.conf` (`oemIconVisible = 1`, the box's own Bluetooth name, or "Auto Box" before it, `model = Magic-Car-Link-1.00`, the maker's icon path; no icon sent, as by default there), `/tmp/night_mode` 2 (automatic), `/tmp/charge_mode` 0, command 25 (Wi-Fi 5 GHz).
- Not sent: the maker's app's device info message (serial number and address), `/etc/android_work_mode` (Android Auto works without it), a new box name.
- 10181's picture request every 5 s for CarPlay stays (node-carplay; the maker's app does not send it).
Not tried in the car; not built until the owner's 10181 iPhone log.

## 10183: the box's own log, when an iPhone drops (release/cs75-2.5.1, from 10182)
- Car log 2026-12-22 21:46-21:48 on 10182: the maker's app's CarPlay setup reached the box, Android Auto still works, but the iPhone dropped seven times as before: phone type 3, phase 7, phase 13 about 2.3 s later, unplugged; the box gives no reason. The maker's app ignores phase 13 too.
- Diagnostic (owner's approval of a new USB message): as the maker's app, CarLink sends message 136 value 1 (box log on) after the open echo, and after phase 13 with an iPhone 136 value 2 (send the log), at most 3 times a session, then value 1 again. A file the box sends (message 153) whose name holds "log" is kept in the app's private files (the newest 512 KB, addresses masked) and added to the log export as "AutoKit box log", masked again like the system log. The log shows `TX box log on`, `TX box log request`, `RX box log reply` and `RX box file <name> bytes=N`.
- Not known: whether this firmware sends its log for 136 value 2 (the maker's app's upload flow does this); a log over 1 MB in one message would end the session with `bad frame length`.
Not tried in the car.

## 10184: the iPhone's microphone only while the box records; no box log requests (release/cs75-2.5.1, from 10183)
- 10183's result (car log 2026-12-22 22:27-22:33): after every phase 13 the box sent its log, `box_encrypt.log` (56-156 KB), encrypted for its maker; nothing readable. The box log requests (message 136) and the export section are removed again.
- Microphone (from the maker's AutoKit app): it sends the microphone's sound only between the box's record start (command 1) and stop (command 2). CarLink sent it from the box's microphone echo for the whole session, so also during every iPhone attempt (frames going out, some held back for control messages, right before phase 13). Now, for an iPhone (phone type 3) and before a phone is known, the sound goes only between commands 1 and 2; the log says `microphone held until the box records (command 1)` once a session. Android Auto (phone type 5) is unchanged: calls and the assistant are proven in the car that way.
- Not known whether this is why the iPhone drops; the box gives no reason.
Not tried in the car.

## 10185: CarPlay view and safe area (release/cs75-2.5.1, from 10184)
- 10184 was built but not sent; 10185 has all of it (microphone only while the box records for an iPhone; no box log requests).
- Phase 13 is the iPhone refusing the view areas the box hands it (safe area larger than the view, or the view larger than the screen), per the CPC200-CCPA documentation (lvalen91/CPC200-CCPA_resources). The box rewrites its view area from the open message only when the size changed and never resets its safe area; lvalen91/carlink writes both every session.
- After the open, CarLink now writes `/etc/RiddleBoxData/HU_VIEWAREA_INFO` = 1920,720,1920,720,0,0 and `HU_SAFEAREA_INFO` = 1920,720,0,0,0 (the open size). Log: `TX view area and safe area 1920x720`.
- Against: the iPhone worked with the maker's app, which writes neither file. Not known what the box holds now.
Not tried in the car.

## 10186: sizes, the green picture, Back, box information (release/cs75-2.5.1, from 10185)
- 10185 in the car: the iPhone through the box worked (phase 8, picture 0.5 s later), with calls, Siri and music. The iPhone had also forgotten and re-paired the box.
- CarPlay size through the box (Boxes tab): Automatic, Large 250, Medium 300, Small 350 mm, as direct CarPlay. Sent as box settings `screenPhysicalW/H`; Automatic sends nothing (0 x 0 once after a chosen size). The box may read it only when it starts. Log: `TX CarPlay size WxH mm`.
- Android Auto size through the box (Boxes tab): Automatic, 100 (wide), 120 to 320 DPI, as direct Android Auto. Sent as `/tmp/screen_dpi`; Automatic sends the screen's density as before. Log: `TX screen dpi N`.
- Green and broken picture: for CarPlay, after a start or a dropped frame the picture waits for a full frame (asked at most once a second). Android Auto unchanged. Log: `picture resumed on a full frame after N held`.
- Back with a live box session opens CarLink's Home and the session keeps running, as direct CarPlay. Log: `Back: CarLink Home; session continues`.
- Settings: Box information (version, model, hardware, type) instead of update instructions; the AI Box update row is gone.
- After three iPhone refusals (phase 13) with no picture between, Home asks to forget the box on the iPhone and pair it again.
- The exported log's summary has the newest box session.
- Not done: keeping direct wireless CarPlay off before the box appears. In the 10185 log the box came on USB 90 s after the car started, after the driver had stopped direct CarPlay, so nothing showed it delaying the box.
Not tried in the car.

## 10187: sizes as direct, the box's Wi-Fi name (release/cs75-2.5.1, from 10186)
- Owner: the box's CarPlay was too large in 10185 (CarLink sent no size; the box used its own). Automatic sizes are now direct's: CarPlay sends direct CarPlay's size (290 x 109 mm in this car's direct log of 2026-12-19, Medium 300 mm by default); Android Auto sends direct Android Auto's density. Shown as Automatic (as direct).
- Box Wi-Fi name (Boxes tab): sent as box settings `wifiName` (riddle.conf CustomWifiName). The box runs it in a shell unescaped, so only English letters, digits, space, dot, dash and underscore, 1 to 32, are sent; empty sends nothing. The name is not written to the log.
- The box's Wi-Fi password: no documented setting (WifiPassword is not in the box settings table; hostapd keeps its own), so it is not offered.
- First launch: the car question reads Which car is this?, says what the CS75 Plus choice does, and its buttons name the choices.
Not tried in the car.

## 10188: the box's own floating button (release/cs75-2.5.1, from 10187)
- Owner: a floating button for the box only. Over the box's screen while its picture is up; its own switch in the Boxes tab (on by default), separate from the floating switcher; needs the draw-over-apps permission.
- Its panel: day and night (box commands 17 StopNightMode / 16 StartNightMode, which switch CarPlay mid-session per the CPC200-CCPA documentation; automatic is the night-mode file 2 sent since 10182), the box size (from the next connection), dimming, CarLink Home, the car's own screen, disconnect.
- Not done: switching between CarPlay and Android Auto through the box (AutoConnect_By_BluetoothAddress is documented but never sent to this box); a trial of its own later.
Not tried in the car.

## 10189: CarLink Box, its name and icon (release/cs75-2.5.1, from 10188)
- Owner: the unified app (CarLink and box support in one) is CarLink Box, and this trial becomes the official one when released. Same package as 2.5.0 (com.carlink.app.hudtest), so it updates over it.
- The owner's icon (a larger screen cut straight beside the phone, the phone with an island, a USB dongle inside the screen), the same mark in the app, the box symbol as a dongle; the name CarLink Box in the launcher, the header, About and every message; logs and manual updates in Download/CarLink Box.
- Kept: the name phones see (CarPlay and Android Auto, Wi-Fi Direct) stays CarLink, so no new pairing; file names and log lines.
Not tried in the car.

## 10190: the box's CarPlay picture (release/cs75-2.5.1, from 10189)
- Freeze: reopened right after the floating button's disconnect, the box went on with its CarPlay session and never said the phone was connected again, so the 5 s picture requests never started (car log 2026-12-23: 20 s and 13 s without a picture). They start now when the box's video is under way and the iPhone is remembered.
- Broken picture: the owner sees it in direct CarPlay too with HEVC off, never with HEVC on; the car's H.264 decoder breaks the iPhone's picture, and the box offers only H.264. Changes: the picture waits for a real full frame (not the stream's setup alone); a frame too large is a drop; the decoder is set up as direct CarPlay's (input size, real-time priority) and started before the first frame (no drop at every connection); and the decoder is flushed at each full frame (every 5 s), which keeps the last picture on screen, so no blank or flash.
- No new box command, no timing change.
Not tried in the car.

## 10191: Apply now for the box's size (release/cs75-2.5.1, from 10190)
- The box gives the phone its size only when its own session starts; a reconnect keeps it, so a new size needed the screen turned off and on (owner). While the box is connected, the size sheets and the floating panel offer Apply now, which sends the documented box restart (0xCD); the box comes back in about 15 s and the box screen reopens on its own. Sent only on the driver's press.
- Automatic for both engines; the floating panel shows only day/night, size, dimmer and disconnect.
Not tried in the car.

## Custom CarPlay return icon (explicit selection only)

- A chosen CarPlay image is normalized to the maker's 180×180 opaque PNG (100 KiB maximum). No custom image or no explicit AutoKit upload permission means the existing setup and factory dongle behavior are unchanged. The separate AutoKit upload switch is OFF by default even if a previous install already selected a custom image.
- Maker documentation for the 180×180 PNG and persistence: https://www.carlinkit.com/faq_detail/10690570.html. The legacy AutoKit implementation's icon upload and exact message framing (CopyIconsToBox; Send_CarplayLogoType; upload_file_to_box): https://gist.github.com/harrylepotter/f4bfb37f11faf9efcfd6cd4b189cfa33. The existing type 0x09 value 1 and type 0x99 SendFile format are reused for the fixed `/etc/oem_icon.png` already configured by this app. One extra upload after the open echo, before `airplay.conf`, and only once per selected picture within an Activity including recovery attempts.
- The logo can persist in the dongle. Turning the switch off or resetting the app's selected logo stops further uploads; it cannot guarantee restoration of the dongle's previous factory image because that image is not read by this protocol. This sends only the fixed OEM image, not a firmware update or any new configuration file. No automatic write for a brand/default choice; the separate AutoKit write switch is opt-in. Exact current dongle compatibility and on-car appearance remain untested.
