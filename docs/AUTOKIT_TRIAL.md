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
